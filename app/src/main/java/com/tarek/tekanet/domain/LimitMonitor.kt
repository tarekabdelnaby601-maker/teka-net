package com.tarek.tekanet.domain

/**
 * The staged data notices: a quarter, a half and three quarters of the data quota.
 *
 * Data is what the family pays for, so the notices count bytes against the quota, not
 * minutes. Pure functions: the caller owns the "already sent" bookkeeping, so a restart
 * cannot replay a notice and the stages stay monotonic within a period.
 */
object LimitMonitor {

    enum class Stage(val percent: Int) {
        QUARTER(25),
        HALF(50),
        THREE_QUARTERS(75),
    }

    /** The highest stage the data usage has passed, or null before the first quarter. */
    fun stageReached(usedBytes: Long, quotaBytes: Long): Stage? {
        if (quotaBytes <= 0L || usedBytes <= 0L) return null
        val percent = (usedBytes * 100L / quotaBytes).toInt()
        return when {
            percent >= Stage.THREE_QUARTERS.percent -> Stage.THREE_QUARTERS
            percent >= Stage.HALF.percent -> Stage.HALF
            percent >= Stage.QUARTER.percent -> Stage.QUARTER
            else -> null
        }
    }
}
