package com.tarek.tekanet.service.vpn

import com.tarek.tekanet.domain.watchesBackground
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.util.Log
import com.tarek.tekanet.R
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.data.repository.CutReason
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.VpnState
import com.tarek.tekanet.data.usage.UsageCollector
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "VpnController"

/**
 * The one owner of what the tunnel should be.
 *
 * Everything that used to hold its own copy of the tunnel's inputs now says one thing
 * instead: "something changed, work it out again" ([rederive]). The inputs themselves are
 * read from where they live and cannot be lost:
 *
 *  - the settings, from the cache on this phone (what the last settings document said);
 *  - the month's data, from the phone's own counter;
 *  - the child's own blocks, from preferences;
 *  - today's per-app limit blocks, from preferences (written by the check that found them).
 *
 * Nothing here is memory in a way that can lose a rule: every input above is read from
 * where it is stored on each re-derivation, so a process that dies and comes back cannot
 * forget a block.
 *
 * Two rules make the rest of the findings impossible rather than unlikely:
 *  1. Every change goes through [mutex], so a stop and an apply cannot interleave and a
 *     Wi-Fi flap cannot leave the tunnel on one config while this class believes another.
 *  2. What was last applied is written only after the service accepted the work, and the
 *     cut reason is published by the service after it really established the tunnel, not
 *     by this class before it asked.
 */
