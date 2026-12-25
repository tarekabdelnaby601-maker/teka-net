package com.tarek.tekanet

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.tarek.tekanet.core.DeepLinkRelay
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.domain.AppUpdater
import com.tarek.tekanet.ui.navigation.AppNavHost
import com.tarek.tekanet.ui.theme.TekaNetTheme
import com.tarek.tekanet.ui.update.ForcedUpdateScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var deepLinkRelay: DeepLinkRelay

    @Inject
    lateinit var updater: AppUpdater

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var unlockState: com.tarek.tekanet.data.repository.ParentUnlockState

    @Inject
    lateinit var pickerHold: com.tarek.tekanet.data.repository.PickerHold

    @Inject
    lateinit var appLockState: com.tarek.tekanet.data.repository.AppLockState

    @Inject
    lateinit var pinRepository: com.tarek.tekanet.data.repository.PinRepository

    @Inject
    lateinit var emailLinks: com.tarek.tekanet.data.repository.EmailLinkReceiver

    /**
     * The screen a notification asked for, as state.
     *
     * Read straight from the intent in the composition, a route that arrived while the app
     * was open never showed: onNewIntent replaced the intent, but nothing recomposed, so a
     * parent tapping the weekly-report notification with the app in the background landed
     * on whatever was on screen.
     */
    private val pendingRoute = androidx.compose.runtime.mutableStateOf<String?>(null)

    /**
     * The UI is Arabic whatever the phone's language is. Forcing the locale here also
     * makes Android pick Arabic plural rules (dual, few, many) for our resources.
     */
    override fun attachBaseContext(newBase: Context) {
        // The Application applies the same configuration to the process; kept here too so
        // the screen is right whatever context an activity is built from.
        super.attachBaseContext(com.tarek.tekanet.core.AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkRelay.consume(intent)
        pendingRoute.value = routeFrom(intent)
        lifecycleScope.launch { emailLinks.handle(intent) }

        setContent {
            TekaNetTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    // The app's own lock, decided before anything else is drawn. Null
                    // while the stored answer is still being read, so the first frame is
                    // neither the app nor a password prompt it may not need.
                    var appLockOn by remember { mutableStateOf<Boolean?>(null) }
                    // A link mail that came back while the app was open says so here, over
                    // whatever is on screen: the mail is opened from a mail app, so this
                    // is the only place he would see whether it worked.
                    val linkOutcome by emailLinks.outcome.collectAsState()
                    linkOutcome?.let { outcome ->
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = emailLinks::dismiss,
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = emailLinks::dismiss) {
                                    androidx.compose.material3.Text("تمام")
                                }
                            },
                            title = {
                                androidx.compose.material3.Text(
                                    if (outcome.ok) "الإيميل" else "الرابط",
                                )
                            },
                            text = { androidx.compose.material3.Text(outcome.message) },
                        )
                    }
                    val appUnlocked by appLockState.unlocked.collectAsState()
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        // The password lock is off from this build: one stored password used
                        // to put a prompt in front of the whole app, and it is cleared here
                        // once so nobody is asked for a password they set months ago. The
                        // switch in the settings still sets a new one, and that one works.
                        val migration = getSharedPreferences("lock-migration", MODE_PRIVATE)
                        if (!migration.getBoolean("app-lock-cleared", false)) {
                            runCatching { pinRepository.clearAppLock() }
                            migration.edit().putBoolean("app-lock-cleared", true).apply()
                        }
                        appLockOn = runCatching { pinRepository.hasAppLock() }.getOrDefault(false)
                    }
                    // A link mail that cleared the lock has to take effect on this screen
                    // too: the read above happens once, so a lock cleared while the
                    // password prompt is up would have kept the prompt.
                    androidx.compose.runtime.LaunchedEffect(linkOutcome) {
                        if (linkOutcome?.ok == true) {
                            appLockOn = runCatching { pinRepository.hasAppLock() }.getOrDefault(false)
                        }
                    }
                    val update by updater.state.collectAsStateWithLifecycle()
                    // Collected for the whole life of the composition, not only while the
                    // activity is started: the flag has to reach the graph the moment the
                    // phone leaves the app, so the lock is already up when it comes back.
                    val parentUnlocked by unlockState.unlocked.collectAsState()
                    // The parent's own phone is never gated: it is the only phone that can
                    // publish a fix, so locking it out would leave the family stuck.
                    var isParent by remember { mutableStateOf(false) }

                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        // Followed, not read once: a parent who creates the family and
                        // publishes in the same session had no card and no notification
                        // until the app was relaunched.
                        sessionRepository.session.collect { session ->
                            isParent = session.isParent
                            // No family is not "nothing changed": a phone that reset
                            // pairing kept the gate and could still be forced into the
                            // update screen over onboarding.
                            val family = session.familyId
                            if (family.isNullOrBlank()) updater.stop() else updater.start(family)
                        }
                    }

                    if (appLockOn == null) {
                        com.tarek.tekanet.ui.components.LoadingScreen()
                    } else if (appLockOn == true && !appUnlocked) {
                        // Before the update gate and before the graph: nothing behind this
                        // can be seen, tapped or read off the recents thumbnail.
                        com.tarek.tekanet.ui.lock.AppLockScreen(onUnlocked = {})
                    } else if (update.required && !isParent) {
                        // Coming back from the installer has to re-read the installed
                        // version, or a download that succeeded and an install that did
                        // nothing left the phone on this screen with a dead button.
                        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                            updater.refreshPermission()
                            onPauseOrDispose { }
                        }
                        ForcedUpdateScreen(
                            state = update,
                            onDownload = updater::download,
                            onInstall = { updater.install() },
                            onOpenSettings = updater::openInstallSettings,
                            onEscape = updater::bypassGate,
                        )
                    } else {
                        // The pending route is handed to the graph, which applies it only
                        // after the gate resolves. Pushing it here put the report on top of
                        // the lock screen for a locked parent phone.
                        AppNavHost(
                            parentUnlocked = parentUnlocked,
                            pendingRoute = pendingRoute.value,
                            onRouteConsumed = { pendingRoute.value = null },
                        )
                    }
                }
            }
        }
    }

    /**
     * Leaving the app re-locks the parent side.
     *
     * onPause, not onStop: a permission dialog, the file picker or the VPN settings screen
     * pauses the activity, and the parent asked for the code to be asked again after any
     * of them rather than for the dashboard to stay open behind them.
     *
     * The flag alone was not enough. The gate is popped when the parent is first let in,
     * so nothing was observing it afterwards and the dashboard stayed open with
     * remove-device and publish-APK one tap away. AppNavHost watches the same flag now and
     * takes the graph back to the lock.
     */
    override fun onPause() {
        super.onPause()
        // Not while a picker is open: locking would pop the graph and destroy the screen
        // that is waiting for the picked file, and the file would come back to nobody.
        if (pickerHold.open) return
        runCatching { unlockState.lock() }
    }

    companion object {
        const val EXTRA_OPEN_REPORT = "openReport"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkRelay.consume(intent)
        pendingRoute.value = routeFrom(intent)
        lifecycleScope.launch { emailLinks.handle(intent) }
    }

    /** The screen this intent asked for, or null. */
    private fun routeFrom(intent: Intent?): String? =
        if (intent?.getBooleanExtra(EXTRA_OPEN_REPORT, false) == true) {
            com.tarek.tekanet.ui.navigation.Routes.REPORT
        } else {
            null
        }
}
