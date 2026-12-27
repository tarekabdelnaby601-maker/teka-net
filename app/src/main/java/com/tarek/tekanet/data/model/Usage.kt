package com.tarek.tekanet.data.model

/** One app's slice of a day on one device. */
data class AppUsage(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val wifiBytes: Long,
    /** Written as zero and never counted: this app is Wi-Fi only. Kept so older
     *  documents still parse. */
    val mobileBytes: Long,
    val foregroundMillis: Long,
) {
    val totalBytes: Long get() = wifiBytes

    fun toMap(): Map<String, Any?> = mapOf(
        "packageName" to packageName,
        "label" to label,
        "category" to category.wire,
        "wifiBytes" to wifiBytes,
        "mobileBytes" to mobileBytes,
        "foregroundMillis" to foregroundMillis,
    )

    companion object {
        fun fromMap(map: Map<*, *>): AppUsage? {
            val packageName = map["packageName"] as? String ?: return null
            return AppUsage(
                packageName = packageName,
                label = map["label"] as? String ?: packageName,
                category = AppCategory.fromWire(map["category"] as? String),
                wifiBytes = (map["wifiBytes"] as? Number)?.toLong() ?: 0L,
                mobileBytes = (map["mobileBytes"] as? Number)?.toLong() ?: 0L,
                foregroundMillis = (map["foregroundMillis"] as? Number)?.toLong() ?: 0L,
            )
        }
    }
}

/** One day of usage for one device, stored as devices/{id}/usage/{yyyy-MM-dd}. */
data class UsageDay(
    val date: String,
    val deviceId: String,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val apps: List<AppUsage>,
    val updatedAt: Long = 0L,
    /** Android's own whole-device total for the day, summed over UIDs. 0 = not measured. */
    val deviceBytes: Long = 0L,
    /**
     * Seconds this phone was actually connected to Wi-Fi during the day.
     *
     * The one thing an average speed needs and nothing else in the app had: bytes divided
     * by the time the phone was on Wi-Fi, not by the hours in a day.
     */
    val connectedSeconds: Long = 0L,
) {
    val totalBytes: Long get() = wifiBytes

    fun toMap(): Map<String, Any?> = mapOf(
        "date" to date,
        "deviceId" to deviceId,
        "wifiBytes" to wifiBytes,
        "mobileBytes" to mobileBytes,
        "deviceBytes" to deviceBytes,
        "connectedSeconds" to connectedSeconds,
        // When this row was last written. Without it the parent's screens could not tell
        // a live number from one that stopped arriving days ago.
        "updatedAt" to updatedAt,
        // Already bounded by the collector, which keeps the apps a rule is set on in the
        // list. Truncating again here would drop exactly those rows and leave a per-app
        // limit judged against an app the parent's screen could not show.
        "apps" to apps.sortedByDescending { it.totalBytes }.map { it.toMap() },
    )

    companion object {
        fun fromMap(date: String, deviceId: String, map: Map<String, Any?>): UsageDay = UsageDay(
            date = date,
            deviceId = deviceId,
            wifiBytes = (map["wifiBytes"] as? Number)?.toLong() ?: 0L,
            mobileBytes = (map["mobileBytes"] as? Number)?.toLong() ?: 0L,
            deviceBytes = (map["deviceBytes"] as? Number)?.toLong() ?: 0L,
            connectedSeconds = (map["connectedSeconds"] as? Number)?.toLong() ?: 0L,
            updatedAt = (map["updatedAt"] as? Number)?.toLong() ?: 0L,
            apps = (map["apps"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(AppUsage::fromMap) },
        )
    }
}

/**
 * Whether a stored day can still speak for "today".
 *
 * A phone that never sent anything has no document, and a phone that stopped sending keeps
 * an old one; both showed as 0 bytes, which reads as "used nothing today". Only a row for
 * today, written within the last [STALE_AFTER_MILLIS], counts as a measurement.
 */
fun UsageDay?.isCurrentToday(
    // The trusted clock, not the device clock: this decides whether a row still speaks for
    // today, and a phone whose date was moved must not decide that for itself.
    nowMillis: Long = com.tarek.tekanet.core.TrustedClock.now(),
): Boolean {
    if (this == null) return false
    val today = com.tarek.tekanet.domain.Dates.key(nowMillis)
    if (date != today) return false
    // Rows written before the field existed carry 0: they are taken at face value.
    if (updatedAt <= 0L) return true
    return nowMillis - updatedAt <= STALE_AFTER_MILLIS
}

/** Three syncs' worth. Past that the number is history, not today. */
internal const val STALE_AFTER_MILLIS = 3L * 60L * 60L * 1000L
