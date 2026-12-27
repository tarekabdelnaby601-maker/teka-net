package com.tarek.tekanet

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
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

    /** A publish picker is open: the lock waits, and comes back the moment the app does. */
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

        com.tarek.tekanet.ui.theme.ThemeChoice.load(this)

        setContent {
            TekaNetTheme(
                darkTheme = com.tarek.tekanet.ui.theme.ThemeChoice.dark
                    ?: androidx.compose.foundation.isSystemInDarkTheme(),
            ) {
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
                                    androidx.compose.material3.Text(
                                        androidx.compose.ui.res.stringResource(R.string.email_link_ok),
                                    )
                                }
                            },
                            title = {
                                androidx.compose.material3.Text(
                                    androidx.compose.ui.res.stringResource(
                                        if (outcome.ok) R.string.email_link_title_ok
                                        else R.string.email_link_title_failed,
                                    ),
                                )
                            },
                            text = {
                                androidx.compose.material3.Text(
                                    outcome.text(androidx.compose.ui.platform.LocalContext.current),
                                )
                            },
                        )
                    }
                    val appUnlocked by appLockState.unlocked.collectAsState()
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        // Followed, never cleared: an update must not open a lock the parent
                        // set, and a password switched on while this composition is alive
                        // has to close the app at once. Read once, the gate remembered "off"
                        // and left the app open to anyone until the next relaunch.
                        runCatching {
                            pinRepository.appLockEnabled.collect { on -> appLockOn = on }
                        }.onFailure {
                            appLockOn = runCatching { pinRepository.hasAppLock() }.getOrDefault(false)
                        }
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
                    // No code, no lock: the switch in settings decides, and with it off the
                    // dashboard has to open like any other screen.
                    // One source, read here and followed by the gate and the graph. A code
                    // set in settings mid-session has to start locking, and one cleared
                    // there has to stop, so this is re-read on every return.
                    val codeSet by unlockState.hasCode.collectAsState()
                    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                        // The read is a suspend call, and this effect is not a coroutine
                        // scope. A cancelled scope leaves the answer unknown, which counts
                        // as "a code is set": the lock screen opens by itself when there is
                        // none, so the worst case is a short flash, never an open dashboard.
                        lifecycleScope.launch {
                            runCatching { pinRepository.hasPin() }
                                .onSuccess { unlockState.setHasCode(it) }
                        }
                        onPauseOrDispose { }
                    }

                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        // Followed, not read once: a parent who creates the family and
                        // publishes in the same session had no card and no notification
                        // until the app was relaunched.
                        sessionRepository.session.collect { session ->
                            isParent = session.isParent
                            com.tarek.tekanet.ui.components.PreviewFlag.on =
                                !session.isParent && !sessionRepository.isReallyChild()
                            // The lock belongs to the main device only; a child that had it on loses it.
                            if (sessionRepository.isReallyChild()) {
                                com.tarek.tekanet.ui.lock.BiometricLock.setEnabled(this@MainActivity, false)
                            }
                            // No family is not "nothing changed": a phone that reset
                            // pairing kept the gate and could still be forced into the
                            // update screen over onboarding.
                            val family = session.familyId
                            if (family.isNullOrBlank()) updater.stop() else updater.start(family)
                        }
                    }

                    if (appLockOn == null) {
                        com.tarek.tekanet.ui.components.LoadingScreen()
                    } else {
                        // The graph stays composed under the app lock, and the lock is drawn
                        // over it. Replacing the graph with the lock tore down the screen
                        // waiting for a file picker or a permission dialog, and the result
                        // came back to nobody - which is why the lock used to be skipped
                        // while a picker was open, and then never came back at all.
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                            if (update.required && !isParent) {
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
                                // The pending route is handed to the graph, which applies it
                                // only after the gate resolves. Pushing it here put the report
                                // on top of the lock screen for a locked parent phone.
                                AppNavHost(
                                    parentUnlocked = parentUnlocked,
                                    // Unknown counts as set: locking a phone whose code
                                    // could not be read is the safe half of the doubt.
                                    codeSet = codeSet != false,
                                    // The lock follows the role, not a list of routes: a
                                    // screen added later on the parent's side was unlocked
                                    // until someone remembered to list it (the self test was).
                                    parentSession = isParent,
                                    pendingRoute = pendingRoute.value,
                                    onRouteConsumed = { pendingRoute.value = null },
                                )
                            }
                            if (appLockOn == true && !appUnlocked) {
                                // Nothing behind this can be seen, tapped or read off the
                                // recents thumbnail: the overlay covers the screen and takes
                                // the taps, while the graph underneath stays alive.
                                androidx.compose.foundation.layout.Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background)
                                        .pointerInput(Unit) { detectTapGestures { } },
                                ) {
                                    com.tarek.tekanet.ui.lock.AppLockScreen()
                                }
                            }
                            val bio = com.tarek.tekanet.ui.lock.BiometricLock
                            if (!bio.passed && bio.enabled(this@MainActivity)) {
                                com.tarek.tekanet.ui.lock.BiometricGate()
                            }
                        }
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
        // A picker that is open keeps the graph: locking would pop the screen that is
        // waiting for the picked file, and the file would come back to nobody. It must not
        // keep the app unlocked: returning here skipped the lock AND the app-lock clear, so
        // leaving the app with the picker or a permission dialog open left it open to
        // whoever picked the phone up.
        // The publish picker is the one thing that holds the lock off: locking pops the
        // graph, and the screen holding the picker's launcher goes with it, so the picked
        // file came back to nobody. Every other pause locks.
        // Synchronous, and from the answer already read: no coroutine that onDestroy can
        // cancel, and no second read racing the first. Locking a phone with no code costs
        // nothing - the gate skips the lock screen when none is set.
        // Read from the one source, synchronously, and never from a local copy that could be
        // a resume behind: unknown (null) counts as set, because locking a phone with no code
        // costs nothing - the gate skips the lock screen when none is set.
        if (!pickerHold.open && unlockState.hasCode.value != false) runCatching { unlockState.lock() }
        // The app's own password lock closes on every pause, picker or not. It was only ever
        // cleared by the mail, so a phone left in the recents list stayed open to anyone who
        // picked it up.
        lifecycleScope.launch {
            runCatching {
                if (pinRepository.hasAppLock()) appLockState.clear()
            }
        }
    }

    /**
     * Coming back with the hold set locks now.
     *
     * The hold used to be cleared here and nothing else: the code was skipped for the
     * picker and never asked for again until the process died.
     */
    override fun onStart() {
        super.onStart()
        com.tarek.tekanet.ui.lock.BiometricLock.onReturn()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) com.tarek.tekanet.ui.lock.BiometricLock.onLeave()
    }

    override fun onResume() {
        super.onResume()
        if (pickerHold.open) {
            pickerHold.clear()
            runCatching { unlockState.lock() }
        }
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
