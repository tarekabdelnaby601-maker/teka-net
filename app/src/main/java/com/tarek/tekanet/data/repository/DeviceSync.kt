package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.FieldValue
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.data.remote.AuthRepository
import android.content.Context
import android.net.VpnService
import com.tarek.tekanet.data.remote.FirestorePaths
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/** What the device reports about its own state, so the dashboard can show it. */
data class DeviceStatus(
    val monitoringActive: Boolean = false,
    val vpnActive: Boolean = false,
    val usageAccessGranted: Boolean = false,
)

/**
 * Refreshes this phone's own document: presence, app version, FCM token and status.
 * Safe to call on every launch and after every sync.
 */
@Singleton
class DeviceSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
    private val sessionRepository: SessionRepository,
    private val usageRepository: UsageRepository,
) {
    private fun monthKey(): String = com.tarek.tekanet.core.TrustedClock.monthKey()


    private fun isOnWifi(): Boolean = runCatching {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
            ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        manager.getNetworkCapabilities(network)
            ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    suspend fun syncNow(status: DeviceStatus? = null) {
        if (!firebase.isConfigured) return
        val session = sessionRepository.current()
        val familyId = session.familyId ?: return
        val deviceId = session.deviceId
        if (deviceId.isBlank() || session.role == null) return

        auth.ensureSignedIn()

        val updates = mutableMapOf<String, Any>(
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "lastSyncAt" to FieldValue.serverTimestamp(),
            "appVersion" to BuildConfig.VERSION_NAME,
            // What this phone is, in a form the parent can read back when something goes
            // wrong on it: the make and the Android release, not just the model string.
            "manufacturer" to android.os.Build.MANUFACTURER.orEmpty(),
            "androidRelease" to android.os.Build.VERSION.RELEASE.orEmpty(),
            // Wi-Fi is the only connection this app acts on, so the parent's screen says
            // whether the device is on it instead of pretending a switch would bite.
            "onWifi" to isOnWifi(),
            // The month's Wi-Fi bytes, from the same counter the tunnel cuts on, so the
            // parent's screen and the phone cannot disagree about what is left.
            // The month's number, written only when the read succeeded: a zero from a
            // failed read told the parent the child had used nothing this month.
            *runCatching {
                // One key for the three reads below: read three times, a write that crossed
                // midnight put last month's bytes under this month's key with zero days
                // covered, and the dashboard dropped the device while the widget showed the
                // old month.
                val key = monthKey()
                val month = usageRepository.monthBytes(deviceId, key)
                if (month == null) {
                    emptyArray()
                } else {
                    arrayOf<Pair<String, Any>>(
                        "monthBytes" to month,
                        "monthKey" to key,
                        // How many days of this month the phone actually has rows for. A
                        // month is a sum over the rows that exist, and without this the
                        // parent read a short month as a complete one.
                        // Skipped rather than published as 0 when the count failed: 0 beside
                        // a real monthBytes made every quota card blank the month.
                        "monthDays" to usageRepository.daysCoveredOrThrow(deviceId, key),
                    )
                }
            }.getOrDefault(emptyArray()),
            // Consent, not the live tunnel: a phone with nothing to block is healthy
            // with no VPN running, and must not read as a missing permission.
            "vpnConsent" to (runCatching { VpnService.prepare(context) }.getOrNull() == null),
            "notificationsGranted" to
                androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled(),
        )
        val token = runCatching {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token.await()
        }.getOrNull()
        if (!token.isNullOrBlank()) updates["fcmToken"] = token
        if (status != null) {
            updates["monitoringActive"] = status.monitoringActive
            updates["vpnActive"] = status.vpnActive
            updates["usageAccessGranted"] = status.usageAccessGranted
        }

        val document = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
        document.update(updates).await()

        // On its own: rules published before this field refuse it, and that must not take
        // the rest of the status down with it.
        runCatching {
            val home = com.tarek.tekanet.service.vpn.HomeNetwork.wanted(context)
            val state = when {
                !isOnWifi() -> "off"
                home.isBlank() -> ""
                else -> when (com.tarek.tekanet.service.vpn.HomeNetwork.status(context, home)) {
                    com.tarek.tekanet.service.vpn.HomeNetwork.Status.HOME -> "home"
                    com.tarek.tekanet.service.vpn.HomeNetwork.Status.OTHER -> "other"
                    else -> "unsure"
                }
            }
            document.update("netState", state).await()
        }

        // The server time this write carried, read straight back. It is the only server
        // time a child phone can see at all: without it the seed never happened on a child
        // device, so the day and month keys came from the phone's own clock and moving the
        // date forward emptied the month and lifted the quota. One extra document read per
        // sync, and only after a sync that already wrote.
        runCatching {
            document.get().await()
                .getTimestamp("lastSyncAt")
                ?.toDate()
                ?.time
                ?.let { com.tarek.tekanet.core.TrustedClock.observeServerTime(it) }
        }
    }

    /** A monitoring check finished: the parent can see the monitor is alive. */
    suspend fun markChecked() {
        if (!firebase.isConfigured) return
        val session = sessionRepository.current()
        val familyId = session.familyId ?: return
        val deviceId = session.deviceId
        if (deviceId.isBlank()) return
        runCatching {
            auth.ensureSignedIn()
            firebase.firestore()
                .collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES).document(deviceId)
                .update("lastCheckAt", FieldValue.serverTimestamp())
                .await()
        }
    }

}
