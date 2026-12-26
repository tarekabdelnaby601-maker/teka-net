package com.tarek.tekanet.data.model

enum class CommandType(val wire: String) {
    SYNC_NOW("syncNow"),
    RELOAD_SETTINGS("reloadSettings");

    companion object {
        fun fromWire(value: String?): CommandType? = entries.firstOrNull { it.wire == value }
    }
}

/** A one-shot instruction from the parent to one device. */
data class DeviceCommand(
    val id: String,
    val type: CommandType,
    val payload: Map<String, Any?> = emptyMap(),
    val createdAt: Long = 0L,
    val consumed: Boolean = false,
)

enum class AlertKind(val wire: String) {
    LIMIT_QUARTER("limitQuarter"),
    LIMIT_HALF("limitHalf"),
    LIMIT_THREE_QUARTERS("limitThreeQuarters"),
    LIMIT_NINETY("limitNinety"),
    APP_LIMIT_REACHED("appLimitReached"),
    QUOTA_EXHAUSTED("quotaExhausted"),
    VPN_STOPPED("vpnStopped"),
    USAGE_ACCESS_REVOKED("usageAccessRevoked"),
    CHILD_BLOCKS_LOST("childBlocksLost"),
    /** A block or cap named an app the device no longer has, so it was removed. */
    BLOCK_DROPPED("blockDropped"),
    /** Time rules an older build enforced are gone from this version. */
    TIME_RULES_REMOVED("timeRulesRemoved"),
    /** The platform refused to start the monitoring service, so nothing is enforced. */
    MONITORING_REFUSED("monitoringRefused"),
    /** Every app on the allowlist is gone, so the device fell back to a full cut. */
    WHITELIST_LOST("whitelistLost"),
    OTHER("other");

    companion object {
        fun fromWire(value: String?): AlertKind = entries.firstOrNull { it.wire == value } ?: OTHER
    }
}

/** Something the parent should know about, reported by the device itself. */
data class DeviceAlert(
    val id: String,
    val deviceId: String,
    val deviceName: String,
    val ownerUid: String,
    val kind: AlertKind,
    val detail: String,
    val createdAt: Long,
)
