package com.tarek.tekanet.data.model

/**
 * One app installed on a child phone, as the parent sees it.
 *
 * The parent phone cannot read another phone's package list or icons, so the device
 * publishes this list itself and the parent keeps a copy.
 */
data class AppInfo(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val system: Boolean,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "packageName" to packageName,
        "label" to label,
        "category" to category.wire,
        "system" to system,
    )

    companion object {
        fun fromMap(map: Map<*, *>): AppInfo? {
            val packageName = map["packageName"] as? String ?: return null
            return AppInfo(
                packageName = packageName,
                label = map["label"] as? String ?: packageName,
                category = AppCategory.fromWire(map["category"] as? String),
                system = map["system"] as? Boolean ?: false,
            )
        }
    }
}

/** The whole installed list for one device, stored as devices/{id}/inventory/current. */
data class AppInventory(
    val deviceId: String,
    val apps: List<AppInfo>,
    val updatedAt: Long = 0L,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "apps" to apps.map { it.toMap() },
        "count" to apps.size,
        "updatedAt" to updatedAt,
    )

    companion object {
        const val MAX_APPS = 250

        fun fromMap(deviceId: String, map: Map<String, Any?>): AppInventory = AppInventory(
            deviceId = deviceId,
            apps = (map["apps"] as? List<*>).orEmpty()
                .mapNotNull { (it as? Map<*, *>)?.let(AppInfo::fromMap) }
                .take(MAX_APPS),
            // The phone writes this with FieldValue.serverTimestamp(), so it comes back
            // as a Timestamp, not a number. Reading only Number left it at 0 on every
            // parent phone, which is why the list could never say how old it was.
            updatedAt = when (val stamp = map["updatedAt"]) {
                is com.google.firebase.Timestamp -> stamp.toDate().time
                is Number -> stamp.toLong()
                else -> 0L
            },
        )
    }
}
