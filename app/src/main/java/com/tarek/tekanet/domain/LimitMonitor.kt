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

        /**
         * The last stage, at the point the ring turns red.
         *
         * Without it the ladder stopped at three quarters while the ring went red at 90, so
         * a child could be at 89% with the ring orange and no notice, or past 90 with a red
         * ring and the last thing the parent heard being 75.
         */
        CRITICAL(90),
    }

    /**
     * The notice a stage sends, and the marker that keeps it to once a month.
     *
     * Here rather than in the service so the ladder is one table: the kind, the marker and
     * the percentage have to agree, and a stage added without its kind was exactly how the
     * ladder stopped at 75 while the ring turned red at 90.
     */
    fun kindOf(stage: Stage): com.tarek.tekanet.data.model.AlertKind = when (stage) {
        Stage.QUARTER -> com.tarek.tekanet.data.model.AlertKind.LIMIT_QUARTER
        Stage.HALF -> com.tarek.tekanet.data.model.AlertKind.LIMIT_HALF
        Stage.THREE_QUARTERS -> com.tarek.tekanet.data.model.AlertKind.LIMIT_THREE_QUARTERS
        Stage.CRITICAL -> com.tarek.tekanet.data.model.AlertKind.LIMIT_NINETY
    }

    /** The marker a stage spends: one per stage per month, so each fires once. */
    fun markerOf(stage: Stage, month: String): String = "quotaStage:$month:${stage.name}"

    /** The highest stage the data usage has passed, or null before the first quarter. */
    fun stageReached(usedBytes: Long, quotaBytes: Long): Stage? {
        if (quotaBytes <= 0L || usedBytes <= 0L) return null
        val percent = (usedBytes * 100L / quotaBytes).toInt()
        return when {
            percent >= Stage.CRITICAL.percent -> Stage.CRITICAL
            percent >= Stage.THREE_QUARTERS.percent -> Stage.THREE_QUARTERS
            percent >= Stage.HALF.percent -> Stage.HALF
            percent >= Stage.QUARTER.percent -> Stage.QUARTER
            else -> null
        }
    }
}
