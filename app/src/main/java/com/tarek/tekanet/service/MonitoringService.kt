package com.tarek.tekanet.service

import com.tarek.tekanet.domain.watchesBackground
import com.tarek.tekanet.core.resolve
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.tarek.tekanet.R
import com.tarek.tekanet.data.model.CommandType
import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.DeviceCommand
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.data.repository.CommandRepository
import com.tarek.tekanet.data.repository.DeviceStatus
import com.tarek.tekanet.data.repository.DeviceSync
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.SyncManager
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.data.repository.VpnState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.tarek.tekanet.data.usage.AppCatalog
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.data.model.AlertKind
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.repository.AlertRepository
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.data.usage.WifiTimeTracker
import com.tarek.tekanet.domain.AppLimits
import com.tarek.tekanet.domain.LimitMonitor
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.notifications.Notifications
import com.tarek.tekanet.service.vpn.VpnController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The monitoring foreground service on a child phone.
 *
 * Keeps saving mode in step with the parent's settings and reacts to commands. The
 * counters are read when a check runs, on the 15-minute worker the system batches for us,
 * and the same check pushes; nothing here reads usage on a timer of its own.
 */
@AndroidEntryPoint
class MonitoringService : Service() {

    @Inject lateinit var sessionRepository: SessionRepository
    @Inject lateinit var syncManager: SyncManager
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var commandRepository: CommandRepository
    @Inject lateinit var deviceSync: DeviceSync
    @Inject lateinit var vpnController: VpnController
    @Inject lateinit var vpnState: VpnState
    @Inject lateinit var notifications: Notifications
    @Inject lateinit var usageCollector: UsageCollector
    @Inject lateinit var usageRepository: UsageRepository
    @Inject lateinit var permissions: DevicePermissions
    @Inject lateinit var alertRepository: AlertRepository
    @Inject lateinit var preferences: AppPreferences
    @Inject lateinit var catalog: AppCatalog
    @Inject lateinit var wifiTracker: WifiTimeTracker

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null

    /** How many times an incomplete session may be retried before the service gives up. */
    private var loopRetries = 0

    /** Swallows a failure inside a check so one bad read cannot kill the service. */
    private val swallowFailure = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private var settingsJob: Job? = null
    private var commandsJob: Job? = null
    private var foregroundJob: Job? = null
    private var checkLoopJob: Job? = null
    private var checkLoopMillis: Long? = null

    /**
     * The one collector that keeps the permanent notice in step with the tunnel.
     *
     * Started once per process: it used to be launched before the session was checked, so
     * every retry from startLoop added another collector to the same StateFlow.
     */
    private var tunnelCollector: Job? = null

    /** The last app seen in front, so the five-second tick can skip an unchanged answer. */
    private var lastForegroundSeen: String? = null

    /** The last settings document received, so a one-second loop never touches disk. */
    @Volatile
    private var currentSettings: DeviceSettings = DeviceSettings()

    @Volatile
    private var runningDeviceId: String = ""

    /** The system's own network callback: the only thing that wakes this service. */
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    /**
     * One check at a time.
     *
     * Two checks used to run at once (a command and a worker), each reading the markers it
     * was about to write, so both could alert and both could notify.
     */
    private val checkMutex = Mutex()

