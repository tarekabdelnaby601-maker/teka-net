package com.tarek.tekanet.domain

/**
 * How far the app's own measurement is from Android's own counter for the same day.
 *
 * Both numbers are real, and they are never identical: Android counts traffic this app
 * cannot see (tethering, UIDs that are gone, system services), and the operator counts
 * from the other side of the radio. A few percent apart is normal; far apart means
 * something is worth looking at.
 */
data class AccuracyReport(
    val appBytes: Long,
    val androidBytes: Long,
) {
    val diffBytes: Long get() = androidBytes - appBytes

    /** Signed percentage of the app's own number, so the direction is visible. */
    val diffPercent: Int
        get() = if (appBytes <= 0L) 0 else ((diffBytes * 100.0) / appBytes).toInt()

    /** Judged on the rounded figure, so the verdict and the sentence cannot disagree. */
    val acceptable: Boolean get() = gapPercentRounded <= ACCEPTABLE_PERCENT

    /**
     * Whether this is worth flagging.
     *
     * Both directions matter. Above Android's own total is impossible, and far below it
     * means this app is missing most of what the phone used - which reads as "your child
     * used nothing" when it is the measurement that is short.
     */
    val worthChecking: Boolean get() = !acceptable

    /** The size of the gap, always positive, for a sentence that has no direction. */
    val gapPercent: Int get() = kotlin.math.abs(diffPercent)

    /** Rounded, so 99.6 does not print as 99 beside "0 بايت". */
    val gapPercentRounded: Int get() = kotlin.math.round(kotlin.math.abs(diffPercent.toDouble())).toInt()

    companion object {
        /**
         * Wider than it looks, because the two numbers are not the same measurement: the
         * rows exclude this app's own uid and Android's total is the whole phone. A speed
         * test alone moves megabytes under our uid.
         */
        const val ACCEPTABLE_PERCENT = 15
    }
}