@Singleton
class VpnController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vpnState: VpnState,
    private val usageCollector: UsageCollector,
    private val usageRepository: com.tarek.tekanet.data.repository.UsageRepository,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val preferences: AppPreferences,
    private val catalog: com.tarek.tekanet.data.usage.AppCatalog,
) {

    /** Why a re-derivation was asked for. It decides the notification's words only. */
    enum class Reason { SETTINGS, CHILD_BLOCKS, TICK, NETWORK, COMMAND, BOOT, FOREGROUND }

    /**
     * What one derivation decided.
     *
     * One boolean used to carry three answers, and the system-start path read every false
     * as "close the tunnel and stop": a boot-time rebuild that raced a MonitoringService
     * rederive was superseded, answered false, and tore down the tunnel that had just come
     * up. Now only NOTHING stops anything.
     */
    enum class Outcome {
        /** A tunnel is up exactly as asked, or was just asked for. */
        APPLIED,

        /** Nothing to enforce: the service may close and stop. */
        NOTHING,

        /** Could not decide - unknown foreground, unreadable settings, or shutting down.
         *  Whatever is running is left alone rather than guessed away. */
        UNKNOWN,
    }

    private val mutex = Mutex()

    /** A stop is in flight: nothing may start a tunnel until the next derive asks again. */
    @Volatile
    private var stopping = false

    @Volatile
    private var lastExcluded: Set<String> = emptySet()
    @Volatile
    private var lastBlocked: Set<String> = emptySet()
    @Volatile
    private var lastCutAll: Boolean = false
    @Volatile
    private var lastReason: CutReason = CutReason.NONE

    /** The last local block sets that were read successfully, kept for a failed read. */
    @Volatile
    private var lastLocalBlocks: Set<String> = emptySet()
    @Volatile
    private var lastLimitBlocks: Set<String> = emptySet()

    /**
     * The last app seen in front.
     *
     * Foreground-only mode is built around this, and the usage API returns nothing for a
     * window in which nothing changed. Treating that empty answer as "no app in front"
     * tore the tunnel down and let everything through, so the last real answer is kept.
     */
    @Volatile
    private var lastForeground: String? = null

    /** When that sample was taken. An old one is not "the app in front" any more. */
    private var lastForegroundAt: Long = 0L

    fun isPrepared(): Boolean = VpnService.prepare(context) == null

    fun consentIntent(): Intent? = VpnService.prepare(context)

    /**
     * One entry point for every caller. Serialized from the first line to the last.
     *
     * Returns true when a tunnel was asked for (or is already up as asked). The system-
     * started path needs that answer: it must not decide from the live tunnel state, which
     * is published only after establish(), long after this call returns.
     *
     * [settings] is the document the caller is acting on, when it has one. The settings
     * listener used to hand over only "something changed", so the derive could read the
     * cache before the listener's own cache write landed and apply the previous document,
     * with the dedupe then matching that stale answer for as long as the next change took.
     */
    /** Incremented per request; a request older than the last one applied is dropped. */
    private val requestCounter = java.util.concurrent.atomic.AtomicLong()

    @Volatile
    private var lastAppliedRequest = 0L

    suspend fun rederive(
        reason: Reason,
        settings: DeviceSettings? = null,
        /** A foreground sample the caller already took, so it is not taken twice. */
        foreground: String? = null,
        /** The screen is off: there is no app in front, which is not an unknown sample. */
        nothingInFront: Boolean = false,
    ): Boolean {
        val ticket = requestCounter.incrementAndGet()
        return mutex.withLock {
            // The mutex orders execution, not arrival: two settings snapshots could take
            // it in reverse order, the older document applied last, and the dedupe then
            // held that stale config until something else changed.
            // A request carrying a settings document is never dropped: that document is
            // the only copy this derivation would have had, and its cache write can land
            // after the newer ticket has already run.
            // A document-bearing request is never dropped: the ticket orders execution, not
            // arrival, so a tick can take a higher one while a settings snapshot is queued,
            // and dropping it lost the parent's block or unblock for up to a sync interval.
            // Only a request with no document of its own can be superseded this way.
            if (ticket < lastAppliedRequest && settings == null) return@withLock false
            lastAppliedRequest = ticket
            // nothingInFront used to stop here: it fell back to false on the way down, so
            // the screen-off call rebuilt the same "the app that was in front" config and
            // that app kept the internet all night.
            applyUnderLock(reason, settings, foreground, nothingInFront) == Outcome.APPLIED
        }
    }

    /**
     * Asks for a re-derivation from a screen, without tying it to that screen's life.
     *
     * The three child screens ran the rederive in viewModelScope, so leaving the screen
     * cancelled it: the block was stored and shown but never reached the tunnel until the
     * next check.
     */
    fun rederiveSoon(reason: Reason) {
        appScope.launch { runCatching { rederive(reason) } }
    }

    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )

    private suspend fun applyUnderLock(
        reason: Reason,
        settings: DeviceSettings?,
        foreground: String? = null,
        nothingInFront: Boolean = false,
    ): Outcome =
        // Every caller is a screen or a tick; none of them should pay for a usage query,
        // a DataStore read and a startService on the main thread.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // A removed or reset phone has no family, and nothing must rebuild its tunnel:
            // the stop used to be a volatile flag the next derive cleared, while appScope
            // and the child screens kept deriving, so an apply launched just before
            // onDestroy recreated the tunnel and a removed child kept enforcing cached
            // rules for ever.
            val sessionRead = runCatching { sessionRepository.current() }
            // A read that threw is not "this phone is not a child": treating it as one tore
            // the tunnel down and lifted every block the parent had set.
            if (sessionRead.isFailure) {
                publishDecision(reason, null, null, "+NO_SESSION", tunnelUp = vpnState.isActive.value)
                return@withContext Outcome.UNKNOWN
            }
            val session = sessionRead.getOrNull()
            if (session == null || session.familyId.isNullOrBlank() ||
                !sessionRepository.isReallyChild()
            ) {
                stopAndConfirm()
                return@withContext Outcome.NOTHING
            }
            deriveAndApply(reason, settings, foreground, nothingInFront)
        }

    /** Stops the tunnel, in order with any apply that is running or queued. */
    suspend fun stop() = mutex.withLock {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { stopAndConfirm() }
    }

    /**
     * For a process that is already going away.
     *
     * There is nothing left to order against: the coroutine scope is cancelled before
     * this runs, so no apply can follow it.
     */
    fun requestStop() {
        // Set before the service is stopped, and read before anything is started: a derive
        // already past its last suspension point could otherwise start a tunnel under a
        // service that is going away.
        stopping = true
        // stopService, not startService: this runs from onDestroy, where a start is a
        // background service start that throws, and the throw left the tunnel alive with
        // nobody left to change it.
        SavingModeVpnService.stop(context)
    }

    /**
     * Something the tunnel was built from has changed under it.
     *
     * The controller's dedupe compares requests, and an app installed after a block was
     * written leaves the request identical: the intent was never sent again, so the child
     * installed the app the parent had blocked and it had full internet. Called from the
     * package-change receiver.
     */
    fun invalidateApplied() {
        lastExcluded = emptySet()
        lastBlocked = emptySet()
        lastCutAll = false
        lastReason = CutReason.NONE
        lastAppliedRequest = 0L
        // The dedupe reads what the service reports, so that is what has to be dropped.
        vpnState.idleBlocked = null
        vpnState.setApplied(VpnState.Applied())
    }

    /** The always-on path: the system started the service and it asks what to build. */
    suspend fun rebuildFromStoredState(): Outcome = mutex.withLock {
        // Through applyUnderLock, not straight into the derive: the boot path skipped the
        // isChild and family checks, so a phone that used to be a child and is now the
        // parent, with the app set as always-on VPN, built a tunnel from its own document.
        applyUnderLock(Reason.BOOT, null)
    }

    private suspend fun deriveAndApply(
        reason: Reason,
        handed: DeviceSettings? = null,
        foreground: String? = null,
        nothingInFront: Boolean = false,
    ): Outcome {
        // Released here, at the top of the one path that starts anything. The barrier is
        // set by requestStop() when the monitoring service is destroyed, and the service is
        // stopped and restarted inside the same process (the worker, boot, the scheduler).
        // Left set, every later derive returned UNKNOWN and the tunnel could never start
        // again for the life of the process.
        stopping = false
        // The reason was threaded from every caller down to here and read by nothing, so a
        // tunnel that came up wrong said only that it had run. It names the trigger now.
        Log.d(TAG, "derive: $reason")
        val session = runCatching { sessionRepository.current() }.getOrNull()
            ?: run {
                publishDecision(reason, null, null, "+NO_SESSION", tunnelUp = vpnState.isActive.value)
                return Outcome.UNKNOWN
            }
        val deviceId = session.deviceId
        if (deviceId.isBlank()) {
            stopAndConfirm()
            return Outcome.NOTHING
        }
        val settings = handed
            ?: runCatching { settingsRepository.cachedOrNull(deviceId) }.getOrNull()
            // A failed read is not "every rule is off". Substituting an empty document
            // derived nothing to do, tore the tunnel down and recorded that as applied, so
            // a locked database silently lifted every block the parent had set. Unknown
            // keeps what the tunnel already holds, and says so in the report: the last
            // decision is not the last thing that happened.
            ?: run {
                publishDecision(reason, null, null, "+NO_SETTINGS", tunnelUp = vpnState.isActive.value)
                return Outcome.UNKNOWN
            }

        val environment = currentEnvironment(settings, foreground, nothingInFront)

        // Wi-Fi only, by the family's own rule, and tested FIRST. With this check after the
        // foreground-only one, an unknown foreground (screen off, or usage access gone)
        // returned early and left the tunnel running on mobile data, capturing and dropping
        // every app: WhatsApp, the bank, everything. Off Wi-Fi nothing may be enforced.
        // Away from home only the child's own blocks that asked for this connection hold.
        val awayBlocks: Set<String>? = if (VpnPolicy.mayEnforce(environment)) {
            null
        } else {
            val read = runCatching { preferences.childBlockedApps() }.getOrNull()
            read?.let { lastLocalBlocks = it }
            BlockNet.away(context, read ?: lastLocalBlocks)
        }
        if (awayBlocks != null && awayBlocks.isEmpty()) {
            publishDecision(reason, null, environment, "+OFF_WIFI")
            stopAndConfirm()
            return Outcome.NOTHING
        }

        // A spent quota is a device-wide decision and does not depend on the foreground
        // sample, so it is judged before the unknown-foreground rule.
        val quotaCuts = environment.quotaExhausted &&
            settings.wifiQuotaAction == QuotaAction.BLOCK_ALL
        // The device-wide cut is not a foreground question. Left behind the guard below, a
        // MANUAL cut with the screen off (or with usage access revoked) built no tunnel at
        // all and the child had the full internet while the hub said the Wi-Fi was cut.
        val manualCutNow = settings.cutMode == CutMode.MANUAL && settings.cutInternet
        // Foreground-only with an unknown foreground is not "nothing is allowed": it means
        // the sample failed, and cutting every app on a failed sample is how one quiet
        // minute took the whole phone offline. Leave the running tunnel as it is, and keep
        // the service up: after a reboot or a rejoin with the screen off there is no sample
        // yet, and stopping here left every blocked app online until the screen woke.
        // ...unless there is something to block. A block needs no front sample, and with
        // usage access revoked no sample ever comes: returning here left every blocked app
        // online for good.
        val anyBlocks = settings.blockedApps.isNotEmpty() ||
            runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet()).isNotEmpty() ||
            runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet()).isNotEmpty()
        if (awayBlocks == null && !nothingInFront && settings.foregroundOnly && environment.foregroundPackage == null &&
            !quotaCuts && !manualCutNow && !anyBlocks
        ) {
            // A stale or missing sample is what the screen-off state looks like, and the
            // config built from it is the one that kept the last app in front online. One
            // retry as nothing-in-front derives the whitelist-only config, which fails open
            // to the always-allowed list instead of cutting the phone.
            return deriveAndApply(reason, handed, foreground, nothingInFront = true)
        }

        // A failed read keeps the previous local set: an empty substitute dropped the
        // child's own blocks and the day's caps out of the tunnel and recorded it applied.
        val childRead = runCatching { preferences.childBlockedApps() }.getOrNull()
        val limitRead = runCatching { preferences.perAppBlockedApps() }.getOrNull()
        // Refreshed on every successful read, not only when a start is sent: a stale
        // fallback could put a block back that the child had removed.
        childRead?.let { lastLocalBlocks = it }
        limitRead?.let { lastLimitBlocks = it }
        val childBlocks = childRead ?: lastLocalBlocks
        // Switched off means lifted now, not at the next check.
        val limitBlocks = if (com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.APP_CAP)
        ) {
            limitRead ?: lastLimitBlocks
        } else {
            emptySet()
        }
        // At home a mobile-data-only block does not apply.
        val localBlocks = childBlocks.filter { BlockNet.get(context, it) != BlockNet.MOBILE }.toSet() +
            limitBlocks
        // One decision, from one place. The blocked set, the excluded set, whether this is
        // a device-wide cut and why: read together so the tunnel, the dedupe and the label
        // below cannot disagree about the same state.
        // The quota branch reads the counter itself: this used to read the cut reason the
        // tunnel had published, which is this very decision's output.
        // Background-only apps: blocked unless in front. An unknown front app blocks
        // nothing (fails open), except with the screen off, when nothing is in front.
        val front = environment.foregroundPackage
        val inBackground = if (settings.watchesBackground() &&
            (environment.nothingInFront || front != null)
        ) {
            settings.backgroundBlocked.filter { environment.nothingInFront || it != front }
        } else {
            emptyList()
        }
        val plan = if (awayBlocks != null) {
            VpnPlan(awayBlocks, emptySet(), cutAll = false, reason = CutReason.NONE)
        } else {
            VpnPolicy(
                settings.copy(blockedApps = (settings.blockedApps + inBackground).distinct()),
                localBlocks,
            ).plan(environment)
        }
        // Published before anything acts on it: the decision is what the report needs, and
        // every branch below can return early.
        publishDecision(reason, plan, environment)
        val blocked = plan.blocked
        val excluded = plan.excluded
        val cutAll = plan.cutAll
        val cutReason = plan.reason

        // Nothing is blocked, nothing is excluded and nothing is cut: the tunnel has to be
        // down. This is the state a block that was lifted ends in, and it is decided before
        // anything else so no later branch can keep a tunnel alive for an empty rule set.
        if (!plan.active) {
            stopAndConfirm()
            return Outcome.NOTHING
        }
        if (!isPrepared()) {
            // Consent is gone: tear down anything still running rather than leaving a
            // tunnel in place that we no longer control.
            stopAndConfirm()
            return Outcome.NOTHING
        }
        // Compared against what the service reports it really installed, not against what
        // this class last asked for: a config the service declined to apply used to count
        // as applied for ever, and one transient failure froze the previous cut.
        val appliedNow = vpnState.applied.value
        // The service escalates a whitelist whose every app is gone to a full cut, and
        // publishes that as what it installed. Recognised here as our own request: left out,
        // the two dedupes disagreed for ever and every derive rebuilt the tunnel from
        // scratch - a full package list, a new pipe and a new establish each time.
        val escalated = appliedNow.valid &&
            appliedNow.cutAll &&
            appliedNow.excluded.isEmpty() &&
            !cutAll &&
            excluded == appliedNow.fallbackFor &&
            appliedNow.blocked == blocked
        // Nothing installed to block: there is no tunnel to wait for.
        // "Applied" is what the tunnel has now, not what is still on its way to it: after a
        // quick block and unblock the old state looked applied and the newer start stood.
        val sameAsRequested = excluded == lastExcluded && blocked == lastBlocked && cutAll == lastCutAll
        if (sameAsRequested && !vpnState.isActive.value && !cutAll && excluded.isEmpty() &&
            blocked == vpnState.idleBlocked
        ) {
            return Outcome.APPLIED
        }
        if (sameAsRequested && appliedNow.valid &&
            vpnState.isActive.value &&
            (
                escalated ||
                    (excluded == appliedNow.excluded &&
                        blocked == appliedNow.blocked &&
                        cutAll == appliedNow.cutAll)
                )
        ) {
            if (cutReason != lastReason) {
                lastReason = cutReason
                vpnState.setCutReason(cutReason)
            }
            return Outcome.APPLIED
        }
        // The process is going away: a start here would resurrect a service nobody owns.
        if (stopping) return Outcome.UNKNOWN

        val intent = SavingModeVpnService.startIntent(
            context = context,
            excluded = excluded,
            blocked = blocked,
            label = labelFor(environment, excluded, blocked, cutAll, cutReason),
            cutAll = cutAll,
            reason = cutReason,
        )
        // startForegroundService, not startService: from a background context (the OS
        // killed the monitoring service, a package change re-derived) the plain call is
        // refused on Android 8+, and the refusal was swallowed as UNKNOWN - a block that
        // was written and never enforced. The service posts its notice in the first
        // moment of onStartCommand, so the platform's five seconds are never at risk.
        val started = SavingModeVpnService.start(context, intent)
        if (!started) {
            // Record nothing as applied, and leave the running tunnel alone: stopping it
            // opened the phone instead of keeping the last block, which is the opposite of
            // what a refused apply should do. The next derive tries again.
            return Outcome.UNKNOWN
        }
        // Written only after the work was accepted. Two concurrent applies could otherwise
        // leave the tunnel on one config while this class believed another, and the
        // dedupe would make that disagreement permanent.
        lastExcluded = excluded
        lastBlocked = blocked
        lastCutAll = cutAll
        lastReason = cutReason
        lastLocalBlocks = childBlocks
        lastLimitBlocks = limitBlocks
        return Outcome.APPLIED
    }

    private fun stopLocked() {
        // No memory check in front of the stop any more. It used to skip the stop when this
        // class's own record was empty, and that record is cleared by every settings
        // snapshot, every package change and every service restart: a tunnel that was
        // really running then outlived the rule that built it, and every later derive
        // skipped the stop the same way, so nothing ever tore it down. stopService on a
        // service that is not running costs nothing.
        lastExcluded = emptySet()
        lastBlocked = emptySet()
        lastCutAll = false
        lastReason = CutReason.NONE
        // Nothing is applied any more: a derive landing between this stop and onDestroy
        // used to match the old report and answer APPLIED, so the tunnel was not rebuilt
        // until the next tick.
        vpnState.setApplied(VpnState.Applied())
        // The inputs stay: losing Wi-Fi takes the tunnel down, and coming back must put the
        // same cut up again without waiting for the next check to remember it. The state
        // itself (active, reason) is the service's to publish: it is the only thing that
        // knows whether a tunnel really exists.
        // stopService, not a stop intent: an intent is a background service start, which
        // throws when it comes from a worker or from onDestroy, and the tunnel then stayed
        // up with the app believing it was down.
        SavingModeVpnService.stop(context)
    }

    /**
     * Stops, then asks the only thing that knows whether a tunnel exists.
     *
     * The service publishes the truth after it really closes, so its state is the answer and
     * not this class's memory of what it asked for. A stop that did not take is sent once
     * more, and a tunnel that still will not close is written to the log: a phone that keeps
     * dropping an app's packets after the block was lifted is the one failure the person
     * holding it cannot work around.
     */
    /**
     * Records what one derivation decided, and why.
     *
     * A plan of null is a derivation that stopped before any rule was judged (off Wi-Fi).
     */
    private fun publishDecision(
        reason: Reason,
        plan: VpnPlan?,
        environment: VpnEnvironment?,
        suffix: String = "",
        /** For a derivation that never reached a plan: whether a tunnel is up right now. */
        tunnelUp: Boolean? = null,
    ) {
        vpnState.setDecision(
            VpnState.Decision(
                atMillis = System.currentTimeMillis(),
                reason = reason.name + suffix,
                active = plan?.active ?: tunnelUp ?: false,
                cutAll = plan?.cutAll ?: false,
                restricted = plan?.restricted ?: false,
                blocked = plan?.blocked?.size ?: 0,
                excluded = plan?.excluded?.size ?: 0,
                foreground = environment?.foregroundPackage,
                quotaExhausted = environment?.quotaExhausted ?: false,
                nothingInFront = environment?.nothingInFront ?: false,
                onWifi = environment?.onWifi,
            ),
        )
    }

    private suspend fun stopAndConfirm() {
        stopLocked()
        // The last decision said a tunnel was wanted; this records that it was taken down,
        // so the report never shows a stale "active" from before the stop.
        // Only a decision that still claimed a tunnel is worth marking: a stopped decision
        // marked again is the "+STOP+STOP" that said nothing, and the counters are zeroed
        // with it so the line never reads "stopped, 2 blocked".
        vpnState.decision.value?.let { last ->
            if (last.active) {
                vpnState.setDecision(
                    last.copy(
                        atMillis = System.currentTimeMillis(),
                        reason = last.reason + "+STOP",
                        active = false,
                        cutAll = false,
                        restricted = false,
                        blocked = 0,
                        excluded = 0,
                    ),
                )
            }
        }
        if (!vpnState.isActive.value) return
        delay(600)
        if (vpnState.isActive.value) {
            stopLocked()
            delay(900)
            if (vpnState.isActive.value) Log.w(TAG, "stop did not close the tunnel")
        }
    }

    /** True when the parent chose a cut and the month's data is spent. */
    private fun monthKey(): String = com.tarek.tekanet.core.TrustedClock.monthKey()

    private suspend fun quotaSpent(settings: DeviceSettings, environment: VpnEnvironment): Boolean {
        if (!VpnPolicy.mayEnforce(environment)) return false
        // Manual mode: the device-wide switch is the only thing that cuts.
        if (settings.cutMode == CutMode.MANUAL) return false
        if (!settings.wifiQuotaEnabled || (settings.wifiQuotaMb <= 0 && settings.wifiDailyQuotaMb <= 0)) return false
        if (!com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.QUOTA)) return false
        if (settings.wifiQuotaAction != QuotaAction.BLOCK_ALL) return false
        val deviceId = runCatching { sessionRepository.current().deviceId }.getOrNull().orEmpty()
        // Null is "could not read", not zero: a cut must not be lifted on an unread month.
        // Unknown keeps whatever the tunnel is already doing rather than deciding blind.
        val monthBytes = runCatching { usageRepository.monthBytes(deviceId, monthKey()) }.getOrNull()
            // A month with no row yet is fresh, not spent: on the 1st the whole device was
            // cut again until the first row of the new month landed.
            ?: return if (runCatching {
                usageRepository.daysCoveredOrThrow(deviceId, monthKey()) == 0
            }.getOrDefault(false)) {
                false
            } else {
                // Otherwise unknown keeps the last decision this class made, rather than
                // answering "not spent": after a reboot with a spent quota and an
                // unreadable month, the cut was lifted.
                lastReason == CutReason.QUOTA
            }
        return com.tarek.tekanet.domain.DailyQuota.spent(
            settings,
            monthBytes,
            usageRepository.storedDayBytes(deviceId, com.tarek.tekanet.core.TrustedClock.dayKey()),
            usageRepository.storedDayBytes(deviceId, com.tarek.tekanet.domain.Dates.daysAgoKey(1)),
        )
    }

    /**
     * What the ongoing notification says.
     *
     * One specific app being held out is named, because a bare "an app is blocked" reads
     * as an app that is not really watching. A device-wide cut or a quota has no single
     * app to name, so it says what it is.
     */
    private fun labelFor(
        environment: VpnEnvironment,
        excludedNow: Set<String>,
        blockedNow: Set<String>,
        cutAll: Boolean,
        reason: CutReason,
    ): String = when {
        reason == CutReason.QUOTA -> context.getString(R.string.vpn_label_quota)
        reason == CutReason.PARENT -> context.getString(R.string.vpn_label_cut)
        cutAll -> context.getString(R.string.vpn_label_cut)
        // Blocking mode holds out everything that is not on the allowed list, so naming the
        // blocked apps described a different rule and left the notice blank.
        excludedNow.isNotEmpty() -> context.getString(R.string.vpn_label_allowlist)
        blockedNow.size == 1 -> context.getString(
            R.string.vpn_label_one_app,
            catalog.label(blockedNow.first()),
        )
        blockedNow.size > 1 -> context.resources.getQuantityString(
            R.plurals.vpn_label_apps,
            blockedNow.size,
            blockedNow.size.toString(),
        )
        else -> ""
    }

    private suspend fun currentEnvironment(
        settings: DeviceSettings,
        handed: String? = null,
        /** The screen is off: no app is in front, which is not an unknown sample. */
        nothingInFront: Boolean = false,
    ): VpnEnvironment {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity?.activeNetwork
        val capabilities = network?.let { connectivity.getNetworkCapabilities(it) }
        // The caller's own sample first: the foreground loop takes one every five seconds
        // and this used to take a second, so foreground-only mode ran two six-hour usage
        // scans on the same beat.
        // The switch decides, not the stored field: a sample taken for a mode that is off
        // is a usage scan every five seconds for nothing.
        val sampled = handed ?: if (settings.watchesBackground() || (settings.foregroundOnly &&
            com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.FOREGROUND_ONLY))
        ) {
            runCatching { usageCollector.foregroundPackage() }.getOrNull()
        } else {
            null
        }
        if (!sampled.isNullOrBlank()) {
            lastForeground = sampled
            lastForegroundAt = System.currentTimeMillis()
        }
        runCatching { HomeNetwork.sample(context) }
        val base = VpnEnvironment(
            // Another Wi-Fi than the home one counts as no Wi-Fi: nothing is enforced there.
            onWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                HomeNetwork.applies(context, settings.homeSsid),
            // A stale sample is unknown, and unknown fails open, as the policy promises:
            // keeping it for ever meant one sample decided the cut for the whole process,
            // and with usage access gone every other app stayed offline.
            foregroundPackage = sampled?.takeIf { it.isNotBlank() }
                ?: lastForeground?.takeIf {
                    System.currentTimeMillis() - lastForegroundAt <= FOREGROUND_MAX_AGE_MILLIS
                },
            quotaExhausted = false,
            nowMillis = System.currentTimeMillis(),
            nothingInFront = nothingInFront,
        )
        return base.copy(quotaExhausted = quotaSpent(settings, base))
    }

    private companion object {
        /** 1000, like Android's own data screen and the operator: 1 جيجا = 1000 ميجا. */
        const val MB = 1_000_000L

        /** Past this, the last app seen in front is history, not the front app. */
        const val FOREGROUND_MAX_AGE_MILLIS = 60_000L
    }
}
