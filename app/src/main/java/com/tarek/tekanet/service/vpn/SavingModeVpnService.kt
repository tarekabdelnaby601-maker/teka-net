package com.tarek.tekanet.service.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.VpnService
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.tarek.tekanet.R
import com.tarek.tekanet.data.repository.CutReason
import com.tarek.tekanet.data.repository.VpnState
import com.tarek.tekanet.notifications.Notifications
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.concurrent.withLock
import java.io.IOException
import javax.inject.Inject
import kotlin.concurrent.thread

/**
 * Saving mode: a local VPN with no remote server. Traffic never leaves the phone.
 *
 * How blocking works without a userspace TCP stack: the interface is built so the apps
 * that must stay online are *excluded* from the tunnel (`addDisallowedApplication`), so
 * their traffic goes straight out over the real network. Every other app is routed into
 * the tunnel, and this service simply reads and discards its packets. That is a clean,
 * cheap block: no packet parsing, no forwarding, no proxy, nothing to leak.
 *
 * A per-app block uses the same tunnel: the app joins the blocked set, is never excluded,
 * and its packets are dropped like any other.
 */
@AndroidEntryPoint
class SavingModeVpnService : VpnService() {

    @Inject
    lateinit var vpnState: VpnState

    @Inject
    lateinit var notifications: Notifications

    @Inject
    lateinit var controller: VpnController

    @Inject
    lateinit var alertRepository: com.tarek.tekanet.data.repository.AlertRepository

    @Inject
    lateinit var sessionRepository: com.tarek.tekanet.data.repository.SessionRepository

    /** Watches Wi-Fi come and go, so the filter does not depend on another service to notice. */
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        // The only network listener used to live in the monitoring service. With it dead,
        // this tunnel kept cutting blocked apps on mobile data and never rebuilt when Wi-Fi
        // came back - the phone looked filtered and was filtering the wrong network.
        runCatching {
            val manager = getSystemService(android.net.ConnectivityManager::class.java)
            val callback = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    runCatching { controller.rederiveSoon(VpnController.Reason.NETWORK) }
                }

