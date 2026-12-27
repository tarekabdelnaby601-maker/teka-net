package com.tarek.tekanet.domain

import java.time.LocalDate

/**
 * The arithmetic behind the child home's day/week/month/from-date selector.
 *
 * Kept out of the view model so it can be tested without a phone: the window, the bars,
 * the share of the monthly quota those days carry, and the warning level.
 */
object RangeMath {

    /** How many days of stored usage this phone keeps, per app. */
    const val STORED_DAYS = 31

    /**
     * How far back a range may reach.
     *
     * The day rows keep 31 days, the per-app rows keep 366, and a range is added up from
     * the per-app rows when it has no day row. Clamping a from-date range to 31 days threw
     * away days this phone does have, under a chip that still showed the chosen date.
     */
    const val RANGE_DAYS = 366

    /** A hard stop for the bar builder: no range may ask it for more than a year. */
    const val MAX_BARS = 400

    /** First day the selector shows. Never older than what is stored. */
    fun startOf(kind: Kind, today: LocalDate, fromDate: String?): LocalDate = when (kind) {
        Kind.DAY -> today
        Kind.WEEK -> today.minusDays(6)
        Kind.MONTH -> today.withDayOfMonth(1)
        // One year: from the first of January. The per-app rows keep 366 days, which is
        // what makes this range answerable at all - the day rows keep 31.
        Kind.YEAR -> today.withDayOfYear(1)
        Kind.FROM -> {
            val chosen = Dates.dateOf(fromDate.orEmpty()) ?: today
            val floor = today.minusDays((RANGE_DAYS - 1).toLong())
            if (chosen.isBefore(floor)) floor else chosen
        }
    }

    /**
     * One entry per calendar day from [start] to [today], oldest first.
     *
     * A day with no stored row is marked unmeasured: it is not a zero, and it is not
     * dropped either, because a missing bar and a missing day read the same way.
     */
    fun bars(start: LocalDate, today: LocalDate, stored: Map<String, Long>): List<Bar> {
        if (start.isAfter(today)) return emptyList()
        val out = ArrayList<Bar>()
        var cursor = start
        var guard = 0
        while (!cursor.isAfter(today) && guard < MAX_BARS) {
            val key = cursor.toString()
            out += Bar(date = key, bytes = stored[key] ?: 0L, measured = stored.containsKey(key))
            cursor = cursor.plusDays(1)
            guard++
        }
        return out
    }

    /**
     * One bar per month of [year], up to today.
     *
     * A year is twelve bars, not 365: a month with no stored day is unmeasured, the same
     * way a day with no row is, so a short year does not draw as eleven months of zeros.
     */
    fun monthBars(year: Int, today: LocalDate, byMonth: Map<String, Long>): List<Bar> {
        val out = ArrayList<Bar>(12)
        for (month in 1..12) {
            if (year > today.year || (year == today.year && month > today.monthValue)) break
            val key = String.format(java.util.Locale.US, "%04d-%02d", year, month)
            out += Bar(date = key, bytes = byMonth[key] ?: 0L, measured = byMonth.containsKey(key))
        }
        return out
    }

    /**
     * How many days in the window actually have a row.
     *
     * The quota share is divided over these, not over the calendar: a week with three
     * measured days carries three days of quota, not seven.
     */
    fun measuredDays(bars: List<Bar>): Int = bars.count { it.measured }

    /** What the days in the window used, added up. */
    fun total(bars: List<Bar>): Long = bars.filter { it.measured }.sumOf { it.bytes }

    /**
     * The share of the monthly quota the window carries, month by month.
     *
     * Each day of the window carries one day of the quota of the month it falls in, so a
     * window that starts in the month before is not divided by this month's length: on
     * 3 February a window from 25 January used to take ten days out of 28 when it is seven
     * days of January's 31 and three of February's 28.
     *
     * The days the caller sends are the window's measured days, and they are carried by
     * each month in proportion to its share of the window: a week with two measured days
     * carries two days of quota, not seven.
     */
    fun quotaShare(quota: Long, days: Int, start: LocalDate, today: LocalDate): Long {
        if (quota <= 0L) return 0L
        val window = bars(start, today, emptyMap())
        if (window.isEmpty()) return 0L
        // A window with nothing measured still carries a day's share: the ring divides by
        // this, and zero would be a division by zero.
        val shown = days.coerceAtLeast(1)
        var share = 0L
        window.groupBy { it.date.take(7) }.forEach { (month, inMonth) ->
            val first = runCatching { LocalDate.parse(month + "-01") }.getOrNull() ?: return@forEach
            val length = first.lengthOfMonth().toLong()
            share += quota * inMonth.size * shown / (length * window.size)
        }
        return share
    }

    /** How close the month is to its quota, for the ring's colour. */
    fun warning(monthBytes: Long, quota: Long): Warning {
        if (quota <= 0L) return Warning.NONE
        val share = monthBytes.toDouble() / quota.toDouble()
        return when {
            // At 90, not above it: the notice ladder fires its last stage at 90 too, so the
            // ring and the notice never disagree about the same number.
            share >= 0.9 -> Warning.CRITICAL
            share >= 0.75 -> Warning.HIGH
            else -> Warning.NONE
        }
    }

    enum class Kind { DAY, WEEK, MONTH, YEAR, FROM }

    enum class Warning { NONE, HIGH, CRITICAL }

    data class Bar(val date: String, val bytes: Long, val measured: Boolean)
}
