package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.DeviceSettings

/**
 * How often the quota and the app limits are checked. The 15-minute worker stays as it is
 * for the sync; shorter choices add a loop in the service, longer ones skip the check.
 */
object CheckInterval {

    const val CONTINUOUS = -1
    const val DEFAULT_MINUTES = 15
    const val MAX_MINUTES = 30 * 24 * 60
    private const val CONTINUOUS_MILLIS = 30_000L
    private const val MINUTE = 60_000L

    /** The pause of the service's own loop, or null when the 15-minute check is enough. */
    fun loopMillis(settings: DeviceSettings): Long? {
        val minutes = settings.checkEveryMinutes
        return when {
            minutes == CONTINUOUS -> CONTINUOUS_MILLIS
            minutes in 1 until DEFAULT_MINUTES -> minutes * MINUTE
            else -> null
        }
    }

    /** Changes with the day and with the limits, so either one makes a check due at once. */
    fun signature(settings: DeviceSettings, day: String): String = listOf(
        day,
        settings.monitoringEnabled,
        settings.wifiQuotaEnabled,
        settings.wifiQuotaMb,
        settings.wifiDailyQuotaMb,
        settings.quotaExtraMb,
        settings.dailyExtraMb,
        settings.perAppDataLimitsEnabled,
        settings.perAppDataLimitsMb.toSortedMap(),
        settings.checkEveryMinutes,
    ).joinToString(",")

    /** [last] is "time|signature" of the previous check. */
    fun due(settings: DeviceSettings, last: String?, signature: String, now: Long): Boolean {
        val minutes = settings.checkEveryMinutes
        if (minutes <= DEFAULT_MINUTES) return true
        if (last == null) return true
        val at = last.substringBefore('|').toLongOrNull() ?: return true
        if (last.substringAfter('|') != signature) return true
        // Two minutes of slack: the worker never fires to the second.
        val elapsed = now - at
        return elapsed < 0 || elapsed >= (minutes - 2) * MINUTE
    }
}
