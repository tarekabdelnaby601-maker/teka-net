package com.tarek.tekanet.sync

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SyncManager
import com.tarek.tekanet.service.MonitoringService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * The 15-minute sync. One write per day per device, so a whole day of background syncs
 * is a rounding error against the free Firestore tier.
 */
class UsageSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerEntryPoint {
        fun syncManager(): SyncManager
        fun preferences(): AppPreferences
        fun sessionRepository(): SessionRepository
        fun settingsRepository(): com.tarek.tekanet.data.repository.SettingsRepository
        fun alertRepository(): com.tarek.tekanet.data.repository.AlertRepository
    }

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(
            applicationContext,
            WorkerEntryPoint::class.java,
        )
        return runCatching {
            if (runCatching { entry.preferences().marker(MARKER_FAMILY_LOST) }.getOrNull() == "1") {
                val lost = entry.sessionRepository().current()
                val back = entry.settingsRepository()
                    .serverAnswers(lost.familyId.orEmpty(), lost.deviceId)
                if (!back) return@runCatching Result.success()
                entry.preferences().setMarker(MARKER_FAMILY_LOST, "0")
            }
            // A failed upload must not skip the enforcement check below.
            runCatching { entry.syncManager().syncNow() }
            // The parent's phone measures itself and stops there: starting the monitoring
            // service on it would put a tunnel and a cut on the controller.
            // No session means this phone has not been paired yet: nothing to sync and
            // nothing to keep alive, so the work ends quietly. Reading it with !! threw
            // inside the runCatching below, idle came back false, and the worker restarted
            // the monitoring service every fifteen minutes on an unpaired phone.
            val session = runCatching { entry.sessionRepository().current() }.getOrNull()
                ?: return@runCatching Result.success()
            // isReallyChild, not isChild: with the child preview on, a parent's own phone
            // passed this guard, started the monitoring service and read counters every
            // quarter of an hour for a role it does not have.
            if (!entry.sessionRepository().isReallyChild()) return@runCatching Result.success()
            if (!session.isChild) return@runCatching Result.success()
            // startForegroundService, not startService: from a background context the
            // plain call throws on Android 8+ whenever the service is not already alive,
            // and swallowing that made every check silently do nothing.
            val check = Intent(applicationContext, MonitoringService::class.java)
                .setAction(MonitoringService.ACTION_CHECK)
            // Nothing to enforce and monitoring off: the day is synced above and the
            // service is not started, so the monitoring notice does not flash every
            // fifteen minutes. The work stays enqueued, which is what brings the phone
            // back when the parent switches monitoring on again.
            val idle = runCatching {
                // The live document, not the cache. The cache is written only by the
                // service's own listener and by the parent's screens, so with monitoring
                // switched off and the service stopped nothing refreshed it: the worker
                // read the document from before the switch, stayed idle for ever, and the
                // child enforced and reported nothing until someone opened the app.
                val live = runCatching {
                    entry.settingsRepository().read(session.familyId.orEmpty(), session.deviceId)
                }.getOrNull()
                val cached = live ?: entry.settingsRepository().cached(session.deviceId)
                // The same predicate the service uses to stop itself, so the two can never
                // disagree about whether anything is still enforced.
                !com.tarek.tekanet.service.Enforcement.isAnythingEnforced(
                    cached,
                    runCatching { entry.preferences().childBlockedApps() }.getOrDefault(emptySet()),
                    runCatching { entry.preferences().perAppBlockedApps() }.getOrDefault(emptySet()),
                )
            }.getOrDefault(false)
            if (idle) return@runCatching Result.success()
            // No allowlist gate, and no claim that this worker is a recovery path on its
            // own: on Android 12+ a background worker may not start a foreground service
            // unless the phone has exempted the app from battery optimisation, which the
            // child's permissions screen asks for. The attempt is made anyway, because a
            // phone that did grant it recovers here, and the platform's own refusal is
            // reported below rather than swallowed.
            val outcome = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    applicationContext.startForegroundService(check)
                } else {
                    applicationContext.startService(check)
                }
            }
            if (outcome.isFailure) {
                // A real refusal (ForegroundServiceStartNotAllowedException on 12+, or a
                // restricted background start) is reported once a day, with the one thing
                // that fixes it. The marker that used to be written here was read by
                // nothing, so the phone looked fine on the parent's dashboard while nothing
                // was enforced.
                runCatching {
                    val today = com.tarek.tekanet.core.TrustedClock.dayKey()
                    val marker = "checkStartFailedAlerted:$today"
                    if (entry.preferences().marker(marker) != "1") {
                        // Reported first, claimed only when the write landed: a claim taken
                        // before a report that then failed burned the one alert the day had,
                        // and the parent never heard it.
                        val sent = runCatching {
                            entry.alertRepository().report(
                                // Safe calls: the early return above does not narrow this
                                // nullable local, so a bare session.familyId does not compile.
                                session?.familyId.orEmpty(),
                                session?.deviceId.orEmpty(),
                                session?.deviceLabel.orEmpty(),
                                com.tarek.tekanet.data.model.AlertKind.MONITORING_REFUSED,
                                // The sentence the dashboard shows ends with the fix, so the
                                // detail names what the platform refused.
                                "background",
                            )
                        }
                        if (sent.isSuccess) entry.preferences().setMarker(marker, "1")
                    }
                }
                return@runCatching Result.success()
            }
            // A timestamp the dashboard can show, so "monitoring stopped" is visible
            // instead of inferred.
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        const val MARKER_FAMILY_LOST = "familyLost"
    }
}
