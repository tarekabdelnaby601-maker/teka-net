package com.tarek.tekanet.data.model

/** What happens when a device's Wi-Fi quota is used up. Nothing is chosen by default. */
enum class QuotaAction(val wire: String) {
    ALERT("alert"),
    BLOCK_ALL("blockAll");

    companion object {
        /**
         * One cut, not two.
         *
         * The app is Wi-Fi only: off Wi-Fi there is no tunnel at all, so "cut Wi-Fi" and
         * "cut everything" were the same behaviour behind two different names. The old
         * wire value is read as the cut it always acted like.
         */
        fun fromWire(value: String?): QuotaAction = when (value) {
            BLOCK_ALL.wire, "blockWifi" -> BLOCK_ALL
            else -> ALERT
        }
    }
}

/**
 * How a device's internet is decided.
 *
 * AUTO: the quota decides, and the device-wide switch is not what cuts it. MANUAL: nothing
 * cuts automatically, and the device-wide switch is the only thing that does, until it is
 * turned back off.
 */
enum class CutMode(val wire: String) {
    AUTO("auto"),
    MANUAL("manual");

    companion object {
        fun fromWire(value: String?): CutMode = entries.firstOrNull { it.wire == value } ?: AUTO
    }
}

enum class AppCategory(val wire: String) {
    GAMES("games"),
    SOCIAL("social"),
    VIDEO("video"),
    STUDY("study"),
    OTHER("other");

    companion object {
        fun fromWire(value: String?): AppCategory = entries.firstOrNull { it.wire == value } ?: OTHER
    }
}

/**
 * Everything the parent controls for one device.
 *
 * Defaults follow the rule the whole app is built on: usage monitoring and its sync are
 * the only things on out of the box. Every other feature starts OFF and stays off until
 * the parent turns it on for that device.
 *
 * There is no time in this document. The app measures and cuts data on Wi-Fi: no daily
 * limit, no schedules, no bedtime, no screen-off rule. A document written by an older
 * build may still carry those keys; nothing here reads them, so they sit unread and are
 * never written back.
 */