                override fun onLost(network: android.net.Network) {
                    runCatching { controller.rederiveSoon(VpnController.Reason.NETWORK) }
                }
            }
            manager?.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }
    }

    /**
     * One apply at a time, in the order the intents arrived.
     *
     * Every onStartCommand used to launch its own reconfigure on the default pool, so two
     * applies could run at once, both establish, and the older one win the assignment. The
     * parent unblocked an app and the phone kept it blocked, while the controller had
     * already recorded the newer config as applied, so its dedupe never corrected it until
     * the process restarted. A single thread makes the last intent the last apply, which is
     * what the caller means, and it stops the loser's establish from leaking a descriptor
     * and a drain thread.
     */
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tekanet-vpn-apply").apply { isDaemon = true }
    }

    private val scope = CoroutineScope(SupervisorJob() + worker.asCoroutineDispatcher())

    /** Set before the scope is cancelled: an apply in flight must not establish. */
    @Volatile
    private var destroyed = false

    @Volatile
    private var tun: ParcelFileDescriptor? = null

    @Volatile
    private var pump: Thread? = null

    /** The newest start this service was given, so a stop cannot outrun a queued one. */
    @Volatile
    private var lastStartId: Int = 0

    /** The start id that built the tunnel currently installed. */
    @Volatile
    private var tunnelStartId: Int = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (startId != 0) lastStartId = startId
        if (intent?.action == ACTION_START) pendingStarts.updateAndGet { maxOf(0, it - 1) }
        // No extras means the system started us: always-on VPN after a reboot, or a
        // restart after the process was killed. Android gives no intent to read here, so
        // the tunnel is rebuilt from what the phone already stores. Returning sticky
        // keeps the system's own retry alive; the rebuild happens off the main thread.
        val startedBySystem = intent == null ||
            intent.action == VpnService.SERVICE_INTERFACE ||
            intent.action == null
        if (startedBySystem) {
            // Off Wi-Fi there is nothing to enforce and nothing to rebuild. Going foreground
            // and stopping made the platform retry on its own backoff, so an always-on phone
            // on mobile data cycled a foreground service and its notification.
            if (!onWifiNow() && !BlockNet.anyMobile(this)) {
                // Started by the system and nothing to do: stop it, or a started service is
                // left running with nobody to stop it.
                stopSelf(startId)
                return START_NOT_STICKY
            }
            startForegroundNotification("")
            scope.launch {
                // The answer is whether an apply was asked for, not whether a tunnel is up:
                // the tunnel is established later, inside a second coroutine, so reading
                // the live state here was always false and the service stopped itself
                // before it could build anything. After a reboot, an update or a kill with
                // always-on VPN, the phone was open while the screen said covered.
                val outcome = runCatching { controller.rebuildFromStoredState() }
                    .getOrDefault(VpnController.Outcome.UNKNOWN)
                // Only "nothing to enforce" closes the service. An undecided answer - no
                // foreground sample yet after a reboot, an unreadable settings copy - used
                // to stop it too, and a foreground-only phone then had every blocked app
                // online until the screen woke. An empty foreground service with a
                // permanent notification is still a phone lying about being protected, so
                // NOTHING does stop it.
                if (outcome == VpnController.Outcome.NOTHING) deactivate(startId)
            }
            return START_STICKY
        }

        val excluded = intent?.getStringArrayListExtra(EXTRA_EXCLUDED)?.toSet().orEmpty()
        val blocked = intent?.getStringArrayListExtra(EXTRA_BLOCKED)?.toSet().orEmpty()
        val cutAll = intent?.getBooleanExtra(EXTRA_CUT_ALL, false) == true
        val label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
        val reason = intent?.getStringExtra(EXTRA_REASON)
            ?.let { value -> runCatching { CutReason.valueOf(value) }.getOrNull() }
            ?: CutReason.NONE

        // A refusal here stops the service; rebuilding after it would establish a tunnel on
        // a service that has already decided to go.
        if (!startForegroundNotification(label)) return START_NOT_STICKY
        // Off the main thread: a rebuild lists the installed packages and calls
        // establish(), and a per-app cap rebuilds every few seconds.
        scope.launch {
            runCatching { reconfigure(excluded, blocked, cutAll, reason, startId) }
        }
        return START_STICKY
    }

    /**
     * Rebuilds the tunnel. Called when the allowed set changes; only apps inside the
     * tunnel are affected by the rebuild, apps that bypass it keep their connections.
     */
    private fun reconfigure(
        excluded: Set<String>,
        blocked: Set<String>,
        cutAll: Boolean = false,
        reason: CutReason = CutReason.NONE,
        startId: Int = 0,
        fallbackFor: Set<String> = emptySet(),
    ) {
        if (destroyed) return
        // No closeTunnel() here. The old tunnel is closed only after the new one is
        // established, at the bottom of this function; closing first opened a window in
        // which every captured app was briefly free, and it also nulled the very
        // references the swap at the bottom needs.
        if (!cutAll && excluded.isEmpty() && blocked.isEmpty()) {
            deactivate(startId)
            return
        }

        // The installed set is refreshed BEFORE the dedupe test. The epoch it carries is
        // only bumped inside installedPackages(), so testing the epoch first meant it was
        // always the stale value on the one path it exists for: the parent blocks a game,
        // the child installs it, the receiver rederives, the controller sends the identical
        // intent, and this swallowed it - the new app had full internet while the parent's
        // screen said blocked.
        // Forced, not cached: the refresh below read the 60-second cache, so a game
        // installed within a minute of the last read kept the stale set, the intent stayed
        // identical, and the dedupe swallowed the rebuild.
        installedPackages(force = true)

        // The same answer twice is not a rebuild. The controller dedupes too, but it only
        // knows what it last *asked* for, so a tunnel still coming up can be asked for
        // again; each rebuild costs a thread and a descriptor.
        if (tun != null &&
            excluded == appliedExcluded &&
            blocked == appliedBlocked &&
            cutAll == appliedCutAll &&
            installedEpoch == appliedInstalledEpoch
        ) {
            // The controller may have invalidated the record, so publish all of it again.
            vpnState.setApplied(
                com.tarek.tekanet.data.repository.VpnState.Applied(
                    valid = true,
                    excluded = excluded,
                    blocked = blocked,
                    cutAll = cutAll,
                    fallbackFor = fallbackFor,
                ),
            )
            // The same cut for a different reason still has to reach the screens: with a
            // manual cut and a spent quota both true, the child's line kept naming the
            // parent after the quota was what ran out.
            if (reason != appliedReason) {
                appliedReason = reason
                vpnState.setCutReason(reason)
            }
            return
        }

        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(MTU)
            .addAddress(LOCAL_ADDRESS, 32)
            .addRoute("0.0.0.0", 0)
            // IPv6 is the quiet way out: a phone on a v6 network reaches everything with
            // no v4 route involved, so a cut that only captures 0.0.0.0/0 is not a cut.
            .addAddress(LOCAL_ADDRESS_V6, 128)
            .addRoute("::", 0)

        // The phone's own resolvers, not a hardcoded address: a captured app has to be
        // able to resolve names while it is allowed through, and a public resolver the
        // network blocks would look exactly like "no internet".
        systemDnsServers().forEach { server ->
            runCatching { builder.addDnsServer(server) }
        }


        // Android refuses a builder that both allows and disallows applications, so the
        // two modes never mix. In blocking mode this app stays outside the tunnel so it
        // can still sync; in per-app mode it is never listed, because an allowed app is
        // captured and dropped like any other.
        // Only packages that exist on this phone can go into a builder. A block written
        // on another device - a parent blocking from a sibling's app list, or "apply to
        // all" copying the list over - carries names that are not installed here, and
        // addAllowedApplication throws for those. That throw used to leave `applied` at
        // zero and escalate to a full cut, so blocking one missing app took the whole
        // phone offline while its screen still said the internet was on.
        // An unreadable list is unknown, not empty: treated as empty, a whitelist whose
        // apps could not be seen escalated to a device-wide cut on a transient failure.
        val installed = installedPackages()
        val usable = installed.takeIf { it.isNotEmpty() }
        if (usable == null && (excluded.isNotEmpty() || blocked.isNotEmpty())) {
            // Keep whatever is running rather than guess. The per-app branch was left out,
            // so a transient PackageManager failure filtered every blocked name away, found
            // nothing to apply, and deactivated - lifting a real block while the state said
            // nothing was running.
            return
        }
        val excludedHere = if (usable == null) excluded else excluded.filter { it in usable }.toSet()
        val blockedHere = if (usable == null) blocked else blocked.filter { it in usable }.toSet()

        var applied = 0
        when {
            cutAll -> {
                // A device-wide cut: every app is captured and dropped on purpose, and
                // only this app stays outside so the phone can still take commands.
                runCatching { builder.addDisallowedApplication(packageName) }
                applied = 1
            }
            excluded.isNotEmpty() -> {
                // Blocking mode: everything except the excluded set is captured.
                (excludedHere - blockedHere).forEach { pkg ->
                    if (runCatching { builder.addDisallowedApplication(pkg) }.isSuccess) applied++
                }
                runCatching { builder.addDisallowedApplication(packageName) }
            }
            else -> {
                // Per-app mode: only these apps are captured, everything else is free.
                (blockedHere - packageName).forEach { pkg ->
                    if (runCatching { builder.addAllowedApplication(pkg) }.isSuccess) applied++
                }
            }
        }

        if (applied <= 0) {
            // Blocking mode with every allowed app gone from this phone: the whitelist was
            // the whole rule, so the honest reading is "nothing is allowed" and the phone
            // is cut. Per-app mode with nothing installed is simply nothing to do - a cut
            // there would be a cut nobody asked for.
            if (!cutAll && excluded.isNotEmpty()) {
                // The label the controller sent describes the config it asked for, which was
                // "these apps are allowed": over a full cut that is the opposite of the
                // truth, so the notice is re-posted with what is actually happening.
                startForegroundNotification(getString(R.string.vpn_notification_all_cut))
                reconfigure(
                    excluded = emptySet(),
                    // The requested set, not the filtered one: the controller compares its
                    // own request against what this service reports, and a filtered set it
                    // never derived made the two dedupes disagree for ever, tearing the
                    // tunnel down and rebuilding it on every tick.
                    blocked = blocked,
                    cutAll = true,
                    reason = CutReason.RULES,
                    startId = startId,
                    fallbackFor = excluded,
                )
            } else {
                // Per-app mode with nothing it was asked to block installed here: keep the
                // tunnel down but record the config as applied. Deactivating published an
                // invalid state, so the controller's dedupe never settled and every derive
                // started and stopped this service again - about two hundred times a day
                // for one block on an app this phone does not have.
                closeTunnel()
                vpnState.idleBlocked = blocked
                if (startId != 0) stopSelfResult(startId) else stopSelf()
            }
            return
        }

        val established = runCatching { builder.establish() }.getOrNull()
        if (established == null) {
            // Keep the running tunnel: a transient refusal used to move the phone from
            // blocked to free, and the next derive tries again.
            if (tun == null) deactivate(startId)
            return
        }
        if (destroyed) {
            // The service died while the builder was working: hand the descriptor back
            // rather than keeping a tunnel nobody owns.
            runCatching { established.close() }
            return
        }

        // The new tunnel is up before the old one goes: rebuilding the same block must
        // not open a window in which the phone is briefly free. Publishing the state and
        // installing the descriptor happen under one lock, the same one closeTunnel takes:
        // onDestroy runs on the main thread and could otherwise finish between the two,
        // leaving a tunnel whose owner no longer exists.
        val previousPump: Thread?
        stateLock.withLock {
            if (destroyed) {
                runCatching { established.close() }
                return
            }
            previousPump = pump
            // The id that built the tunnel that is running now. deactivate passes this one,
            // not the newest: stopSelfResult refuses a stop only for an id newer than the
            // last start, so handing it the newest id made the stop always succeed - the
            // exact case the guard exists to protect.
            tunnelStartId = startId
            tun = established
            vpnState.idleBlocked = null
            appliedExcluded = excluded
            appliedBlocked = blocked
            appliedCutAll = cutAll
            appliedReason = reason
            appliedInstalledEpoch = installedEpoch
            // The tunnel is up: this is the moment the state is true, and the moment the
            // reason may be published.
            vpnState.setActive(true)
            vpnState.setCutReason(reason)
            // What this tunnel is really built from, for the controller's dedupe: it used
            // to assume that a start it sent was a start that took effect.
            vpnState.setApplied(
                com.tarek.tekanet.data.repository.VpnState.Applied(
                    valid = true,
                    excluded = excluded,
                    blocked = blocked,
                    cutAll = cutAll,
                    fallbackFor = fallbackFor,
                ),
            )
            // A self-pipe per tunnel: it wakes the drain the moment the tunnel is replaced
            // or closed, instead of the drain polling twice a second for the whole life of
            // the tunnel - about 170k wakeups a day for a signal that changes rarely.
            val wake = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
            previousWakeWrite = drainWakeWrite
            drainWakeWrite = wake?.get(1)
            pump = thread(name = "tekanet-vpn-drain", isDaemon = true) {
                drain(established, wake?.get(0))
            }
            // The old drain is woken by closing its pipe and closes its own descriptor.
            // Closing it from here is what freed a number under a thread about to read it.
            runCatching { previousWakeWrite?.close() }
        }
        previousPump?.interrupt()
    }

    /** The write end of the running drain's wake pipe, and the previous one. */
    @Volatile
    private var drainWakeWrite: ParcelFileDescriptor? = null
    @Volatile
    private var previousWakeWrite: ParcelFileDescriptor? = null

    /** Guards the tunnel fields and the state they publish, against onDestroy. */
    private val stateLock = java.util.concurrent.locks.ReentrantLock()

    /** What the tunnel currently holds, so an unchanged answer costs nothing. */
    @Volatile
    private var appliedExcluded: Set<String> = emptySet()
    @Volatile
    private var appliedBlocked: Set<String> = emptySet()
    @Volatile
    private var appliedCutAll: Boolean = false

    /**
     * The installed-app set the running tunnel was built from.
     *
     * The tunnel is built from the packages that exist here, but the dedupe compared the
     * requested lists. An app the parent blocked and the child installed afterwards left
     * the config identical as far as the dedupe could see, so it was never rebuilt and the
     * new app had full internet.
     */
    @Volatile
    private var appliedInstalledEpoch: Int = -1

    /** The reason the running tunnel was built for. */
    @Volatile
    private var appliedReason: CutReason = CutReason.NONE

    /** Cached for a minute: a rebuild every few seconds must not re-list the phone. */
    private var installedCache: Set<String> = emptySet()
    private var installedAt = 0L

    /** Changes whenever the installed set is re-read and differs. */
    @Volatile
    private var installedEpoch: Int = 0

    /** Every package on this phone, or empty when the list cannot be read. */
    private fun installedPackages(force: Boolean = false): Set<String> {
        val now = System.currentTimeMillis()
        if (!force && installedCache.isNotEmpty() && now - installedAt < INSTALLED_TTL_MILLIS) {
            return installedCache
        }
        val fresh = runCatching {
            packageManager.getInstalledPackages(0).map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        if (fresh.isNotEmpty()) {
            // A different set is a different tunnel: bump the epoch so the dedupe lets the
            // rebuild through.
            if (installedCache.isNotEmpty() && fresh != installedCache) installedEpoch++
            installedCache = fresh
            installedAt = now
        }
        return fresh.ifEmpty { installedCache }
    }

    /** The active network's own DNS servers; empty when they cannot be read. */
    private fun systemDnsServers(): List<String> = runCatching {
        val connectivity = getSystemService(ConnectivityManager::class.java) ?: return emptyList()
        val network = connectivity.activeNetwork ?: return emptyList()
        // Once this tunnel is up, activeNetwork IS the tunnel: reading its DNS re-reads
        // whatever this service configured last, and every rebuild carried it forward.
        val capabilities = connectivity.getNetworkCapabilities(network)
        if (capabilities?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true) {
            return emptyList()
        }
        connectivity.getLinkProperties(network)?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.filter { it.isNotBlank() }
            .orEmpty()
    }.getOrDefault(emptyList())

    /**
     * Takes the tunnel down and stops the service.
     *
     * stopSelfResult, not stopSelf: if a newer start arrived while this one was working,
     * the stop is refused and the newer config still gets applied - which is why the caller
     * passes the id that built the running tunnel, not the newest one.
     *
     * The tunnel is closed here, because a service that stops without closing leaves an
     * interface that black-holes every captured app while the state says nothing is
     * running. The descriptor is closed once, in closeTunnel: the drain does not close it.
     */
    private fun deactivate(startId: Int = 0) {
        closeTunnel()
        if (startId != 0) stopSelfResult(startId) else stopSelf()
    }

    /**
     * Reads the tunnel and throws the packets away: everything in here is traffic we
     * decided not to allow. Dropping at this point is what makes the block immediate.
     */
    private fun drain(descriptor: ParcelFileDescriptor, wakeRead: ParcelFileDescriptor? = null) {
        val buffer = ByteArray(MTU)
        // No FileInputStream over this descriptor. A stream left open over a descriptor the
        // service owns gets closed by its finalizer, and by then the kernel may have handed
        // that fd number to another socket, so the drain would close something it never
        // opened. Os.read takes the fd directly and owns nothing.
        val polled = arrayOf(
            StructPollfd().apply {
                fd = descriptor.fileDescriptor
                events = OsConstants.POLLIN.toShort()
            },
            StructPollfd().apply {
                // A negative fd is ignored by poll, so a phone where the pipe could not be
                // made falls back to the timed poll.
                // The struct's fd is a FileDescriptor, not an Int, and poll treats a null
                // one as the negative fd that means "ignore this entry". That is also the
                // fallback when the pipe could not be made.
                fd = wakeRead?.fileDescriptor
                events = OsConstants.POLLIN.toShort()
            },
        )
        try {
            // The loop belongs to this descriptor: a rebuild hands the service a new one,
            // and this thread must stop rather than read the tunnel that replaced it.
            while (tun === descriptor) {
                // Waiting for readability with a timeout, not a bare read. read() on a tun
                // descriptor blocks until a packet arrives, and neither an interrupt nor a
                // close from another thread reliably wakes it, so a rebuild every five
                // seconds could leak a thread and a descriptor for the life of the process.
                // Polling returns at least twice a second, which is how this thread learns
                // it has been replaced.
                val ready = try {
                    // No timeout while there is a wake pipe: the pipe is the signal, so this
                    // thread sleeps until something actually happens.
                    Os.poll(polled, if (wakeRead == null) DRAIN_POLL_MILLIS else -1)
                } catch (_: Throwable) {
                    break
                }
                if (ready <= 0) continue
                // Woken by the pipe: the tunnel was replaced or closed.
                if (wakeRead != null && polled[1].revents.toInt() != 0) break
                // After the poll returns, this thread must still own the descriptor before
                // it reads: a rebuild or a close that landed meanwhile can have freed the
                // number, and reading it would eat another socket's bytes.
                if (tun !== descriptor) break
                val invalid = polled[0].revents.toInt() and
                    (OsConstants.POLLNVAL or OsConstants.POLLERR or OsConstants.POLLHUP)
                if (invalid != 0) break
                // The check and the read happen under the same lock the swap and the close
                // take, so the descriptor cannot be freed in between.
                // The check stays under the lock; the read does not. Holding it across a
                // blocking read let onDestroy wait on the main thread for as long as the
                // tunnel was idle. Safe now that this thread owns the descriptor and nothing
                // else closes it.
                if (stateLock.withLock { tun !== descriptor }) break
                val read = runCatching {
                    android.system.Os.read(descriptor.fileDescriptor, buffer, 0, buffer.size)
                }.getOrDefault(-1)
                // A closed tunnel returns -1 for ever: stop instead of spinning.
                if (read <= 0) break
            }
        } catch (_: IOException) {
            // Tunnel closed underneath us; a rebuild starts a new one.
        } finally {
            // This thread owns the descriptor it was given. It closes it here whether the
            // tunnel was replaced, revoked or the service is going away, so no other thread
            // ever closes a number the kernel may have handed to another socket.
            runCatching { descriptor.close() }
            runCatching { wakeRead?.close() }
            // However this loop ended - a poll error, a read of -1, anything thrown - the
            // state must stop claiming a live tunnel, or both dedupes refuse to rebuild an
            // identical config and the screens keep saying the cut is in force.
            var endedWhileOwning = false
            stateLock.withLock {
                if (tun === descriptor) {
                    endedWhileOwning = true
                    tun = null
                    // Close it here: otherwise the fd leaked and the interface stayed up
                    // dropping packets while the screen said protection was off.
                    runCatching { descriptor.close() }
                    appliedExcluded = emptySet()
                    appliedBlocked = emptySet()
                    appliedCutAll = false
                    vpnState.setActive(false)
                    vpnState.setCutReason(CutReason.NONE)
                    // Nothing is holding anything any more, so the controller must ask
                    // again rather than match an old report.
                    vpnState.setApplied(com.tarek.tekanet.data.repository.VpnState.Applied())
                }
            }
            // The tunnel this service was holding died on its own - a poll error, a closed
            // interface, a read of -1. The service used to keep running with its ongoing
            // notification over a dead tunnel, so the child read الحماية شغالة over no
            // protection at all, and nothing rebuilt it until the next check.
            // The latest start id, not 0: a drain that ends on its own while a newer start
            // has been accepted must not stop the service outright, or the config the
            // controller recorded as applied never reaches the tunnel.
            if (endedWhileOwning && !destroyed) deactivate(tunnelStartId)
        }
        // The stream is deliberately not closed here. The descriptor is owned by the
        // service and closed once, in closeTunnel; closing it from both places could close
        // an unrelated descriptor that had already reused the number.
    }

    /** Whether this phone is on Wi-Fi right now, for the system-start path. */
    private fun onWifiNow(): Boolean = runCatching {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        manager.getNetworkCapabilities(network)
            ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    /** Returns false when the platform refused the foreground start. */
    private fun startForegroundNotification(label: String): Boolean {
        val notification = NotificationCompat.Builder(this, Notifications.CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(label.ifBlank { getString(R.string.vpn_notification_text) })
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            // Every other notice in this app opens it; this one did nothing when tapped.
            .setContentIntent(
                android.app.PendingIntent.getActivity(
                    this,
                    0,
                    android.content.Intent(this, com.tarek.tekanet.MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                        android.app.PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        // Guarded: a background restart on Android 12+ can throw here, and the sticky flag
        // restarted the service straight into the same throw. A service that cannot show its
        // notice has to stop, not crash.
        return runCatching {
            androidx.core.app.ServiceCompat.startForeground(
                this,
                Notifications.MONITORING_NOTIFICATION_ID + 1,
                notification,
                type,
            )
        }.onFailure {
            runCatching { closeTunnel() }
            stopSelf()
        }.isSuccess
    }

    private fun closeTunnel() {
        // The same lock the apply takes: a descriptor must never be installed into a
        // service that has already closed its tunnel.
        stateLock.withLock { closeTunnelLocked() }
    }

    private fun closeTunnelLocked() {
        val hadPump = pump != null
        pump?.interrupt()
        pump = null
        // Cleared before anything closes, so the drain's own loop sees it has been replaced
        // and stops instead of reading a closed tunnel. The drain closes the descriptor
        // itself; this closes it only when no drain was ever running for it.
        val open = tun
        tun = null
        if (!hadPump) runCatching { open?.close() }
        // The drain is waiting on the pipe: closing the write end wakes it, and it stops.
        runCatching { drainWakeWrite?.close() }
        drainWakeWrite = null
        runCatching { previousWakeWrite?.close() }
        previousWakeWrite = null
        appliedExcluded = emptySet()
        appliedBlocked = emptySet()
        appliedCutAll = false
        // The service closes tunnels by itself - a block with no installed app, onDestroy, a
        // failed establish - and nothing told the decision that asked for it. Left alone, the
        // report showed active=true over a closed tunnel, which is exactly the answer a
        // phone in the field cannot give.
        vpnState.decision.value?.let { last ->
            val marked = last.reason.endsWith("+STOP") || last.reason.endsWith("+SERVICE_STOP")
            if (last.active) {
                vpnState.setDecision(
                    last.copy(
                        atMillis = System.currentTimeMillis(),
                        reason = if (marked) last.reason else last.reason + "+SERVICE_STOP",
                        active = false,
                        cutAll = false,
                        restricted = false,
                        blocked = 0,
                        excluded = 0,
                    ),
                )
            }
        }
        vpnState.setActive(false)
        // No tunnel, no cut. The reason used to survive the tunnel, so "النت مقطوع" sat
        // over an open connection.
        vpnState.setCutReason(CutReason.NONE)
        // Nothing is holding anything: the controller must ask again rather than match a
        // report from a tunnel that no longer exists.
        vpnState.setApplied(com.tarek.tekanet.data.repository.VpnState.Applied())
    }

    override fun onRevoke() {
        // First line: an apply already past its destroyed check could otherwise establish a
        // new tunnel on a service that no longer owns the VPN, and the second check inside
        // the lock reads the same flag.
        destroyed = true
        // Another VPN took over, or the user revoked us: tell the app, do not crash.
        closeTunnel()
        // Tell the parent now, not at the next periodic check. Its own scope: the
        // service's scope is cancelled by the stopSelf below.
        CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                val session = sessionRepository.current()
                alertRepository.report(
                    familyId = session.familyId.orEmpty(),
                    deviceId = session.deviceId,
                    deviceName = session.deviceLabel,
                    kind = com.tarek.tekanet.data.model.AlertKind.VPN_STOPPED,
                    detail = "revoked",
                )
            }
        }
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        networkCallback?.let { callback ->
            runCatching {
                getSystemService(android.net.ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
        // Nothing may establish after this point: an apply in flight would hand a dead
        // service a tunnel and a drain thread that outlive it.
        destroyed = true
        scope.cancel()
        worker.shutdown()
        closeTunnel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: SavingModeVpnService? = null

        /**
         * Starts sent and not delivered yet. Stopping the service in that gap crashes the
         * app: the system expects startForeground() for every startForegroundService().
         */
        private val pendingStarts = java.util.concurrent.atomic.AtomicInteger()

        fun start(context: Context, intent: Intent): Boolean {
            pendingStarts.incrementAndGet()
            val sent = runCatching {
                androidx.core.content.ContextCompat.startForegroundService(context, intent)
            }.isSuccess
            if (!sent) pendingStarts.decrementAndGet()
            return sent
        }

        /** Stops the service; with a start still on its way, the stop is queued behind it. */
        fun stop(context: Context) {
            if (pendingStarts.get() > 0 &&
                start(context, startIntent(context, emptySet(), emptySet(), ""))
            ) {
                return
            }
            stopRunning()
            runCatching { context.stopService(Intent(context, SavingModeVpnService::class.java)) }
        }

        /**
         * Android keeps an established VpnService bound, so stopService alone never closes
         * the tunnel. It is closed here, on the apply thread, after any rebuild already queued.
         */
        fun stopRunning() {
            val service = instance ?: return
            val startId = service.lastStartId
            service.scope.launch {
                service.closeTunnel()
                if (startId != 0) service.stopSelfResult(startId) else service.stopSelf()
            }
        }

        const val ACTION_START = "com.tarek.tekanet.vpn.START"
        const val EXTRA_EXCLUDED = "excluded"
        const val EXTRA_BLOCKED = "blocked"
        const val EXTRA_CUT_ALL = "cutAll"
        const val EXTRA_LABEL = "label"
        const val EXTRA_REASON = "reason"

        private const val MTU = 1500

        /** How long the drain waits for a packet before it checks whether it still owns the tunnel. */
        private const val DRAIN_POLL_MILLIS = 500
        private const val INSTALLED_TTL_MILLIS = 60_000L
        private const val LOCAL_ADDRESS = "10.111.222.1"
        private const val LOCAL_ADDRESS_V6 = "fd00:2:fd00:2:fd00:2:fd00:2"

        fun startIntent(
            context: Context,
            excluded: Set<String>,
            blocked: Set<String>,
            label: String,
            cutAll: Boolean = false,
            reason: CutReason = CutReason.NONE,
        ): Intent = Intent(context, SavingModeVpnService::class.java).apply {
            action = ACTION_START
            putStringArrayListExtra(EXTRA_EXCLUDED, ArrayList(excluded))
            putStringArrayListExtra(EXTRA_BLOCKED, ArrayList(blocked))
            putExtra(EXTRA_CUT_ALL, cutAll)
            putExtra(EXTRA_LABEL, label)
            putExtra(EXTRA_REASON, reason.name)
        }

        fun isPrepared(context: Context): Boolean = VpnService.prepare(context) == null
    }
}
