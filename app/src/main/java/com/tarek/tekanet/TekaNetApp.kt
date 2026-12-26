package com.tarek.tekanet

import android.app.Application
import android.content.Context
import com.tarek.tekanet.core.AppLocale
import com.tarek.tekanet.data.repository.DeviceSync
import com.tarek.tekanet.data.repository.ParentAlertNotifier
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.notifications.Notifications
import com.tarek.tekanet.service.MonitoringScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class TekaNetApp : Application() {

    @Inject lateinit var deviceSync: DeviceSync
    @Inject lateinit var notifications: Notifications
    @Inject lateinit var sessionRepository: SessionRepository
    @Inject lateinit var scheduler: MonitoringScheduler
    @Inject lateinit var alertNotifier: ParentAlertNotifier

    /** The live run's restore, which used to wait for someone to open the check screen. */
    @Inject lateinit var liveRunner: com.tarek.tekanet.ui.selfcheck.LiveRunRunner

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Parent phone, app open: announce new device alerts as they arrive. The worker does
     * the same job when the app is closed, and both share one persisted marker.
     */
    private suspend fun watchAlerts(familyId: String) {
        alertNotifier.alertFlow(familyId).collect { alerts ->
            alertNotifier.notifyUnseen(familyId, alerts)
        }
    }

    /**
     * The process itself is Arabic, not only the screen.
     *
     * Notices, the widget and every string built from the application context used the
     * phone's locale, so a phone set to English produced an English plural in an Arabic
     * notice and Arabic-Indic digits in the shade while the app showed Latin ones.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
        // A crash copies its own cause to the clipboard: the owner has no debugger, only paste.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val version = packageManager.getPackageInfo(packageName, 0).versionName
                val report = "Teka net $version, Android ${android.os.Build.VERSION.SDK_INT}\n" +
                    android.util.Log.getStackTraceString(error).take(6000)
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("crash", report))
            }
            previous?.uncaughtException(thread, error)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Before any service, worker or screen in this process: the trusted clock has to
        // know the newest server time this phone has seen, or the first keys of the run
        // come from the phone's own clock.
        com.tarek.tekanet.core.TrustedClock.install(this)
        // The day and month names, from strings.xml, before any screen builds a date label.
        com.tarek.tekanet.domain.DateNames.install(this)
        notifications.ensureChannels()
        scope.launch {
            // Before anything reads or writes a setting: a live run killed mid-way left
            // monitoring off, sync off, a real app blocked and a 1 MB cap behind, and the
            // restore waited for someone to open the check screen again.
            runCatching { liveRunner.restoreIfPending() }
            // Refresh this phone's document, then make sure a child phone is being
            // monitored. Both are idempotent; failures never block the UI.
            runCatching { deviceSync.syncNow() }
            val session = runCatching { sessionRepository.current() }.getOrNull()
            runCatching {
                // The child's service is started by the boot receiver and by the child home
                // when it opens; starting it here too ran onStartCommand twice per boot.
                if (session?.isParent == true) scheduler.startForParent()
            }
            if (session?.isParent == true) {
                val familyId = session.familyId
                if (!familyId.isNullOrBlank()) {
                    runCatching { watchAlerts(familyId) }
                }
            }
        }
    }
}