data class DeviceSettings(
    val monitoringEnabled: Boolean = true,
    val syncEnabled: Boolean = true,
    val whitelist: List<String> = emptyList(),
    /** Apps the parent cut off completely, whatever else is on. */
    val blockedApps: List<String> = emptyList(),
    val foregroundOnly: Boolean = false,
    /** Apps that get no network unless they are the app in front. */
    val backgroundBlocked: List<String> = emptyList(),
    /** Minutes between quota and app-limit checks; -1 is continuous. */
    val checkEveryMinutes: Int = 15,
    val wifiQuotaEnabled: Boolean = false,
    val wifiQuotaMb: Int = 0,
    /** A share per day beside the monthly quota; 0 is none. */
    val wifiDailyQuotaMb: Int = 0,
    /** Add what yesterday left of the daily share to today. */
    val wifiCarryOver: Boolean = false,
    val wifiQuotaAction: QuotaAction = QuotaAction.ALERT,
    /**
     * The internet package the family actually pays for, in MB. Set by the parent, on the
     * parent's own document, and read only by the dashboard.
     *
     * Nothing cuts on this and nothing ever will: it is the size of the line, compared
     * with what the phones measured. A quota is a different thing and lives on each
     * device, where it is enforced.
     */
    val packageMb: Int = 0,
    /** AUTO follows the rules; MANUAL means the device-wide switch is the only cutter. */
    val cutMode: CutMode = CutMode.AUTO,
    /** The device-wide switch. Only acts in MANUAL, and never expires by itself. */
    val cutInternet: Boolean = false,
    val perAppDataLimitsEnabled: Boolean = false,
    val perAppDataLimitsMb: Map<String, Int> = emptyMap(),
    val updatedAt: Long = 0L,
    /**
     * The feature areas switched OFF on this phone.
     *
     * Empty means everything is on, so an existing family sees no change and nothing needs
     * migrating. Monitoring and usage sync are not in here: they already exist as their own
     * fields, and a second source of truth for them is how two screens start disagreeing.
     */
    val disabledFeatures: List<String> = emptyList(),
    /** Wi-Fi name the rules apply on; empty means every Wi-Fi. */
    val homeSsid: String = "",
    /** A top-up for one month only ("2026-12"): the set limit itself never moves. */
    val quotaExtraMb: Int = 0,
    val quotaExtraMonth: String = "",
    /** The same for one day only ("2026-12-27"). */
    val dailyExtraMb: Int = 0,
    val dailyExtraDay: String = "",
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "monitoringEnabled" to monitoringEnabled,
        "syncEnabled" to syncEnabled,
        "whitelist" to whitelist,
        "blockedApps" to blockedApps,
        "foregroundOnly" to foregroundOnly,
        "backgroundBlocked" to backgroundBlocked,
        "wifiQuotaEnabled" to wifiQuotaEnabled,
        "checkEveryMinutes" to checkEveryMinutes,
        "wifiQuotaMb" to wifiQuotaMb,
        "wifiDailyQuotaMb" to wifiDailyQuotaMb,
        "wifiCarryOver" to wifiCarryOver,
        "wifiQuotaAction" to wifiQuotaAction.wire,
        "packageMb" to packageMb,
        "cutMode" to cutMode.wire,
        "cutInternet" to cutInternet,
        "perAppDataLimitsEnabled" to perAppDataLimitsEnabled,
        "perAppDataLimitsMb" to perAppDataLimitsMb,
        "disabledFeatures" to disabledFeatures,
        "homeSsid" to homeSsid,
        "quotaExtraMb" to quotaExtraMb,
        "quotaExtraMonth" to quotaExtraMonth,
        "dailyExtraMb" to dailyExtraMb,
        "dailyExtraDay" to dailyExtraDay,
    )

    /**
     * Only the keys whose value differs from the copy that was read.
     *
     * A save writes these and nothing else, so a document that is missing a field, or one
     * that another phone changed a moment ago, is never turned into a full map by a save.
     */
    fun changedFrom(previous: DeviceSettings): Map<String, Any?> {
        val now = toMap()
        val before = previous.toMap()
        return now.filter { (key, value) -> before[key] != value }
    }

    companion object {
        fun fromMap(map: Map<String, Any?>?): DeviceSettings {
            if (map == null) return DeviceSettings()
            return DeviceSettings(
                monitoringEnabled = map.bool("monitoringEnabled", true),
                syncEnabled = map.bool("syncEnabled", true),
                whitelist = map.stringList("whitelist"),
                blockedApps = map.stringList("blockedApps"),
                foregroundOnly = map.bool("foregroundOnly"),
                backgroundBlocked = map.stringList("backgroundBlocked"),
                wifiQuotaEnabled = map.bool("wifiQuotaEnabled"),
                checkEveryMinutes = map.int("checkEveryMinutes").let { if (it == 0) 15 else it },
                wifiQuotaMb = map.int("wifiQuotaMb"),
                wifiDailyQuotaMb = map.int("wifiDailyQuotaMb"),
                wifiCarryOver = map.bool("wifiCarryOver"),
                wifiQuotaAction = QuotaAction.fromWire(map["wifiQuotaAction"] as? String),
                packageMb = map.int("packageMb"),
                cutMode = CutMode.fromWire(map["cutMode"] as? String),
                cutInternet = map.bool("cutInternet"),
                perAppDataLimitsEnabled = map.bool("perAppDataLimitsEnabled"),
                perAppDataLimitsMb = map.intMap("perAppDataLimitsMb"),
                disabledFeatures = map.stringList("disabledFeatures"),
                homeSsid = map["homeSsid"] as? String ?: "",
                quotaExtraMb = map.int("quotaExtraMb"),
                quotaExtraMonth = map["quotaExtraMonth"] as? String ?: "",
                dailyExtraMb = map.int("dailyExtraMb"),
                dailyExtraDay = map["dailyExtraDay"] as? String ?: "",
            )
        }
    }
}

internal fun Map<String, Any?>.bool(key: String, default: Boolean = false): Boolean =
    this[key] as? Boolean ?: default

internal fun Map<String, Any?>.int(key: String, default: Int = 0): Int =
    (this[key] as? Number)?.toInt() ?: default

internal fun Map<String, Any?>.stringList(key: String): List<String> =
    (this[key] as? List<*>).orEmpty().mapNotNull { it as? String }

internal fun Map<String, Any?>.intMap(key: String): Map<String, Int> =
    (this[key] as? Map<*, *>).orEmpty()
        .mapNotNull { entry ->
            val key0 = entry.key as? String ?: return@mapNotNull null
            val value0 = (entry.value as? Number)?.toInt() ?: return@mapNotNull null
            key0 to value0
        }
        .toMap()