    /** Command ids being handled, so a re-attached listener cannot replay them. */
    private val inFlightCommands = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Install and replace broadcasts reach only receivers registered at run time.
     *
     * Built here, not as a `PackageChangeReceiver()`: that class is a Hilt entry point, and
     * a hand-built instance has neither of its injected fields - every access threw, every
     * throw was swallowed by the runCatching around it, and the receiver did nothing. This
     * one uses the service's own dependencies, which are injected for real.
     */
    private val packageReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_REPLACED,
                Intent.ACTION_PACKAGE_FULLY_REMOVED,
                -> Unit
                else -> return
            }
            // Our own replacement is not a change the parent's list cares about.
            if (intent.data?.schemeSpecificPart == packageName) return
            // The service is alive and owns the scope: no goAsync is needed, and the work
            // must not outlive it.
            scope.launch {
                runCatching {
                    preferences.setMarker(
                        com.tarek.tekanet.sync.PackageChangeReceiver.MARKER_INVENTORY_DIRTY,
                        "1",
                    )
                }
                // The tunnel was built from the old installed set: drop what the controller
                // believes is applied and derive again, or a newly installed blocked app is
                // never captured until something else changes.
                runCatching { vpnController.invalidateApplied() }
                runCatching { vpnController.rederive(VpnController.Reason.CHILD_BLOCKS) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifications.ensureChannels()
        running = true
        val packageFilter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            packageReceiver,
            packageFilter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** The newest start id, so a stop only cancels work that nothing newer replaced. */
    @Volatile
    private var lastStartId = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        // The same guard the VPN service has: a start from the background on Android 12+ can
        // throw. Uncaught, the process died and START_STICKY brought it back to throw again,
        // which is a crash loop on the child's phone.
        if (!runCatching { startAsForeground() }.isSuccess) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        startLoop()
        // The child lifted or set one of his own blocks: the ongoing notice names what this
        // phone is holding, and it used to keep the old wording until the next check - up
        // to a quarter of an hour of a notice saying الحجب شغال over an empty list.
        if (intent?.action == ACTION_REFRESH_NOTICE) {
            scope.launch {
                val holding = runCatching { preferences.childBlockedApps() }
                    .getOrDefault(emptySet())
                    .isNotEmpty()
                if (holding != holdingChildBlocks) {
                    holdingChildBlocks = holding
                    runCatching { startAsForeground() }
                }
            }
        }
        // The 15-minute worker asks for a check by starting us with this action. No timer
        // of our own runs the accounting, and nothing here blocks the main thread while
        // the session is read.
        if (intent?.action == ACTION_CHECK) {
            scope.launch {
                val session = runCatching { sessionRepository.current() }.getOrNull()
                    ?: return@launch
                val deviceId = session.deviceId
                val familyId = session.familyId.orEmpty()
                if (deviceId.isBlank() || familyId.isBlank()) return@launch
                // The check used to run with runningDeviceId still blank on a cold start,
                // so it read DeviceSettings() - everything off - and rebuilt the tunnel
                // with nothing blocked. Every 15-minute wake dropped the cut for a while.
                currentSettings = runCatching { settingsRepository.cached(deviceId) }
                    .getOrNull() ?: currentSettings
                runChecks(familyId, deviceId)
            }
        }
        return START_STICKY
    }

    /** 2s, 4s, 8s ... up to a minute: a listener that keeps failing must not spin. */
    private fun backoffMillis(attempt: Long): Long {
        val step = 2_000L shl attempt.coerceAtMost(5L).toInt()
        return step.coerceAtMost(60_000L)
    }

    /**
     * Whether the last check found an app this phone blocks itself.
     *
     * A plain field, not a store read: this notice is posted inside the five-second rule,
     * and the store is suspend. A check runs straight after the service starts, so the
     * wording catches up on the first one.
     */
    @Volatile
    private var holdingChildBlocks: Boolean = false

    private fun startAsForeground() {
        // Not "monitoring is running" when the phone is up only to hold a cut: that is the
        // one line a child reads, and it was untrue.
        // Built from what the tunnel reports, not from the rule list: the list said
        // "blocking" over a filter that was down, which is the one line a child reads.
        val tunnelUp = vpnState.isActive.value
        val text = when {
            holdingChildBlocks && tunnelUp -> getString(R.string.monitoring_holding_cut)
            holdingChildBlocks -> getString(R.string.monitoring_protection_down)
            else -> getString(R.string.monitoring_running)
        }
        val notification = notifications.monitoringNotification(text)
        // specialUse on 14+: it is the type the system still lets a boot receiver start,
        // and this service has to be running at boot for a cut to come back with it.
        val type = when {
            Build.VERSION.SDK_INT >= 34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        ServiceCompat.startForeground(this, Notifications.MONITORING_NOTIFICATION_ID, notification, type)
    }

    private val loopStarted = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun startLoop() {
        // Claimed before anything is launched, atomically. onStartCommand runs on boot, on
        // every 15-minute check and on every settings change; two within milliseconds both
        // used to pass a plain boolean and leave two settings listeners, two command
        // listeners and two network callbacks, of which onDestroy unregistered one.
        if (!loopStarted.compareAndSet(false, true)) return
        // Reading the session is a DataStore read: off the main thread, like everything
        // else this service does. If it gives up (no session yet), the flag is released so
        // the retry below can try again.
        loopJob = scope.launch {
            val session = runCatching { sessionRepository.current() }.getOrNull()
            val familyId = session?.familyId
            val deviceId = session?.deviceId.orEmpty()
            if (session == null || familyId.isNullOrBlank() || deviceId.isBlank()) {
                loopStarted.set(false)
                return@launch
            }
            // Started only once the session is real, and only here: launched before that
            // check, every retry from startLoop added another collector to the same
            // StateFlow, and up to six ran on one flow.
            if (tunnelCollector == null) {
                // The notice follows the tunnel: a filter that died left the permanent line
                // saying the block was running until the block list itself changed.
                tunnelCollector = scope.launch {
                    vpnState.isActive.collect { runCatching { startAsForeground() } }
                }
            }

            // A snapshot listener closes on its first error and never reopens, so one
            // transient network blip used to kill settings and commands for the life of
            // the process. Both are retried with a backoff that tops out at a minute.
            settingsJob = launch {
                settingsRepository.observe(familyId, deviceId)
                    .retryWhen { cause, attempt ->
                        // A denial is not a blip: the rules stopped answering for this
                        // device, which means the family removed it. Retrying every minute
                        // for ever kept a stale rule set in force on a phone nobody owns.
                        // Retried a few times first: one refusal must not drop protection.
                        if (isRemoval(cause) && attempt >= DENIALS_BEFORE_REMOVAL) {
                            onFamilyLost()
                            false
                        } else {
                            delay(backoffMillis(attempt))
                            true
                        }
                    }
                    .catch { }
                    .collect { settings -> onSettings(settings) }
            }

            commandsJob = launch {
                commandRepository.observePending(familyId, deviceId)
                    // A denial is removal, not a blip: retrying it for ever kept a removed
                    // phone listening. The settings listener already reads it that way.
                    .retryWhen { cause, attempt ->
                        if (isRemoval(cause) && attempt >= DENIALS_BEFORE_REMOVAL) {
                            false
                        } else {
                            delay(backoffMillis(attempt))
                            true
                        }
                    }
                    .catch { }
                    .collect { commands -> commands.forEach { handleCommand(familyId, deviceId, it) } }
            }

            runningDeviceId = deviceId
            // Seed from the local cache before Firestore answers. Without this the first
            // apply after a reboot ran on a default document - everything off - and tore
            // the tunnel down until the listener caught up.
            currentSettings = runCatching { settingsRepository.cached(deviceId) }
                .getOrNull() ?: DeviceSettings()
            rederive()
            // The seed gets the stop decision too: without it an unmonitored child flashed
            // the foreground notice and stopped only when a snapshot arrived, never offline.
            stopIfNothingToDo(currentSettings)
            // The foreground watcher starts now, not on the first settings snapshot: a
            // phone that is offline never got one, so the mode did not follow app switches
            // at all until the network came back.
            syncForegroundLoop(currentSettings)
            syncCheckLoop(currentSettings)
            watchNetwork()
            // A family that had a bedtime or a daily limit lost it when those features
            // were removed. Said once per install, so nobody wonders why it stopped.
            scope.launch {
                runCatching {
                    if (preferences.claimMarker("upgradeTimeRules")) {
                        val legacy = settingsRepository.legacyTimeRuleKeys(familyId, deviceId)
                        if (legacy.isNotEmpty()) {
                            alertRepository.report(
                                familyId = familyId,
                                deviceId = deviceId,
                                deviceName = session.deviceLabel,
                                kind = AlertKind.TIME_RULES_REMOVED,
                                detail = legacy.joinToString(", "),
                            )
                        }
                    }
                }
            }
        }
        // If the body gave up (no session yet), let a later start try again.
        scope.launch {
            delay(LOOP_RETRY_MILLIS)
            // Bounded: a session that stays incomplete re-ran this every thirty seconds for
            // the life of the service. After a few tries there is nothing here to serve.
            if (!loopStarted.get()) {
                loopJob = null
                if (loopRetries++ < MAX_LOOP_RETRIES) startLoop() else stopSelf()
            }
        }
        // No accounting loop lives here. The service keeps the tunnel and listens for
        // settings and commands; the counters are read when a screen opens, and the
        // 15-minute WorkManager run (which the system batches for us) asks for a check.
    }

    /**
     * Follows the phone's connection, event by event.
     *
     * Wi-Fi only means the tunnel's life is tied to the Wi-Fi link: losing it takes the
     * tunnel down at once, and getting it back puts the same cut back without anyone
     * touching the phone. A callback, not a poll, so nothing here wakes up to ask.
     */
    private fun watchNetwork() {
        if (networkCallback != null) return
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = reapplyForNetwork()

            override fun onLost(network: Network) = reapplyForNetwork()

            // Not on every capability change: on flappy Wi-Fi that is several a minute, each
            // one queueing a full derive behind the controller's mutex. Available and lost
            // are the events that matter, and the connected-time accounting reads the
            // capabilities itself.
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = Unit
        }
        // Recorded only when the registration really happened: a failed register used to
        // leave the field set, watchNetwork then never retried, and Wi-Fi changes and
        // connected-time accounting were dead for the life of the service.
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        if (registered) networkCallback = callback
    }

    /**
     * The family stopped answering for this phone.
     *
     * That is removal, not a network problem: stop enforcing rules nobody can change any
     * more and let the child's screen show its own reset path.
     */
    private fun isRemoval(cause: Throwable): Boolean =
        (cause as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED

    private fun onFamilyLost() {
        scope.launch {
                runCatching { vpnController.stop() }
            // Without this the removed phone collected, wrote and restarted the service
            // every fifteen minutes until someone tapped reset.
            // The periodic worker stays: a refusal can be a passing mistake (rules published
            // wrong), and the worker is what brings protection back. The marker keeps it to
            // one server read per run while the refusal lasts.
            runCatching { preferences.setMarker(com.tarek.tekanet.sync.UsageSyncWorker.MARKER_FAMILY_LOST, "1") }
            stopSelf()
        }
    }

    private fun reapplyForNetwork() {
        scope.launch {
            // Read the counter at the change itself, so bytes fall on the right network.
            runCatching { com.tarek.tekanet.service.vpn.HomeNetwork.sample(applicationContext) }
            // Connected time, counted from the same callback that follows the link: the
            // average speed panel divides bytes by this, and nothing else measures it.
            runCatching { val atHome = onWifi() && com.tarek.tekanet.service.vpn.HomeNetwork.applies(
                applicationContext,
                currentSettings.homeSsid,
            )
            if (atHome) wifiTracker.onConnected() else wifiTracker.onDisconnected() }
            // The child's own blocks live in preferences, and a rejoin has to restore
            // them at once rather than at the next quarter-hour check.
            runCatching { refreshChildBlocks(currentSettings) }
            rederive()
        }
    }

    /**
     * The accounting work, run on demand rather than on a timer of our own.
     *
     * It is called from the 15-minute worker, which the system schedules and batches, and
     * never from a loop inside this service.
     */
    /** [local] is the service's own loop: it counts first and sends no heartbeat. */
    private fun runChecks(familyId: String, deviceId: String, local: Boolean = false) {
        // A plain SupervisorJob: an unguarded DataStore failure inside the check body - which
        // happens exactly when usage access is revoked - took the whole process down. The
        // handler keeps the service alive; the next check runs as usual.
        scope.launch(swallowFailure) {
            // One check at a time: a command and a worker used to overlap, read the same
            // markers and fire the same notification twice.
            checkMutex.withLock {
            // Off Wi-Fi this app has nothing to enforce and nothing to read: the counters
            // it cares about are the Wi-Fi ones, and the tunnel is down by rule. A check
            // that runs on mobile data costs battery for an answer nobody can act on.
            if (!runCatching { permissions.hasUsageAccess() }.getOrDefault(true)) {
                // The only alert for this used to live inside the per-app limit check,
                // which returns early when no limit is set: a revoked permission then
                // disabled the quota in silence.
                val date = usageCollector.todayKey()
                reportOnce("usageLost:$date") {
                    val session = sessionRepository.current()
                    // Bounded like every other network call in this check: a queued write
                    // that is never acked held the only check slot for the life of the
                    // process, and the notice still said المتابعة شغالة.
                    runCatching {
                        kotlinx.coroutines.withTimeout(CHECK_STEP_MILLIS) {
                            alertRepository.report(
                                familyId = familyId,
                                deviceId = deviceId,
                                deviceName = session.deviceLabel,
                                kind = AlertKind.USAGE_ACCESS_REVOKED,
                                detail = "",
                            )
                        }
                    }
                }
            }
            if (onWifi()) {
                // Move the running Wi-Fi stretch into today's counter, so the number the
                // panel divides by is never more than one check old.
                runCatching { wifiTracker.flush() }
                // Retried here, not only in the loop body: loopStarted lets that body run
                // once per service lifetime, so a registration that failed at start-up left
                // Wi-Fi changes and connected-time accounting dead for the life of the
                // service while the comment promised a retry.
                if (networkCallback == null) runCatching { watchNetwork() }
                // The worker syncs before it asks; the service's own loop has to count first.
                if (local) {
                    runCatching {
                        kotlinx.coroutines.withTimeout(CHECK_STEP_MILLIS) {
                            syncManager.collectToday(emptySet(), fill = false)
                        }
                    }
                }
                val settings = runCatching { settingsRepository.cached(deviceId) }.getOrNull()
                val facts = settings?.let { runCatching { readFacts(deviceId, it) }.getOrNull() }
                if (settings != null && facts != null) {
                    // Every network call in these is bounded: one Firestore call that never
                    // completed used to hold the only check slot, and the heartbeat stopped,
                    // so the parent's screen showed a live phone as dead.
                    suspend fun step(block: suspend () -> Unit) {
                        runCatching { kotlinx.coroutines.withTimeout(CHECK_STEP_MILLIS) { block() } }
                    }
                    val now = com.tarek.tekanet.core.TrustedClock.now()
                    val signature = com.tarek.tekanet.domain.CheckInterval.signature(settings, facts.today)
                    val due = local || com.tarek.tekanet.domain.CheckInterval.due(
                        settings,
                        runCatching { preferences.marker("lastEnforce") }.getOrNull(),
                        signature,
                        now,
                    )
                    if (due) {
                        runCatching { preferences.setMarker("lastEnforce", "$now|$signature") }
                        step { checkQuotaStages(familyId, deviceId, settings, facts) }
                        step { checkAppLimits(familyId, deviceId, settings, facts) }
                    }
                    step { refreshChildBlocks(settings) }
                    step { checkWhitelist(familyId, deviceId, settings, facts) }
                    if (due) step { checkQuotaCut(familyId, deviceId, settings, facts) }
                    step { ensureCutApplied(deviceId, settings) }
                    step { reportUnsureNetwork(familyId, deviceId, settings) }
                }
            }
            // The heartbeat is written here, after the work, and on a check that ran off
            // Wi-Fi too: a phone on mobile data all afternoon is not a dead monitor. The
            // parent's screen shows this moment next to whether the phone is on Wi-Fi.
            // The local marker now has a reader: the sync publishes monitoringActive from
            // it, so the parent's permissions page cannot say granted while nothing runs.
            runCatching {
                preferences.setMarker(
                    "lastCheckDone",
                    com.tarek.tekanet.core.TrustedClock.now().toString(),
                )
            }
            // Bounded too, and the local heartbeat above is written before it: the parent
            // needs the phone's own word that a check ran even when the server never acks.
            if (!local) {
                runCatching {
                    kotlinx.coroutines.withTimeout(CHECK_STEP_MILLIS) { deviceSync.markChecked() }
                }
            }
            }
        }
    }

    /**
     * The counters one run is allowed to read, read once.
     *
     * Only what a switched-on rule needs: a phone with no quota does no counter work at
     * all on a check. Every rule below decides from these same numbers,
     * so the tunnel can never act on a figure that differs from the notice about it.
     */
    private suspend fun readFacts(deviceId: String, settings: DeviceSettings): CheckFacts {
        // A revoked usage permission makes every counter read 0, which looks exactly like
        // a phone that used nothing: the quota then never fires and nothing says why.
        var known = runCatching { permissions.hasUsageAccess() }.getOrDefault(true)
        // The same sum the parent's package screen adds up: this phone's stored days for
        // this month. A second, month-long query is how the quota and the screen ended up
        // disagreeing about what was left.
        val monthRead = if (known && settings.wifiQuotaEnabled && (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0)) {
            usageRepository.monthBytes(deviceId, usageCollector.monthKey())
        } else {
            null
        }
        // A month that could not be read is unknown, not zero: deciding on a zero lifted a
        // cut that was in force and told the parent the child had used nothing.
        if (monthRead == null && known && settings.wifiQuotaEnabled && (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0)) {
            known = false
        }
        return CheckFacts(
            monthBytes = monthRead ?: 0L,
            todayBytes = usageRepository.storedDayBytes(deviceId, com.tarek.tekanet.core.TrustedClock.dayKey()),
            yesterdayBytes = usageRepository.storedDayBytes(deviceId, com.tarek.tekanet.domain.Dates.daysAgoKey(1)),
            today = usageCollector.todayKey(),
            month = usageCollector.monthKey(),
            usageKnown = known,
        )
    }

    private data class CheckFacts(
        val monthBytes: Long,
        val todayBytes: Long?,
        val yesterdayBytes: Long?,
        val today: String,
        val month: String,
        /** False when the counters cannot be read at all, so a quota must not be judged. */
        val usageKnown: Boolean = true,
    )

    private fun onSettings(settings: DeviceSettings) {
        currentSettings = settings
        // The document itself, not "something changed": the controller reads the cache,
        // and the listener's own cache write is asynchronous, so a derive that won that
        // race applied the previous document and its dedupe then matched that stale answer
        // until the next change.
        rederive(VpnController.Reason.SETTINGS, settings)
        syncForegroundLoop(settings)
        syncCheckLoop(settings)
        stopIfNothingToDo(settings)
    }

    /**
     * Monitoring switched off means the service goes.
     *
     * It used to keep running with a permanent notification reading "المتابعة شغالة" while
     * nothing was being monitored. It stays only when something is still enforced: a
     * block, or a cut in force.
     */
    private fun stopIfNothingToDo(settings: DeviceSettings) {
        if (settings.monitoringEnabled) return
        scope.launch {
            // Read here, inside the coroutine: both are suspend, and this function is
            // called from the settings listener, which is not.
            val child = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
            val limit = runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet())
            // One predicate, shared with the fifteen-minute worker: the two used to disagree
            // about the local block sets and the quota, and the worker's version never
            // restarted a service that had been killed.
            if (Enforcement.isAnythingEnforced(settings, child, limit)) return@launch
            runCatching { vpnController.stop() }
            // stopSelf() with no start id killed a newer ACTION_CHECK that had arrived a
            // moment earlier; this only stops when nothing newer is pending.
            // And stop asking: the periodic worker restarted this service every fifteen
            // minutes, so the child saw a monitoring notice flash ninety-six times a day
            // on a phone the parent had deliberately stopped monitoring.
            // The periodic worker is deliberately NOT cancelled. Cancelling it removed the
            // only thing that would start this service again, so when the parent switched
            // monitoring back on there was nothing on the phone listening: no settings
            // listener, no check, no quota, no cut. The worker stays enqueued and decides
            // for itself whether starting the service is worth it.
            val id = lastStartId
            if (id != 0) stopSelfResult(id) else stopSelf()
        }
    }

    /** Everything that changes the tunnel says this, and the settings listener passes the document. */
    /**
     * Reports an alert, and only then spends the marker that keeps it to once a day.
     *
     * Every one of these claimed the marker first and wrote inside a runCatching, so a
     * check on a phone with no working connection burned the claim and that alert was never
     * sent at all.
     */
    private suspend fun reportOnce(marker: String, block: suspend () -> Unit): Boolean {
        // Read-then-set was a race between the check loop and the settings listener, and
        // the claim is the one operation that has to be atomic: claimMarker exists for it.
        if (!runCatching { preferences.claimMarker(marker) }.getOrDefault(false)) return false
        val sent = runCatching { block() }.isSuccess
        // A failed send gives the claim back, so the next check can try again.
        if (!sent) runCatching { preferences.setMarker(marker, "0") }
        return sent
    }

    private fun rederive(
        reason: VpnController.Reason = VpnController.Reason.SETTINGS,
        settings: DeviceSettings? = null,
    ) {
        // Two quick edits can launch out of order: take the newest document when running.
        scope.launch { runCatching { vpnController.rederive(reason, settings?.let { currentSettings }) } }
    }

    /**
     * Follows the app in front, but only while foreground-only mode is on.
     *
     * The tunnel is built around one app, and nothing else in the app watches app
     * switches: without this the mode followed whatever was in front when settings last
     * changed, which is not what its screen promises. Five seconds is the compromise -
     * fast enough to feel like a rule, slow enough to be free when the feature is off,
     * which is its default.
     */
    private val foregroundLock = Any()

    /** The chosen check time when it is shorter than the worker's 15 minutes. */
    @Synchronized
    private fun syncCheckLoop(settings: DeviceSettings) {
        val limited = (settings.wifiQuotaEnabled &&
            (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0)) ||
            (settings.monitoringEnabled && settings.perAppDataLimitsEnabled &&
                settings.perAppDataLimitsMb.isNotEmpty())
        val pause = if (limited) com.tarek.tekanet.domain.CheckInterval.loopMillis(settings) else null
        if (pause == checkLoopMillis && (pause == null || checkLoopJob?.isActive == true)) return
        checkLoopJob?.cancel()
        checkLoopMillis = pause
        checkLoopJob = if (pause == null) {
            null
        } else {
            scope.launch(swallowFailure) {
                while (isActive) {
                    delay(pause)
                    if (!onWifi() || checkMutex.isLocked) continue
                    val session = runCatching { sessionRepository.current() }.getOrNull() ?: continue
                    val familyId = session.familyId.orEmpty()
                    if (familyId.isBlank() || session.deviceId.isBlank()) continue
                    runChecks(familyId, session.deviceId, local = true)
                }
            }
        }
    }

    private fun syncForegroundLoop(settings: DeviceSettings) {
        // The switch decides, not the stored field: with the area switched off the loop
        // still ran every five seconds, sampling the app in front for a mode that was off.
        val foregroundOn = settings.foregroundOnly &&
            com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.FOREGROUND_ONLY)
        if (!foregroundOn && !settings.watchesBackground()) {
            foregroundJob?.cancel()
            foregroundJob = null
            lastForegroundSeen = null
            return
        }
        // Claimed under a lock: check-then-assign let two callers at startup both launch a
        // loop, and two loops then ran for the life of the process.
        synchronized(foregroundLock) {
            if (foregroundJob?.isActive == true) return
            foregroundJob = scope.launch {
            // One re-derive on the way to screen-off. The loop takes no sample while the
            // screen is off, so without this the app that was in front kept its internet for
            // the whole period: start a download, lock the screen, keep going.
            var wasScreenOn = true
            var lastNetwork: com.tarek.tekanet.service.vpn.HomeNetwork.Status? = null
            while (isActive) {
                runCatching { com.tarek.tekanet.service.vpn.HomeNetwork.sample(applicationContext) }
                // Only a change of the app in front can change what the tunnel allows, so
                // the sample decides whether a re-derivation happens at all. Every tick
                // used to re-derive: an events query, a Room read, two DataStore reads and
                // sometimes the month's sum, every five seconds for the life of the
                // process, for an answer that had not changed.
                // The screen first: an events query every five seconds while the phone is
                // in a pocket was the most expensive thing this loop did, for a sample it
                // then threw away.
                val screenOn = runCatching {
                    getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
                }.getOrDefault(true)
                if (wasScreenOn && !screenOn) {
                    // So the same app is derived again when the screen comes back.
                    lastForegroundSeen = null
                    runCatching {
                        vpnController.rederive(
                            VpnController.Reason.FOREGROUND,
                            nothingInFront = true,
                        )
                    }
                }
                wasScreenOn = screenOn
                // The name can arrive after the connection, or go with the location switch.
                val network = if (onWifi()) {
                    runCatching {
                        com.tarek.tekanet.service.vpn.HomeNetwork.status(
                            applicationContext,
                            currentSettings.homeSsid,
                        )
                    }.getOrNull()
                } else {
                    null
                }
                if (network != lastNetwork) {
                    lastNetwork = network
                    // Marks where every app stood at this change, capped or not.
                    runCatching {
                        com.tarek.tekanet.service.vpn.HomeNetwork.sample(applicationContext)
                        if (com.tarek.tekanet.service.vpn.HomeNetwork.wanted(applicationContext).isNotBlank()) {
                            kotlinx.coroutines.withTimeoutOrNull(15_000L) {
                                syncManager.collectToday(fill = false)
                            }
                        }
                    }
                    runCatching { vpnController.rederive(VpnController.Reason.SETTINGS) }
                }
                val following = screenOn && onWifi()
                val sample = if (following) {
                    runCatching { usageCollector.foregroundPackageRecent() }.getOrNull()
                } else {
                    null
                }
                if (screenOn && !sample.isNullOrBlank() && sample != lastForegroundSeen) {
                    lastForegroundSeen = sample
                    // The sample it just took, so the derive does not take another.
                    runCatching { vpnController.rederive(VpnController.Reason.FOREGROUND, null, sample) }
                }
                // With the screen off there is no app switching to notice, and this loop
                // was waking the process twelve times a minute all night.
                delay(
                    when {
                        !screenOn -> SCREEN_OFF_TICK_MILLIS
                        following -> FOREGROUND_TICK_MILLIS
                        else -> OFF_WIFI_TICK_MILLIS
                    },
                )
            }
            }
        }
    }

    /** Nothing is enforced on a network that is not surely home, so the parent is told. */
    private suspend fun reportUnsureNetwork(familyId: String, deviceId: String, settings: DeviceSettings) {
        if (!onWifi()) return
        val status = com.tarek.tekanet.service.vpn.HomeNetwork.status(applicationContext, settings.homeSsid)
        if (status != com.tarek.tekanet.service.vpn.HomeNetwork.Status.UNKNOWN &&
            status != com.tarek.tekanet.service.vpn.HomeNetwork.Status.STRANGE_ROUTER
        ) {
            return
        }
        reportOnce("netUnknown:${usageCollector.todayKey()}") {
            alertRepository.report(
                familyId,
                deviceId,
                sessionRepository.current().deviceLabel,
                com.tarek.tekanet.data.model.AlertKind.OTHER,
                "netUnknown",
            )
        }
    }

    /**
     * A manual cut must not quietly disappear. The tunnel is started from an intent, and
     * a service restarted by the system can come back without one, so every tick checks
     * that a cut which should be in force still is.
     */
    private suspend fun ensureCutApplied(deviceId: String, settings: DeviceSettings) {
        val manual = settings.cutMode == CutMode.MANUAL && settings.cutInternet
        // Decided before the month is read: with neither a manual cut nor a blocking quota
        // there is nothing to keep up, and the read was a month-long query per check.
        val quotaPossible = !manual &&
            settings.cutMode != CutMode.MANUAL &&
            settings.wifiQuotaEnabled &&
            (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0) &&
            settings.wifiQuotaAction == QuotaAction.BLOCK_ALL
        if (!manual && !quotaPossible) return
        val monthRead = usageRepository.monthBytes(deviceId, usageCollector.monthKey())
        // A month with no row yet is fresh, not spent: on the 1st, before the first row of
        // the new month exists, treating null as spent cut the whole device again. A failed
        // count still counts as spent, which is what protects a real cut.
        val freshMonth = monthRead == null && runCatching {
            usageRepository.daysCoveredOrThrow(deviceId, usageCollector.monthKey()) == 0
        }.getOrDefault(false)
        if (freshMonth) return
        val quota = settings.cutMode != CutMode.MANUAL &&
            settings.wifiQuotaEnabled &&
            (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0) &&
            settings.wifiQuotaAction == QuotaAction.BLOCK_ALL &&
            // An unreadable month counts as spent here. This function only re-applies a cut
            // that should already be in force, and deciding "not spent" on a failed read
            // skipped that and left the child online.
            (
                monthRead == null || com.tarek.tekanet.domain.DailyQuota.spent(
                    settings,
                    monthRead,
                    usageRepository.storedDayBytes(deviceId, com.tarek.tekanet.core.TrustedClock.dayKey()),
                    usageRepository.storedDayBytes(deviceId, com.tarek.tekanet.domain.Dates.daysAgoKey(1)),
                )
                )
        if (!manual && !quota) return
        // Off Wi-Fi there is nothing to keep up: the controller takes the tunnel down.
        if (!onWifi()) return
        // Away from the home network nothing is cut on purpose: not a failure to report.
        if (!com.tarek.tekanet.service.vpn.HomeNetwork.applies(applicationContext, settings.homeSsid)) return
        // A cut that cannot run because the phone never gave consent is the worst state
        // of all: the screen says the internet is cut and it is not. Say so, once a day.
        if (!vpnController.isPrepared()) {
            val date = usageCollector.todayKey()
            reportOnce("cutNoConsent:$date") {
                val session = sessionRepository.current()
                alertRepository.report(
                    familyId = session.familyId.orEmpty(),
                    deviceId = session.deviceId,
                    deviceName = session.deviceLabel,
                    kind = AlertKind.VPN_STOPPED,
                    detail = "noConsent",
                )
            }
            return
        }
        if (!vpnState.isActive.value) {
            vpnController.rederive(VpnController.Reason.TICK)
            // The cut was asked for and the tunnel still did not come up. Wait for the
            // real state instead of assuming one and a half seconds is enough: that
            // assumption produced "the protection is off" alerts about a tunnel that was
            // merely still starting.
            var up = false
            // break, not return@repeat: that label ends one iteration, so the loop always
            // slept its full four seconds while holding the check's only slot.
            for (attempt in 0 until VPN_STATE_POLLS) {
                delay(VPN_STATE_POLL_MILLIS)
                if (vpnState.isActive.value) {
                    up = true
                    break
                }
            }
            if (!up) {
                val date = usageCollector.todayKey()
                reportOnce("cutDown:$date") {
                    val session = sessionRepository.current()
                    alertRepository.report(
                        familyId = session.familyId.orEmpty(),
                        deviceId = session.deviceId,
                        deviceName = session.deviceLabel,
                        kind = AlertKind.VPN_STOPPED,
                        detail = "cutDown",
                    )
                }
            }
        }
    }

    /** True while the phone's active network is Wi-Fi. */
    private fun onWifi(): Boolean = runCatching {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        manager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    /**
     * An always-allowed list whose apps are all gone.
     *
     * The tunnel falls back to a full cut in that case, which is right but silent. The
     * parent is told once a day, so a phone cut for a reason nobody remembers does not
     * sit there unexplained.
     */
    private suspend fun checkWhitelist(
        familyId: String,
        deviceId: String,
        settings: DeviceSettings,
        facts: CheckFacts,
    ) {
        if (settings.whitelist.isEmpty()) return
        val installed = runCatching { catalog.installedApps().map { it.packageName }.toSet() }
            .getOrDefault(emptySet())
        if (settings.whitelist.any { it in installed }) return
        // Only report a cut that the service really made for this reason.
        val applied = vpnState.applied.value
        if (!applied.cutAll || applied.fallbackFor.isEmpty()) return
        reportOnce("whitelistGone:${facts.today}") {
            val session = sessionRepository.current()
            alertRepository.report(
                familyId = familyId,
                deviceId = deviceId,
                deviceName = session.deviceLabel,
                // Its own kind: BLOCK_DROPPED's sentence says the rules point at apps that
                // are not installed and were left as they are, which is the opposite of what
                // happened here - every allowed app went, so the whole device was cut.
                kind = AlertKind.WHITELIST_LOST,
                detail = getString(R.string.alert_whitelist_lost_detail),
            )
        }
    }

    /**
     * The quota's own cut.
     *
     * When the month's data is used up and the parent picked a cut for it, the whole
     * device goes off until the month rolls over. The parent hears about it once a month,
     * the child once a month, and the state is recomputed from the counters on every
     * check, so a new month starts clean without anyone clearing a flag.
     */
    private suspend fun checkQuotaCut(
        familyId: String,
        deviceId: String,
        settings: DeviceSettings,
        facts: CheckFacts,
    ) {
        // Unreadable counters are not zero bytes: leave the cut where it is rather than
        // lifting a spent quota because the permission was revoked.
        if (!facts.usageKnown) return
        val cut = quotaReached(settings, facts)
        if (cut) {
            val month = facts.month
            val used = facts.monthBytes
            // A daily cut is news every day it happens, a monthly one once.
            val monthly = settings.wifiQuotaMb > 0 &&
                used >= com.tarek.tekanet.domain.DailyQuota.monthLimitMb(settings).toLong() * BYTES_PER_MB
            val extra = if (monthly) {
                com.tarek.tekanet.domain.DailyQuota.monthExtraMb(settings)
            } else {
                com.tarek.tekanet.domain.DailyQuota.dayExtraMb(settings)
            }
            reportOnce("quotaCut:${if (monthly) month else facts.today}" + if (extra > 0) "+$extra" else "") {
                alertRepository.report(
                    familyId,
                    deviceId,
                    sessionRepository.current().deviceLabel,
                    AlertKind.QUOTA_EXHAUSTED,
                    Size.format(this, used),
                )
            }.let { reported ->
                // The child's own notice follows the report, not the claim: it used to be
                // shown before a write that could fail.
                if (reported && preferences.dataNoticesEnabled()) notifications.showQuotaStage(100)
            }
        }
        // Whether the cut is in force is not remembered here: the controller reads the
        // counter itself, so a process that dies and comes back cannot forget it.
        rederive(VpnController.Reason.TICK)
    }

    /** True when the parent chose a cut and the month's data is spent. */
    private fun quotaReached(settings: DeviceSettings, facts: CheckFacts): Boolean {
        // Manual mode: the device-wide switch is the only thing that cuts.
        if (settings.cutMode == CutMode.MANUAL) return false
        if (!settings.wifiQuotaEnabled || (settings.wifiQuotaMb <= 0 && settings.wifiDailyQuotaMb <= 0)) return false
        if (!com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.QUOTA)) return false
        if (settings.wifiQuotaAction != QuotaAction.BLOCK_ALL) return false
        return com.tarek.tekanet.domain.DailyQuota.spent(settings, facts.monthBytes, facts.todayBytes, facts.yesterdayBytes)
    }

    /**
     * The child's own blocks live on this phone, so the tunnel reads them from here
     * rather than from the parent's settings document.
     */
    private suspend fun refreshChildBlocks(settings: DeviceSettings) {
        val packages = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
        val wasHolding = holdingChildBlocks
        holdingChildBlocks = packages.isNotEmpty()
        // Re-posted when the answer changes: the notice is built once, at start, so a phone
        // whose only remaining job became holding a cut kept saying المتابعة شغالة for the
        // life of the process, and the reverse when the blocks were lifted.
        if (wasHolding != holdingChildBlocks) runCatching { startAsForeground() }
        if (preferences.childBlockedMigrationLost()) {
            // A block list that existed and came back empty is the one upgrade failure
            // that must never be quiet: the phone looks blocked and is not.
            val date = usageCollector.todayKey()
            reportOnce("childBlocksLost:$date") {
                val session = sessionRepository.current()
                runCatching {
                    alertRepository.report(
                        familyId = session.familyId.orEmpty(),
                        deviceId = session.deviceId,
                        deviceName = session.deviceLabel,
                        kind = AlertKind.CHILD_BLOCKS_LOST,
                        detail = "",
                    )
                }
            }
        }
        rederive()
    }

    private fun handleCommand(familyId: String, deviceId: String, command: DeviceCommand) {
        // A command that is already being handled must not be handled again: the pending
        // list is replayed in full on every snapshot, and the retry re-attaches routinely.
        if (!inFlightCommands.add(command.id)) return
        scope.launch {
            try {
                // Consumed before acting. The other way round, a command whose action threw
                // stayed pending and ran again on the next snapshot.
                runCatching { commandRepository.consume(familyId, deviceId, command.id) }
                when (command.type) {
                    CommandType.SYNC_NOW -> runCatching { syncManager.syncNow(force = true) }
                    CommandType.RELOAD_SETTINGS ->
                        vpnController.rederive(VpnController.Reason.COMMAND)
                }
            } finally {
                inFlightCommands.remove(command.id)
            }
        }
    }

    /**
     * The staged data notices: a quarter, a half and three quarters of the data quota.
     *
     * Data is the number that matters here, so the stages count bytes, not minutes. The
     * pool is this phone's own quota, which is the only pool that is enforced. Markers
     * are per month, so each stage fires once and a restart cannot replay one.
     */
    private suspend fun checkQuotaStages(
        familyId: String,
        deviceId: String,
        settings: DeviceSettings,
        facts: CheckFacts,
    ) {
        if (!settings.wifiQuotaEnabled || (settings.wifiQuotaMb <= 0 && settings.wifiDailyQuotaMb <= 0)) return
        // The switch is the parent's word: with the quota area off, the family was still
        // getting quarter, half, three quarters and ninety notices about it.
        if (!com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.QUOTA)) return
        if (!facts.usageKnown) return

        val used = facts.monthBytes
        val quota = com.tarek.tekanet.domain.DailyQuota.monthLimitMb(settings).toLong() * BYTES_PER_MB
        if (preferences.dataNoticesEnabled()) {
            val allowance = com.tarek.tekanet.domain.DailyQuota.allowance(settings, facts.yesterdayBytes)
            val dayLow = settings.wifiDailyQuotaMb > 0 && (facts.todayBytes ?: 0L) >= allowance * 8 / 10
            val key = when {
                dayLow -> "low20:${facts.today}"
                quota > 0L && used >= quota * 8 / 10 -> "low20:${facts.month}:$quota"
                else -> null
            }
            if (key != null && preferences.marker(key) != "1") {
                preferences.setMarker(key, "1")
                notifications.showQuotaStage(80)
            }
        }
        if (quota <= 0L) return
        val stage = LimitMonitor.stageReached(used, quota) ?: return

        val marker = LimitMonitor.markerOf(stage, "${facts.month}:$quota")
        val kind = LimitMonitor.kindOf(stage)
        // Reported first, then claimed: the marker used to be spent before a write that
        // could fail on a dead connection, and that stage was never announced at all.
        val reported = reportOnce(marker) {
            alertRepository.report(
                familyId,
                deviceId,
                sessionRepository.current().deviceLabel,
                kind,
                Size.format(this, used),
            )
        }
        // The child can silence its own notices; the parent's alert above is not this
        // phone's to switch off.
        if (reported && preferences.dataNoticesEnabled()) notifications.showQuotaStage(stage.percent)
    }

    /**
     * Per-app data caps.
     *
     * Blocking goes through saving mode, the path that already blocks apps: the app joins
     * the blocked set and the tunnel does the work. The cap is recomputed from today's
     * counter on every check, so it resets at the local day boundary by itself and a
     * restart cannot lose it; only "the child was already told" is remembered, per day.
     */
    private suspend fun checkAppLimits(
        familyId: String,
        deviceId: String,
        settings: DeviceSettings,
        facts: CheckFacts,
    ) {
        // Manual mode governs the device-wide switch only. It used to return here, which
        // froze yesterday's per-app blocks in preferences for ever: the cap is a function of
        // today's counter and has to be recomputed every check, or an app stays cut with no
        // reason on any screen.
        val packages = mutableSetOf<String>()
        // Monitoring off is the parent's own decision: a configured cap is monitoring, so
        // it must not keep cutting an app just because another rule keeps the service up.
        // Decided here rather than left to whichever rule happened to be on.
        if (!settings.monitoringEnabled) {
            if (preferences.perAppBlockedApps().isNotEmpty()) {
                preferences.setPerAppBlockedApps(emptySet())
                rederive(VpnController.Reason.TICK)
            }
            return
        }
        if (settings.perAppDataLimitsEnabled) packages += settings.perAppDataLimitsMb.keys
        if (packages.isEmpty()) {
            // An app the parent switched off needs the tunnel even with no per-app limits.
            if (preferences.perAppBlockedApps().isNotEmpty()) {
                preferences.setPerAppBlockedApps(emptySet())
                rederive(VpnController.Reason.TICK)
            }
            return
        }

        val date = facts.today
        val session = sessionRepository.current()

        // Not wrapped in runCatching: reportOnce has to see a failed write, or it would
        // spend the marker on an alert that never left the phone.
        suspend fun alert(kind: AlertKind, detail: String) {
            alertRepository.report(familyId, deviceId, session.deviceLabel, kind, detail)
        }

        // A cap that cannot be measured must not fail quietly: say so once a day.
        if (!permissions.hasUsageAccess()) {
            // The same marker the main check uses: three markers for one kind meant the
            // parent got the same notice twice a day and once more as appBytes.
            reportOnce("usageLost:$date") {
                alert(AlertKind.USAGE_ACCESS_REVOKED, "appLimits")
            }
            return
        }

        // The day this phone would push, read once and cached: the same rows the parent's
        // app page renders. Judging the limit from a separate per-app query is how a limit
        // fired on a number no screen showed.
        // The same must-include set a normal sync computes: the capped packages AND the
        // blocked ones. With the caps alone, a blocked app that moved no bytes today was
        // dropped from the pushed day, and the push is a full set, so it vanished from the
        // parent's and the child's app list until the next sync.
        val mustInclude = packages + settings.blockedApps +
            // The child's own blocks too: a normal sync keeps them, and without them a
            // child-blocked app with no traffic vanished from the family's day.
            runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
        // No fill here: this runs inside the check's fifteen-second step.
        // The day the sync collected seconds ago in this same cycle, when there is one: the
        // worker syncs and then starts this check, and the check used to walk the counters
        // again for a number it already had.
        val collectedAt = runCatching { preferences.marker("collectedAt")?.toLongOrNull() }
            .getOrNull() ?: 0L
        val reuse = collectedAt > 0L &&
            com.tarek.tekanet.core.TrustedClock.now() - collectedAt < COLLECT_REUSE_MILLIS
        // Mapped to the domain model: the cached rows are Room entities and the collected
        // day carries AppUsage, so the two branches have to share one element type.
        val cachedApps: List<com.tarek.tekanet.data.model.AppUsage>? = if (reuse) {
            runCatching {
                usageRepository.observeCachedApps(deviceId, date).first().map { row ->
                    com.tarek.tekanet.data.model.AppUsage(
                        packageName = row.packageName,
                        label = row.label,
                        category = com.tarek.tekanet.data.model.AppCategory.fromWire(row.category),
                        wifiBytes = row.wifiBytes,
                        mobileBytes = 0L,
                        foregroundMillis = row.foregroundMillis,
                    )
                }
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        var collected: UsageDay? = null
        val apps = cachedApps ?: runCatching {
            syncManager.collectToday(mustInclude, fill = false).also { collected = it }?.apps
        }.getOrNull()
        val day = collected
        if (apps == null) {
            // Unmeasurable is not zero. A cap that silently never fires is the worst
            // outcome here, so the parent is told once a day that this phone cannot
            // report per-app data.
            reportOnce("usageLost:$date") {
                alert(AlertKind.USAGE_ACCESS_REVOKED, "appBytes")
            }
            return
        }
        val bytes = apps.associate { it.packageName to it.wifiBytes }
        val blocked = AppLimits.blocked(settings = settings, bytesByPackage = bytes)
        if (settings.perAppDataLimitsEnabled &&
            com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.APP_CAP) &&
            runCatching { preferences.dataNoticesEnabled() }.getOrDefault(true)
        ) {
            settings.perAppDataLimitsMb.forEach { (packageName, limitMb) ->
                val used = bytes[packageName] ?: 0L
                if (limitMb > 0 && packageName !in blocked.keys && used >= limitMb * 800_000L) {
                    reportOnce("appNear:$date:$packageName") {
                        notifications.showAppNearLimit(catalog.label(packageName))
                    }
                }
            }
        }

        // The block set is persisted before anything tells anyone: a Firestore add that
        // outlived the fifteen-second step used to abort this loop, so the child was told,
        // the marker was spent, the parent never heard, and the app kept its internet.
        val previous = runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet())
        runCatching { preferences.setPerAppBlockedApps(blocked.keys) }
        blocked.forEach { (packageName, block) ->
            val label = catalog.label(packageName)
            val reason = AppLimits.describe(block).resolve(this)
            val reported = reportOnce("appBlock:$date:$packageName") {
                // The kind's wording ends with حد النهارده, and the app has to be in the
                // detail: the parent read the device name and an amount with no app named.
                alert(AlertKind.APP_LIMIT_REACHED, "$label: $reason")
            }
            // The child can turn these off, and the settings screen promises that this phone
            // then goes quiet. Told once, and only when the report landed.
            if (reported && runCatching { preferences.dataNoticesEnabled() }.getOrDefault(true)) {
                notifications.showAppBlocked(label, reason)
            }
        }

        // Persisted above, before anything was told: a kill between the two used to lose a
        // block the screen had already shown.
        if (previous != blocked.keys) {
            rederive(VpnController.Reason.TICK)
            // The moment a cap changes what is blocked, the day the parent is looking at
            // is already out of date: the bytes that caused the cut were never pushed, so
            // the parent saw the app blocked with the limit still "not reached". One push,
            // forced, so the two agree from the same second.
            // Handed the day this check already collected: the sync used to collect it
            // again, so every cap check measured the day twice.
            // force = false: a forced push bypasses syncEnabled, so a family that turned
            // usage sync off still had today's document written after every cap change.
            runCatching { syncManager.syncNow(force = false, collectedDay = day) }
        }

        // A block that only exists on paper is worse than no block: check the tunnel.
        if (blocked.isNotEmpty() && !vpnState.isActive.value) {
            for (attempt in 0 until VPN_STATE_POLLS) {
                delay(VPN_STATE_POLL_MILLIS)
                if (vpnState.isActive.value) break
            }
            if (!vpnState.isActive.value) {
                reportOnce("appVpn:$date") { alert(AlertKind.VPN_STOPPED, "appLimits") }
            }
        }
    }

    override fun onDestroy() {
        // The scope goes first: requestStop sets the barrier that a derive already past its
        // last suspension point reads before it starts anything, and cancelling afterwards
        // left that derive free to start a tunnel under a service that was going away.
        runCatching { unregisterReceiver(packageReceiver) }
        scope.cancel()
        vpnController.requestStop()
        networkCallback?.let { callback ->
            runCatching {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
        loopJob?.cancel()
        settingsJob?.cancel()
        commandsJob?.cancel()
        foregroundJob?.cancel()
        checkLoopJob?.cancel()
        tunnelCollector?.cancel()
        tunnelCollector = null
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        /** Screen off: no app can come to the front, so the loop sleeps. */
        const val SCREEN_OFF_TICK_MILLIS = 60_000L
        const val OFF_WIFI_TICK_MILLIS = 15_000L

        /** One network step of a check may not hold the check slot for ever. */
        const val CHECK_STEP_MILLIS = 15_000L

        const val ACTION_CHECK = "com.tarek.tekanet.monitoring.CHECK"

        /** Re-posts the ongoing notice after the child's own block list changed. */
        const val ACTION_REFRESH_NOTICE = "com.tarek.tekanet.monitoring.NOTICE"

        /**
         * Whether this service is up, so a refresh never starts one.
         *
         * A child phone with monitoring switched off has no service to re-word, and starting
         * one to say nothing is how a phone the parent had deliberately stopped grew a
         * permanent notice again.
         */
        @Volatile
        private var running = false

        /** Short enough to settle an average, long enough not to thrash the tunnel. */
        private const val FOREGROUND_TICK_MILLIS = 5_000L
        private const val DENIALS_BEFORE_REMOVAL = 3L
        /** How recent a collection has to be for the cap check to reuse it instead of measuring. */
        private const val COLLECT_REUSE_MILLIS = 60_000L
        // The tunnel reports active only after a forced package scan and establish(), so
        // six polls over four seconds expired on a slow phone with many apps and reported
        // VPN_STOPPED about a cut that was about to come up. The budget is now twelve
        // seconds, still inside the check's fifteen-second step.
        private const val VPN_STATE_POLLS = 12
        private const val VPN_STATE_POLL_MILLIS = 1_000L
        /** Retries before an incomplete session stops the service instead of looping. */
        private const val MAX_LOOP_RETRIES = 5
        private const val LOOP_RETRY_MILLIS = 30_000L
        private const val BYTES_PER_MB = 1_000_000L

        fun start(context: Context) {
            runCatching {
                context.startForegroundService(Intent(context, MonitoringService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, MonitoringService::class.java)) }
        }

        /** Asks a running service to re-post its notice. Does nothing when it is not up. */
        fun refreshNotice(context: Context) {
            if (!running) return
            runCatching {
                context.startService(
                    Intent(context, MonitoringService::class.java).setAction(ACTION_REFRESH_NOTICE),
                )
            }
        }
    }
}
