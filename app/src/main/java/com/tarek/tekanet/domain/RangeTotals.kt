package com.tarek.tekanet.domain

/**
 * One number per day for a range, from the two tables that hold days.
 *
 * `usage_days` keeps 31 days of day totals; `app_usage` keeps 366 days of per-app rows. A
 * range longer than a month therefore has no day rows at all, and a range inside a month
 * has both. The day's own row is the accurate one - it counts bytes the per-app table
 * dropped when a day had more than two hundred apps - so it wins wherever it exists, and
 * the per-app sum fills the rest.
 */
object RangeTotals {

    fun perDay(dayTotals: Map<String, Long>, appTotals: Map<String, Long>): Map<String, Long> =
        (dayTotals.keys + appTotals.keys).associateWith { day ->
            dayTotals[day] ?: appTotals[day] ?: 0L
        }

    fun total(days: Map<String, Long>): Long = days.values.sum()

    /** A day counts as measured when either table has a row for it. */
    fun measured(days: Map<String, Long>): Int = days.size
}
