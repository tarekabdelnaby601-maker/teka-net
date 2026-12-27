package com.tarek.tekanet.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tarek.tekanet.R
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.ParentAlertNotifier
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.LimitMonitor
import com.tarek.tekanet.notifications.Notifications
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * Parent phone, every 15 minutes: the few things that cannot wait.
 *
 * A periodic worker, not a foreground service, so there is no permanent notification and
 * no wake lock. Worst case an alert is about 15 minutes late.
 */
class ParentAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerEntryPoint {
        fun sessionRepository(): SessionRepository
        fun alertNotifier(): ParentAlertNotifier
        fun familyRepository(): FamilyRepository
        fun usageRepository(): UsageRepository
        fun settingsRepository(): SettingsRepository
        fun preferences(): AppPreferences
        fun notifications(): Notifications
    }

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(applicationContext, WorkerEntryPoint::class.java)
        val session = runCatching { entry.sessionRepository().current() }.getOrNull()
            ?: return Result.success()
        if (!session.isParent) return Result.success()
        val familyId = session.familyId ?: return Result.success()

        return runCatching {
            // Immediate: the top quota stage and a request waiting on him.
            entry.alertNotifier().notifyUnseen(familyId)
            checkStaleSync(entry, familyId)
            Result.success()
        }.getOrElse { Result.retry() }
    }

    /**
     * A device that has not been seen for more than a day is the one silence worth
     * breaking: it cannot report anything for itself, so nobody else would notice.
     */
    private suspend fun checkStaleSync(entry: WorkerEntryPoint, familyId: String) {
        // A server read, not the first emission of a listener: that is the local cache, so
        // a phone not opened for a day alerted on healthy children and a silent phone that
        // was not in the cache was missed.
        val devices = runCatching { entry.familyRepository().fetchDevicesOnce(familyId) }
            .getOrDefault(emptyList())
        val today = com.tarek.tekanet.core.TrustedClock.dayKey()
        val now = com.tarek.tekanet.core.TrustedClock.now()

        devices.filter { it.role == DeviceRole.CHILD }.forEach { device ->
            val lastSeen = device.lastSeenAt
            if (lastSeen <= 0L || now - lastSeen <= DAY_MILLIS) return@forEach
            // Monitoring switched off is a phone that is quiet because the parent said so:
            // alerting on it told the parent their own choice was a fault.
            if (!device.settings.monitoringEnabled) return@forEach

            val marker = "syncStale:${device.deviceId}:$today"
            if (entry.preferences().marker(marker) == "1") return@forEach

            // Only when notifications can be shown: set first, the notice was consumed
            // with notifications off and never appeared afterwards.
            if (!androidx.core.app.NotificationManagerCompat.from(applicationContext)
                    .areNotificationsEnabled()
            ) {
                return@forEach
            }
            entry.preferences().setMarker(marker, "1")
            entry.notifications().showAlert(
                title = applicationContext.getString(R.string.stale_device_title),
                text = applicationContext.getString(
                    R.string.stale_device_text,
                    com.tarek.tekanet.core.Bidi.isolate(
                        device.displayName.ifBlank {
                            applicationContext.getString(R.string.device_unnamed)
                        },
                    ),
                ),
                // Per device: one shared id meant the second stale phone replaced the
                // first in the shade, and the parent saw only one of them.
                id = NOTIFICATION_STALE_SYNC + device.deviceId.hashCode().and(0xFFFF),
            )
        }
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        const val NOTIFICATION_STALE_SYNC = 4001
    }
}
