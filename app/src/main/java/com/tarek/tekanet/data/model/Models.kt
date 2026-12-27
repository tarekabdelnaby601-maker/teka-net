package com.tarek.tekanet.data.model

/** The only two roles the app has. A child device can never become a parent. */
enum class DeviceRole(val wire: String) {
    PARENT("parent"),
    CHILD("child");

    companion object {
        fun fromWire(value: String?): DeviceRole? = when (value) {
            PARENT.wire -> PARENT
            CHILD.wire -> CHILD
            else -> null
        }
    }
}

data class Family(
    val id: String,
    val name: String,
    val parentUid: String,
)

/** One phone in the family, as stored under families/{familyId}/devices/{deviceId}. */
data class DeviceDoc(
    val deviceId: String,
    val familyId: String,
    val familyName: String,
    val role: DeviceRole,
    val ownerUid: String,
    val displayName: String,
    val deviceModel: String,
    /** Build.MANUFACTURER, so a report from one of the family's phones is identifiable. */
    val manufacturer: String = "",
    val androidVersion: Int,
    /** Build.VERSION.RELEASE ("14", "15"), which says more than the API level alone. */
    val androidRelease: String = "",
    val appVersion: String,
    val pairedAt: Long,
    val lastSeenAt: Long,
    val online: Boolean,
    val fcmToken: String?,
    val settings: DeviceSettings = DeviceSettings(),
    val monitoringActive: Boolean = false,
    val vpnActive: Boolean = false,
    val usageAccessGranted: Boolean = false,
    /** Every cut in this app is a Wi-Fi cut, so the parent needs to see this. */
    val onWifi: Boolean = false,
    /**
     * Wi-Fi bytes this phone has used since the 1st, as the phone itself counted them.
     *
     * This is the number the tunnel cuts on, published so every screen shows that same
     * number instead of three different sums of the stored days.
     */
    val monthBytes: Long = 0L,
    /**
     * The month [monthBytes] was counted in ("2026-12").
     *
     * A phone that stops reporting keeps the last number it published, and on the 1st that
     * number belongs to the month before: the package card showed it as this month's use.
     */
    val monthKey: String = "",
    /** Whether this phone has granted the VPN consent the cut needs. */
    val vpnConsent: Boolean = false,
    /** Whether this phone allows this app to post notifications at all. */
    val notificationsGranted: Boolean = false,
    /** How many days of the month this phone has rows for. */
    val monthDays: Int = 0,
    /** The last time this phone finished a monitoring check. */
    val lastCheckAt: Long = 0L,
    /** "home", "unsure", "other", "off" (no Wi-Fi), or empty when not reported. */
    val netState: String = "",
)

/** A short-lived pairing code, stored under pairingCodes/{code}. */
data class PairingCode(
    val code: String,
    val familyId: String,
    val familyName: String,
    val expiresAtMillis: Long,
)

/** What this phone knows about itself, kept on the device only. */
data class LocalSession(
    val deviceId: String = "",
    val deviceLabel: String = "",
    val role: DeviceRole? = null,
    val familyId: String? = null,
    val familyName: String? = null,
    val hasPin: Boolean = false,
) {
    val isPaired: Boolean get() = role != null && !familyId.isNullOrBlank()
    val isParent: Boolean get() = role == DeviceRole.PARENT
    val isChild: Boolean get() = role == DeviceRole.CHILD
}

data class PinRecord(val hash: String, val salt: String)
