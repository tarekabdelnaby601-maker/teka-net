package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.AppCategory
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.core.resolve
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong

/** Byte sizes in the units an Arabic reader expects, Latin digits. */
object Size {
    /** The unit words live in strings.xml, so the number and its unit are one resource. */
    private val units = listOf(
        com.tarek.tekanet.R.string.size_bytes,
        com.tarek.tekanet.R.string.size_kilo,
        com.tarek.tekanet.R.string.size_mega,
        com.tarek.tekanet.R.string.size_giga,
        com.tarek.tekanet.R.string.size_tera,
    )

    /** The same text where a plain string is needed: a notification, an alert, a log. */
    fun format(context: android.content.Context, bytes: Long): String =
        format(bytes).resolve(context)

    /**
     * Sizes in steps of 1000, not 1024.
     *
     * Android's own data screen and the operator both count 1 جيجا as 1000 ميجا. With
     * 1024 the same byte count read 7.4% lower here than on the phone's own screen, and a
     * quota typed as 50 جيجا was enforced at 53.7 GB of real traffic.
     */
    fun format(bytes: Long): com.tarek.tekanet.core.UiText {
        if (bytes < 1000) {
            return com.tarek.tekanet.core.UiText.Res(
                units[0],
                listOf(bytes.toString()),
            )
        }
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
        return com.tarek.tekanet.core.UiText.Res(units[index], listOf(rounded))
    }

    fun perSecond(context: android.content.Context, bytesPerSecond: Int): String =
        context.getString(
            com.tarek.tekanet.R.string.size_per_second,
            format(context, bytesPerSecond.toLong()),
        )

    /**
     * ("1.2", "جيجا") so a gauge can show the number big and the unit small.
     *
     * The unit stays a resource id: the caller resolves it where it draws.
     */
    fun split(bytes: Long): Pair<String, Int> {
        val parts = partsOf(bytes)
        return parts.first to parts.second
    }

    private fun partsOf(bytes: Long): Pair<String, Int> {
        if (bytes < 1000) return bytes.toString() to units[0]
        var value = bytes.toDouble()
        var index = 0
        while (index < units.lastIndex && Math.round(value * 10.0) / 10.0 >= 999.5) {
            value /= 1000.0
            index++
        }
        val oneDp = Math.round(value * 10.0) / 10.0
        val rounded = if (oneDp >= 100.0) {
            oneDp.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.1f", oneDp)
        }
        return rounded to units[index]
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
        // A key that is not three numbers is shown as it came rather than crashing the
        // screen it is on.
        val year = parts[0].toIntOrNull() ?: return dateKey
        val month = parts[1].toIntOrNull() ?: return dateKey
        val dayOfMonth = parts[2].toIntOrNull() ?: return dateKey
        val calendar = Calendar.getInstance().apply {
            set(year, month - 1, dayOfMonth)
        }
        val day = ARABIC_DAYS[calendar.get(Calendar.DAY_OF_WEEK) - 1]
        return "$day ${calendar.get(Calendar.DAY_OF_MONTH)}"
    }

    /**
     * The same day with its month: "الأحد 21 ديسمبر".
     *
     * [shortLabel] leaves the month out, and every screen but one adds it itself. The app
     * detail screen did not, so a last-use date from another month read as this one.
     */
    fun dayMonthLabel(dateKey: String): String {
        val parts = dateKey.split("-")
        if (parts.size != 3) return dateKey
        val year = parts[0].toIntOrNull() ?: return dateKey
        val monthIndex = parts[1].toIntOrNull() ?: return dateKey
        val dayOfMonth = parts[2].toIntOrNull() ?: return dateKey
        val calendar = Calendar.getInstance().apply {
            set(year, monthIndex - 1, dayOfMonth)
        }
        val day = ARABIC_DAYS[calendar.get(Calendar.DAY_OF_WEEK) - 1]
        val month = ARABIC_MONTHS.getOrElse(calendar.get(Calendar.MONTH)) { parts[1] }
        return "$day ${calendar.get(Calendar.DAY_OF_MONTH)} $month"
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

    /**
     * The names come from [DateNames], which the Application fills from strings.xml.
     *
     * They were tables in this object, which put Arabic text in code that builds a label
     * and left the words unreachable from a translation.
     */
    private val ARABIC_DAYS: List<String> get() = DateNames.days

    val ARABIC_MONTHS: List<String> get() = DateNames.months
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
