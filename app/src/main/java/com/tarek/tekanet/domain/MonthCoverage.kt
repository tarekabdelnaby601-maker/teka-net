package com.tarek.tekanet.domain

/**
 * Whether a device's month number can be shown, and whether it covers every day so far.
 *
 * The quota cards required a row for every day elapsed, which is unsatisfiable as soon as
 * one day is unfillable: the fill reaches back five days, so a phone that was off for six
 * read as not measured on every quota card until the first of the next month, while the
 * tunnel still cut on the partial sum it had. One rule for every screen: a month with no
 * rows at all is unknown, a month short of days is shown with the days it covers, and the
 * dashboard uses the same test so two screens cannot disagree about one family's total.
 */
object MonthCoverage {

    /** True when the number belongs to the month being shown. */
    fun belongsToMonth(monthKey: String?, thisMonth: String): Boolean = monthKey == thisMonth

    /** False for a phone that has published no row at all this month. */
    fun isKnown(monthDays: Int): Boolean = monthDays > 0

    /** Days elapsed in the month [today] falls in, from the trusted day key. */
    fun daysElapsed(today: String): Int = today.takeLast(2).toIntOrNull() ?: 1

    /** True when the month has a row for every day elapsed so far. */
    fun isComplete(monthDays: Int, today: String): Boolean = monthDays >= daysElapsed(today)

    /** Whether this device's number should be shown at all. */
    fun isShowable(monthKey: String?, thisMonth: String, monthDays: Int): Boolean =
        belongsToMonth(monthKey, thisMonth) && isKnown(monthDays)
}
