package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.DeviceSettings

/** The daily share that sits beside the monthly quota. Only works while the monthly one is on. */
object DailyQuota {

    private const val MB = 1_000_000L

    /** Today's allowance: the daily share, plus what yesterday left of it when carrying over. */
    fun allowance(settings: DeviceSettings, yesterdayBytes: Long?): Long {
        val daily = settings.wifiDailyQuotaMb * MB
        val carried = if (settings.wifiCarryOver && yesterdayBytes != null) {
            (daily - yesterdayBytes).coerceAtLeast(0L)
        } else {
            0L
        }
        return daily + carried
    }

    /** Either the month is used up, or today's allowance is. */
    fun spent(
        settings: DeviceSettings,
        monthBytes: Long,
        todayBytes: Long?,
        yesterdayBytes: Long?,
    ): Boolean = monthBytes >= settings.wifiQuotaMb * MB ||
        (
            settings.wifiDailyQuotaMb > 0 && todayBytes != null &&
                todayBytes >= allowance(settings, yesterdayBytes)
            )
}
