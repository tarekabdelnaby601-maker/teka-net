package com.tarek.tekanet.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Last known copy of a device document, so a screen has something to show offline. */
@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val deviceId: String,
    val familyId: String,
    val familyName: String,
    val role: String,
    val displayName: String,
    val deviceModel: String,
    val androidVersion: Int,
    val lastSeenAt: Long,
    val online: Boolean,
    val cachedAt: Long,
)
