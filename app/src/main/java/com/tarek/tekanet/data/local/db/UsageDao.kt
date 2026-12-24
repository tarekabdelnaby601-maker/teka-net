package com.tarek.tekanet.data.local.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageDao {

    @Query("SELECT COUNT(*) FROM usage_days WHERE deviceId = :deviceId AND date >= :from AND date <= :to")
    suspend fun daysBetween(deviceId: String, from: String, to: String): Int

    @Query("SELECT * FROM usage_days WHERE deviceId = :deviceId ORDER BY date DESC LIMIT :limit")
    fun observeDays(deviceId: String, limit: Int = 31): Flow<List<UsageDayEntity>>

    @Query("SELECT * FROM usage_days WHERE deviceId = :deviceId AND date = :date LIMIT 1")
    fun observeDay(deviceId: String, date: String): Flow<UsageDayEntity?>

    @Query("SELECT * FROM app_usage WHERE deviceId = :deviceId AND date = :date ORDER BY wifiBytes DESC")
    fun observeApps(deviceId: String, date: String): Flow<List<AppUsageEntity>>

    @Query("SELECT * FROM app_usage WHERE deviceId = :deviceId AND packageName = :packageName ORDER BY date DESC LIMIT :limit")
    fun observeAppHistory(deviceId: String, packageName: String, limit: Int = 31): Flow<List<AppUsageEntity>>

    @Query("SELECT * FROM usage_days WHERE deviceId = :deviceId AND date = :date LIMIT 1")
    suspend fun day(deviceId: String, date: String): UsageDayEntity?

    @Query("SELECT MAX(date) FROM usage_days WHERE deviceId = :deviceId")
    suspend fun latestDate(deviceId: String): String?

    /**
     * Wi-Fi bytes over a run of stored days, the same rows the parent's screen adds up.
     *
     * Bounded on both sides: an open-ended sum counted two months at once whenever the
     * device clock moved back, and the child was cut off on the first of the month.
     */
    @Query(
        "SELECT COALESCE(SUM(wifiBytes), 0) FROM usage_days " +
            "WHERE deviceId = :deviceId AND date >= :fromDate AND date < :toDate",
    )
    suspend fun wifiBytesBetween(deviceId: String, fromDate: String, toDate: String): Long

    @Upsert
    suspend fun upsertDays(days: List<UsageDayEntity>)

    @Upsert
    suspend fun upsertApps(apps: List<AppUsageEntity>)

    @Query("DELETE FROM app_usage WHERE deviceId = :deviceId AND date = :date AND packageName NOT IN (:keep)")
    suspend fun pruneApps(deviceId: String, date: String, keep: List<String>)

    @Query("DELETE FROM usage_days WHERE deviceId = :deviceId AND date < :keepFrom")
    suspend fun pruneDays(deviceId: String, keepFrom: String)

    @Query("SELECT * FROM app_icons WHERE deviceId = :deviceId")
    fun observeIcons(deviceId: String): Flow<List<AppIconEntity>>

    @Query("SELECT * FROM app_icons WHERE deviceId = :deviceId")
    suspend fun icons(deviceId: String): List<AppIconEntity>

    @Upsert
    suspend fun upsertIcons(icons: List<AppIconEntity>)

    @Query("DELETE FROM app_icons WHERE deviceId = :deviceId")
    suspend fun clearIcons(deviceId: String)

    @Query("SELECT * FROM settings_cache WHERE deviceId = :deviceId LIMIT 1")
    suspend fun cachedSettings(deviceId: String): SettingsCacheEntity?

    @Upsert
    suspend fun cacheSettings(entity: SettingsCacheEntity)
}
