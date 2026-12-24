package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.AppCategory
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.model.UsageDay
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong

/** Byte sizes in the units an Arabic reader expects, Latin digits. */
object Size {
    private val units = listOf("بايت", "كيلو", "ميجا", "جيجا", "تيرا")

    /**
     * Sizes in steps of 1000, not 1024.
     *
     * Android's own data screen and the operator both count 1 جيجا as 1000 ميجا. With
     * 1024 the same byte count read 7.4% lower here than on the phone's own screen, and a
     * quota typed as 50 جيجا was enforced at 53.7 GB of real traffic.
     */
    fun format(bytes: Long): String {
        if (bytes < 1000) return "$bytes بايت"
        var value = bytes.toDouble()
        var index = 0
        // Rounded first, then stepped: 1,048,575 bytes used to print "1024.0 كيلو".
        // 999.45 rounds to 999.5 and would print "1000.0 كيلو" beside Android's "999 kB":
        // the test has to look at what will actually be printed.
        while (index < units.lastIndex && Math.round(value * 10.0) / 10.0 >= 999.5) {
            value /= 1000.0
            index++
        }
        // Rounded first, then the precision chosen from the rounded value: at 100 the
        // precision flipped, so 99.95 MB printed 100.0 and 100 MB printed 100.
        val oneDp = Math.round(value * 10.0) / 10.0
        val rounded = if (oneDp >= 100.0) {
            oneDp.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.1f", oneDp)
        }
        return "$rounded ${units[index]}"
    }

    fun perSecond(bytesPerSecond: Int): String = "${format(bytesPerSecond.toLong())}/ث"

    /** ("1.2", "جيجا") so a gauge can show the number big and the unit small. */
    fun split(bytes: Long): Pair<String, String> {
        val text = format(bytes)
        val parts = text.split(" ")
        return if (parts.size == 2) parts[0] to parts[1] else text to ""
    }
}

object Dates {
    fun key(millis: Long): String {
        val calendar = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    /**
     * The key of the day [days] calendar days ago.
     *
     * Not a subtraction of 86,400,000 milliseconds: on the two days a year Egypt switches
     * its clocks a day is 23 or 25 hours long, so a millisecond subtraction repeats a day
     * or skips one, and every "last seven days" window and every missing-day count built
     * on it was wrong twice a year.
     */
    fun daysAgoKey(days: Int): String = keyOf(java.time.LocalDate.parse(com.tarek.tekanet.core.TrustedClock.dayKey()).minusDays(days.toLong()))

    fun keyOf(date: java.time.LocalDate): String = date.toString()

    /** The date a key names, or null when it is not a yyyy-MM-dd key. */
    fun dateOf(dateKey: String): java.time.LocalDate? =
        runCatching { java.time.LocalDate.parse(dateKey) }.getOrNull()

    /** "الأحد 21 ديسمبر" style label for a yyyy-MM-dd key. */
    fun shortLabel(dateKey: String): String {
        val parts = dateKey.split("-")
        if (parts.size != 3) return dateKey
        val calendar = Calendar.getInstance().apply {
            set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
        }
        val day = ARABIC_DAYS[calendar.get(Calendar.DAY_OF_WEEK) - 1]
        return "$day ${calendar.get(Calendar.DAY_OF_MONTH)}"
    }

    /** The day number alone, for a chart label under a bar: "21". */
    fun dayOfMonth(dateKey: String): String = dateKey.split("-").getOrNull(2)?.toIntOrNull()?.toString() ?: dateKey

    /** The month alone, from a yyyy-MM-dd key: "2026-03-14" -> "مارس". */
    fun monthLabel(dateKey: String): String {
        val month = dateKey.split("-").getOrNull(1)?.toIntOrNull() ?: return dateKey
        return ARABIC_MONTHS.getOrElse(month - 1) { month.toString() }
    }

    /** The month key a date belongs to: "2026-03-14" -> "2026-03". */
    fun monthKey(dateKey: String): String = dateKey.take(7)

    private val ARABIC_DAYS = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")

    val ARABIC_MONTHS = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )
}

/** One bar on the app chart: a label and the bytes behind it. */
data class ChartPoint(
    val label: String,
    val bytes: Long,
    /** False when there is no stored day for this slot: a gap, not a measured zero. */
    val measured: Boolean = true,
)

/** The three spans the app chart offers. */
enum class ChartRange { WEEK, MONTH, YEAR }

object Limits {

    /** When the family quota runs out at the current average pace. */
    fun forecastDate(totalQuotaMb: Int, usedMb: Double, dailyAverageMb: Double): String? {
        if (totalQuotaMb <= 0 || dailyAverageMb <= 0.5) return null
        val remaining = totalQuotaMb - usedMb
        if (remaining <= 0) return null
        val daysLeft = (remaining / dailyAverageMb).toInt()
        val whenKey = Dates.keyOf(java.time.LocalDate.parse(com.tarek.tekanet.core.TrustedClock.dayKey()).plusDays(daysLeft.toLong()))
        // A raw yyyy-MM-dd key inside an Arabic sentence read like a database field.
        return Dates.shortLabel(whenKey) + " " + Dates.monthLabel(whenKey)
    }
}

object AppRollup {

    /** Sums app usage across devices, keeping the category. */
    fun topApps(days: List<UsageDay>, limit: Int): List<AppUsage> =
        days.flatMap { it.apps }
            .groupBy { it.packageName }
            .map { (packageName, entries) ->
                val first = entries.first()
                AppUsage(
                    packageName = packageName,
                    label = first.label,
                    category = first.category,
                    wifiBytes = entries.sumOf { it.wifiBytes },
                    mobileBytes = 0L,
                    foregroundMillis = entries.sumOf { it.foregroundMillis },
                )
            }
            .sortedByDescending { it.totalBytes }
            .take(limit)

    fun byCategory(days: List<UsageDay>): Map<AppCategory, Long> =
        days.flatMap { it.apps }
            .groupBy { it.category }
            .mapValues { entry -> entry.value.sumOf { it.totalBytes } }
}
