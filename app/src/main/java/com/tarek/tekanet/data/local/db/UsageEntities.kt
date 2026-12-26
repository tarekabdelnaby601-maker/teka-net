package com.tarek.tekanet.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Cached day totals, so a screen has numbers even with no network. */
@Entity(tableName = "usage_days", primaryKeys = ["deviceId", "date"])
data class UsageDayEntity(
    val deviceId: String,
    val date: String,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val updatedAt: Long,
    val deviceBytes: Long = 0L,
)

@Entity(tableName = "app_usage", primaryKeys = ["deviceId", "date", "packageName"])
data class AppUsageEntity(
    val deviceId: String,
    val date: String,
    val packageName: String,
    val label: String,
    val category: String,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val foregroundMillis: Long,
)

/** Last settings document we saw, as JSON, so the VPN can decide while offline. */
@Entity(tableName = "settings_cache")
data class SettingsCacheEntity(
    @PrimaryKey val deviceId: String,
    val payload: String,
    val updatedAt: Long,
)

/** An app's icon, as the child phone sent it: a small PNG, base64, keyed by package. */
@Entity(tableName = "app_icons", primaryKeys = ["deviceId", "packageName"])
data class AppIconEntity(
    val deviceId: String,
    val packageName: String,
    val png: String,
    val updatedAt: Long,
)

/**
 * The same rule for the stored row.
 *
 * The Room entity and the model are two types carrying the same facts, and the widget and
 * the child's home read the entity: without this overload they called the model's rule on
 * the wrong type. A row for today written within three hours is a measurement; an older one
 * is history, and it must not be drawn as this morning's number.
 */
fun UsageDayEntity?.isCurrentToday(
    nowMillis: Long = com.tarek.tekanet.core.TrustedClock.now(),
): Boolean {
    if (this == null) return false
    if (date != com.tarek.tekanet.domain.Dates.key(nowMillis)) return false
    // Rows written before the field existed carry 0: they are taken at face value.
    if (updatedAt <= 0L) return true
    return nowMillis - updatedAt <= com.tarek.tekanet.data.model.STALE_AFTER_MILLIS
}
