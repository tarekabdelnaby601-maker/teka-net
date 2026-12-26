package com.tarek.tekanet.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.sync.UsageSyncWorker
import com.tarek.tekanet.sync.ParentAlertWorker
import com.tarek.tekanet.sync.WeeklyReportWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the monitoring service and the 15-minute sync alive on a child phone.
 *
 * Both are idempotent: calling this on every launch, after boot, or after an update just
 * re-asserts the same state.
 */
@Singleton
class MonitoringScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionRepository: SessionRepository,
    private val vpnController: com.tarek.tekanet.service.vpn.VpnController,
    private val settingsRepository: com.tarek.tekanet.data.repository.SettingsRepository,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
) {

    suspend fun startForChild() {
        val session = sessionRepository.current()
        // The preview is not the role: a parent phone showing the child side has no tunnel
        // and no child document, and starting the service there was a notice over nothing.
        if (!sessionRepository.isReallyChild()) {
            MonitoringService.stop(context)
            return
        }
        // Monitoring off and nothing enforced is not a service to start: it showed the
        // permanent notice and stopped itself a moment later, every time this phone's home
        // screen opened. An unreadable settings document keeps the old behaviour.
        val settings = runCatching { settingsRepository.cached(session.deviceId) }.getOrNull()
        if (settings != null) {
            val child = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
            val limits = runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet())
            if (!Enforcement.isAnythingEnforced(settings, child, limits)) {
                MonitoringService.stop(context)
                enqueuePeriodicSync()
                return
            }
        }
        MonitoringService.start(context)
        enqueuePeriodicSync()
    }

    /** Parent phone: the weekly report lands by itself, once a week. */
    suspend fun startForParent() {
        val session = sessionRepository.current()
        if (!session.isParent) return
        // The parent's own phone is measured like the others, so the family's consumption
        // is real. It only collects and reports: no monitoring service, so no tunnel, no
        // cut and no block can ever run on the controller.
        enqueuePeriodicSync()
        // The first run is not seven days after installation: a family that installed the
        // app on a Tuesday waited until the next Tuesday, and the "weekly" report arrived
        // on a weekday morning with nothing to do with the week it described.
        val firstRunMinutes = minutesUntilFridayEvening()
        val request = PeriodicWorkRequestBuilder<WeeklyReportWorker>(7, TimeUnit.DAYS)
            .setInitialDelay(firstRunMinutes, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WEEKLY_REPORT,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        // Alerts when the app is closed: the platform floor is 15 minutes, which keeps
        // an alert at most a quarter of an hour late without a foreground service.
        val alerts = PeriodicWorkRequestBuilder<ParentAlertWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PARENT_ALERTS,
                ExistingPeriodicWorkPolicy.UPDATE,
                alerts,
            )
        }
    }

    suspend fun stop() {
        // The tunnel is part of monitoring: a phone that is no longer monitored must not
        // keep a tunnel with a block set nothing can change any more.
        runCatching { vpnController.stop() }
        MonitoringService.stop(context)
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_SYNC)
        }
    }

    private fun enqueuePeriodicSync() {
        val request = PeriodicWorkRequestBuilder<UsageSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_SYNC,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }

    companion object {
        const val PERIODIC_SYNC = "tekanet-usage-sync"
        const val WEEKLY_REPORT = "tekanet-weekly-report"
        const val PARENT_ALERTS = "tekanet-parent-alerts"
    }

    /** Minutes from now to the next Friday at 20:00 local, at least an hour away. */
    private fun minutesUntilFridayEvening(): Long {
        val now = java.time.Instant.ofEpochMilli(com.tarek.tekanet.core.TrustedClock.now())
            .atZone(java.time.ZoneId.systemDefault())
        var target = now.with(java.time.DayOfWeek.FRIDAY).withHour(20).withMinute(0)
        if (!target.isAfter(now)) target = target.plusWeeks(1)
        return java.time.Duration.between(now, target).toMinutes().coerceAtLeast(60L)
    }
}
