package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.DeviceSettings

/** The daily share that sits beside the monthly quota. Only works while the monthly one is on. */
object DailyQuota {

    private const val MB = 1_000_000L

    /** This month's top-up, or 0: last month's one has ended. */
    fun monthExtraMb(settings: DeviceSettings): Int =
        if (settings.quotaExtraMb > 0 &&
            settings.quotaExtraMonth == com.tarek.tekanet.core.TrustedClock.monthKey()
        ) {
            settings.quotaExtraMb
        } else {
            0
        }

    fun dayExtraMb(settings: DeviceSettings): Int =
        if (settings.dailyExtraMb > 0 &&
            settings.dailyExtraDay == com.tarek.tekanet.core.TrustedClock.dayKey()
        ) {
            settings.dailyExtraMb
        } else {
            0
        }

    /** The monthly limit in force: the set one plus this month's top-up; 0 stays "none". */
    fun monthLimitMb(settings: DeviceSettings): Int =
        if (settings.wifiQuotaMb <= 0) 0 else settings.wifiQuotaMb + monthExtraMb(settings)

    /** Today's allowance: the daily share, plus what yesterday left of it when carrying over. */
    fun allowance(settings: DeviceSettings, yesterdayBytes: Long?): Long {
        val daily = settings.wifiDailyQuotaMb * MB
        val carried = if (settings.wifiCarryOver && yesterdayBytes != null) {
            (daily - yesterdayBytes).coerceAtLeast(0L)
        } else {
            0L
        }
        return daily + carried + dayExtraMb(settings) * MB
    }

    /** Either the month is used up, or today's allowance is. */
    fun spent(
        settings: DeviceSettings,
        monthBytes: Long,
        todayBytes: Long?,
        yesterdayBytes: Long?,
    ): Boolean {
        val daily = settings.wifiDailyQuotaMb > 0 && todayBytes != null &&
            todayBytes >= allowance(settings, yesterdayBytes)
        dailyReached = daily
        return (settings.wifiQuotaMb > 0 && monthBytes >= monthLimitMb(settings) * MB) || daily
    }

    /** The daily answer from the last check, for the screens that hold only the month. */
    @Volatile
    var dailyReached = false
        private set
}
