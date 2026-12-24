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
