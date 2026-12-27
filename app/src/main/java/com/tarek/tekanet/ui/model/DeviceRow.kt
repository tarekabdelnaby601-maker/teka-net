package com.tarek.tekanet.ui.model

import com.tarek.tekanet.data.local.db.DeviceEntity
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceRole

/** A device as a list row shows it, whether it came from Firestore or the Room cache. */
data class DeviceRow(
    val deviceId: String,
    val displayName: String,
    val role: DeviceRole,
    val online: Boolean,
    val lastSeenAt: Long,
    val deviceModel: String,
)

fun DeviceDoc.toRow(): DeviceRow = DeviceRow(
    deviceId = deviceId,
    displayName = displayName,
    role = role,
    online = online,
    lastSeenAt = lastSeenAt,
    deviceModel = deviceModel,
)

fun DeviceEntity.toRow(): DeviceRow = DeviceRow(
    deviceId = deviceId,
    displayName = displayName,
    role = DeviceRole.fromWire(role) ?: DeviceRole.CHILD,
    online = online,
    lastSeenAt = lastSeenAt,
    deviceModel = deviceModel,
)
