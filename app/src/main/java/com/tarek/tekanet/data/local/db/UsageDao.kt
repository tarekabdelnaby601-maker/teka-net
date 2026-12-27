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

    /** The days this phone already has a row for, from a date on. */
    @Query("SELECT date FROM usage_days WHERE deviceId = :deviceId AND date >= :from ORDER BY date")
    suspend fun storedDatesSince(deviceId: String, from: String): List<String>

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


    /**
     * One row per app over a run of stored days: the same rows the day view reads, added
     * up. Used by the child's home, whose day/week/month selector has to change the
     * numbers it shows rather than only the label above them.
     */
    @Query(
        "SELECT packageName, MAX(label) AS label, SUM(wifiBytes) AS wifiBytes " +
            "FROM app_usage WHERE deviceId = :deviceId AND date IN (:dates) " +
            "GROUP BY packageName ORDER BY wifiBytes DESC",
    )
    fun observeAppsOn(deviceId: String, dates: List<String>): Flow<List<AppRangeRow>>

    /**
     * The stored day rows over a run of days, oldest first.
     *
     * Not `daysBetween`: that one counts days and returns an Int, and two functions with the
     * same name and the same parameter types are a conflicting overload whatever the return
     * type is.
     */
    @Query(
        "SELECT * FROM usage_days WHERE deviceId = :deviceId AND date >= :fromDate " +
            "AND date <= :toDate ORDER BY date",
    )
    suspend fun dayRowsBetween(deviceId: String, fromDate: String, toDate: String): List<UsageDayEntity>

    /**
     * One total per day, added up from the per-app rows.
     *
     * The only way to answer a range longer than the 31 stored day rows: the per-app table
     * keeps a year.
     */
    @Query(
        "SELECT date AS date, COALESCE(SUM(wifiBytes), 0) AS wifiBytes FROM app_usage " +
            "WHERE deviceId = :deviceId AND date >= :fromDate AND date <= :toDate " +
            "GROUP BY date ORDER BY date",
    )
    suspend fun appTotalsByDate(
        deviceId: String,
        fromDate: String,
        toDate: String,
    ): List<DayTotalRow>

    /** Per-app totals over a run of days, biggest first. */
    @Query(
        "SELECT packageName, MAX(label) AS label, COALESCE(SUM(wifiBytes), 0) AS wifiBytes " +
            "FROM app_usage WHERE deviceId = :deviceId AND date >= :fromDate " +
            "AND date <= :toDate GROUP BY packageName ORDER BY wifiBytes DESC",
    )
    suspend fun appTotalsByPackage(
        deviceId: String,
        fromDate: String,
        toDate: String,
    ): List<AppRangeRow>

    @Upsert
    suspend fun upsertDays(days: List<UsageDayEntity>)

    @Upsert
    suspend fun upsertApps(apps: List<AppUsageEntity>)

    @Query("DELETE FROM app_usage WHERE deviceId = :deviceId AND date = :date AND packageName NOT IN (:keep)")
    suspend fun pruneApps(deviceId: String, date: String, keep: List<String>)

    @Query("DELETE FROM usage_days WHERE deviceId = :deviceId AND date < :keepFrom")
    suspend fun pruneDays(deviceId: String, keepFrom: String)

    /** Per-app rows had no age limit at all: up to 200 rows a day, for ever. */
    @Query("DELETE FROM app_usage WHERE deviceId = :deviceId AND date < :keepFrom")
    suspend fun pruneAppsOlderThan(deviceId: String, keepFrom: String)

    @Query("SELECT * FROM app_icons WHERE deviceId = :deviceId")
    fun observeIcons(deviceId: String): Flow<List<AppIconEntity>>

    @Query("SELECT * FROM app_icons WHERE deviceId = :deviceId")
    suspend fun icons(deviceId: String): List<AppIconEntity>

    @Query("SELECT * FROM app_icons")
    fun observeAllIcons(): Flow<List<AppIconEntity>>

    @Upsert
    suspend fun upsertIcons(icons: List<AppIconEntity>)

    @Query("DELETE FROM app_icons WHERE deviceId = :deviceId")
    suspend fun clearIcons(deviceId: String)

    @Query("SELECT * FROM settings_cache WHERE deviceId = :deviceId LIMIT 1")
    suspend fun cachedSettings(deviceId: String): SettingsCacheEntity?

    @Upsert
    suspend fun cacheSettings(entity: SettingsCacheEntity)
}

/** One day's total, built from the per-app rows: a year has no day rows to read. */
data class DayTotalRow(
    val date: String,
    val wifiBytes: Long,
)

/** Totals for one app across the selected days. */
data class AppRangeRow(
    val packageName: String,
    val label: String,
    val wifiBytes: Long,
)
