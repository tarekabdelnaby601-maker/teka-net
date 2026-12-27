package com.tarek.tekanet.domain

import java.util.Locale

/**
 * The app chart's bars, built from days that are already stored on the phone.
 *
 * The caller hands in what it has: a map of day key to bytes for this one app. Nothing
 * here reaches for a network or a counter. A slot the map does not cover is marked
 * unmeasured, so the chart can leave a gap instead of drawing a measured zero.
 */
object AppChart {

    fun series(
        range: ChartRange,
        byDate: Map<String, Long>,
        nowMillis: Long = com.tarek.tekanet.core.TrustedClock.now(),
    ): List<ChartPoint> = when (range) {
        ChartRange.WEEK -> daily(byDate, 7, nowMillis)
        ChartRange.MONTH -> daily(byDate, 30, nowMillis)
        ChartRange.YEAR -> monthly(byDate, nowMillis)
    }

    /** The last [count] calendar days, oldest first, labelled with the day number. */
    fun daily(byDate: Map<String, Long>, count: Int, nowMillis: Long): List<ChartPoint> {
        // Calendar days, not 86,400,000 ms each: a DST switch makes one of them 23 or 25
        // hours, and a flat subtraction then repeats or skips a day in the bars.
        val today = java.time.Instant.ofEpochMilli(nowMillis)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        return (count - 1 downTo 0).map { back ->
            val key = today.minusDays(back.toLong()).toString()
            // Absent is not zero: a day with no stored row draws as a gap, so a quiet day
            // and a day nobody measured stop looking the same.
            ChartPoint(Dates.dayOfMonth(key), byDate[key] ?: 0L, measured = byDate.containsKey(key))
        }
    }

    /** January to December of the year [nowMillis] falls in, labelled with month names. */
    fun monthly(byDate: Map<String, Long>, nowMillis: Long): List<ChartPoint> {
        val year = Dates.key(nowMillis).take(4)
        val totals = mutableMapOf<String, Long>()
        byDate.forEach { (date, bytes) ->
            if (date.startsWith(year)) {
                val key = Dates.monthKey(date)
                totals[key] = (totals[key] ?: 0L) + bytes
            }
        }
        return (1..12).map { month ->
            val key = String.format(Locale.US, "%s-%02d", year, month)
            ChartPoint(
                Dates.ARABIC_MONTHS[month - 1],
                totals[key] ?: 0L,
                measured = totals.containsKey(key),
            )
        }
    }
}
