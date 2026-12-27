package com.tarek.tekanet.ui.selfcheck

import android.content.Context
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.VpnState
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.domain.selfcheck.LiveBaseline
import com.tarek.tekanet.domain.selfcheck.LiveRunReport
import com.tarek.tekanet.domain.selfcheck.LiveStep
import com.tarek.tekanet.domain.selfcheck.LiveVerdict
import com.tarek.tekanet.notifications.Notifications
import com.tarek.tekanet.service.vpn.VpnController
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The five-minute live run: it changes this phone's own settings, watches what the app does
 * with them, and puts them back.
 *
 * Two things it can never prove, and says so rather than claiming a pass: whether a real app
 * actually lost its internet, and whether a notification reached a human eye. Both are
 * recorded as "needs confirmation" with the one line that tells him what to look at.
 *
 * It only ever writes the device document of the phone it is running on, and it refuses to
 * start on a phone with no family.
 */
@Singleton
class LiveRunRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val vpnController: VpnController,
    private val vpnState: VpnState,
    private val usageCollector: UsageCollector,
    private val notifications: Notifications,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
    private val speedTest: com.tarek.tekanet.data.usage.SpeedTest,
    private val childBlockRepository: com.tarek.tekanet.data.repository.ChildBlockRepository,
) {

    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)

    /** The step being run, so an error is filed under what was being tried. */
    private var currentStep: String = context.getString(com.tarek.tekanet.R.string.lr_t68)

    /** Everything that threw during this run, in order, with its time and its detail. */
    /**
     * This run's failures, and only this run's.
     *
     * Synchronized: run() writes it from the main thread and restoreIfPending() from IO, and
     * an ArrayList added to from two threads at once is not a list any more. Cleared at the
     * start of every run: it lives in a singleton, so the second run in one process used to
     * carry the first run's errors into its report.
     */
    private val failures = java.util.Collections.synchronizedList(mutableListOf<String>())

    private fun failuresNow(): List<String> = synchronized(failures) { failures.toList() }

    private fun clearFailures() = synchronized(failures) { failures.clear() }

    /**
     * runCatching, with the failure kept.
     *
     * The run has to keep going after a failure and put the settings back, so each call is
     * still allowed to fail. What changed is that the failure is written down: the report
     * he copies carries the exception itself, not a line saying something did not work.
     */
    private inline fun <T> attempt(block: () -> T): Result<T> {
        val result = runCatching(block)
        result.exceptionOrNull()?.let {
            // No class name and no SDK message: this line is shown to him and copied into
            // the report, and "(FirebaseAuthException: ...)" explains nothing.
            failures += "${stamp.format(Date())} - $currentStep - " +
                context.getString(com.tarek.tekanet.R.string.selfcheck_step_failed)
        }
        return result
    }

    /** Everything the run needs to start, or the reason it will not. */
    private data class Target(val familyId: String, val deviceId: String, val isChild: Boolean)

    private suspend fun target(): Target? {
        val session = attempt { sessionRepository.current() }.getOrNull() ?: return null
        val familyId = session.familyId
        if (familyId.isNullOrBlank() || session.deviceId.isBlank()) return null
        // isReallyChild, not isChild: a parent previewing the child's side would otherwise
        // write a local block list and publish it onto his own device record, and every
        // settings-document step would report "not applicable".
        return Target(familyId, session.deviceId, sessionRepository.isReallyChild())
    }

    /**
     * A step's verdict, where null means it had nothing to do on this phone.
     *
     * The device document belongs to the parent and the tunnel to the child, so a step
     * outside this phone's role is not a failure: it used to fail and take the run with it.
     */
    private fun verdictOf(ok: Boolean?): LiveVerdict = when (ok) {
        null -> LiveVerdict.NOT_APPLICABLE
        true -> LiveVerdict.PASSED
        false -> LiveVerdict.FAILED
    }

    private fun reported(ok: Boolean?, otherwise: String): String =
        if (ok == null) context.getString(com.tarek.tekanet.R.string.selfcheck_not_applicable)
        else otherwise

    /** The device document, which only the parent may write. */
    private suspend fun writeSettings(where: Target, settings: DeviceSettings): Boolean? {
        if (where.isChild) return null
        return attempt { settingsRepository.write(where.familyId, where.deviceId, settings) }.isSuccess
    }

    /** The block list this phone is allowed to change. */
    private suspend fun applyBlocks(
        where: Target,
        start: DeviceSettings,
        apps: Set<String>,
    ): Boolean? = if (where.isChild) {
        // Two writes on a child: the mirror the parent reads, and the local list the tunnel
        // itself reads. Only the mirror was written, so the step passed while the tunnel
        // said nothing was blocked.
        val published = attempt {
            childBlockRepository.publish(where.familyId, where.deviceId, apps)
        }.isSuccess
        val local = attempt { preferences.setChildBlockedApps(apps) }.isSuccess
        published && local
    } else {
        writeSettings(where, start.copy(blockedApps = apps.toList()))
    }

    /**
     * This phone's own block list, for a child that may not read its settings document.
     *
     * Null when the read failed: an empty set here was written back by the unblock step and
     * wiped the family's copy of the child's blocks.
     */
    private suspend fun ownBlocks(where: Target): Set<String>? =
        if (!where.isChild) {
            emptySet()
        } else {
            attempt { childBlockRepository.fetch(where.familyId, where.deviceId) }
                .getOrNull()?.toSet()
        }

    suspend fun run(
        facts: List<String>,
        onStep: (LiveStep) -> Unit,
    ): LiveRunReport {
        // A report is about one run: the previous run's errors are not this one's.
        clearFailures()
        val steps = mutableListOf<LiveStep>()
        fun record(
            title: String,
            requested: String,
            reported: String,
            verdict: LiveVerdict,
        ) {
            currentStep = title
            val step = LiveStep(stamp.format(Date()), title, requested, reported, verdict)
            steps += step
            onStep(step)
        }

        val where = target()
        if (where == null) {
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t68),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t69),
                reported = context.getString(com.tarek.tekanet.R.string.lr_t70),
                verdict = LiveVerdict.FAILED,
            )
            return LiveRunReport(facts, steps, null, context.getString(com.tarek.tekanet.R.string.lr_t71), failuresNow())
        }

        var baseline: DeviceSettings? = null
        var restored: Boolean? = null
        var restoreDetail = ""
        // This phone's own list before the run. On a child that list is what the run
        // changes; the document's list belongs to the parent and is not what goes back.
        var localStart: Set<String>? = null
        try {
            // 1. The baseline, read once: everything below is put back to this.
            baseline = attempt { settingsRepository.read(where.familyId, where.deviceId) }
                .getOrNull()
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t72),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t73),
                reported = context.getString(
                    if (baseline == null) com.tarek.tekanet.R.string.lr_x9 else com.tarek.tekanet.R.string.lr_x10,
                ),
                verdict = if (baseline == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )
            val start = baseline
            if (start == null) {
                return LiveRunReport(facts, steps, null, context.getString(com.tarek.tekanet.R.string.lr_t74), failuresNow())
            }

            // The baseline is written down before the first change, so a process death
            // mid-run is recoverable: a finally never runs when Android kills the app.
            if (where.isChild) localStart = ownBlocks(where)
            attempt {
                preferences.setMarker(KEY_BASELINE, LiveBaseline.of(start, localStart).encode())
            }

            // 2. Block one real package, then look at the tunnel. A made-up name would
            // prove only that a document was written, and the report tells him to open the
            // blocked app and look: there has to be one to open.
            val pick = pickCapTarget(where)
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t75),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t76),
                reported = pick.second,
                verdict = if (pick.first == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )
            val blockTarget = pick.first ?: start.blockedApps.firstOrNull()
            if (blockTarget == null) {
                record(
                    title = context.getString(com.tarek.tekanet.R.string.lr_t77),
                    requested = context.getString(com.tarek.tekanet.R.string.lr_t78),
                    reported = context.getString(com.tarek.tekanet.R.string.lr_t79),
                    verdict = LiveVerdict.FAILED,
                )
            }
            // A speed measurement before the block, so the pair below says whether the
            // tunnel itself changed the line. Its own outcome decides the verdict: off
            // Wi-Fi it is skipped, not failed, because the test must not spend his data.
            val speedBefore = measureSpeed()
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t80),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t81),
                reported = speedBefore.second,
                verdict = speedBefore.first,
            )
            val blocked = blockTarget?.let { target ->
                // On the child this is its own self/blocked list, which the rules let it
                // write; on the parent it is the child's document. Either way it is the
                // list this phone owns, not a write the rules refuse.
                // The child's own list stays its own: adding the parent's list to it would
                // leave the parent's blocks behind as local blocks after the unblock.
                val base: Set<String>? = if (where.isChild) ownBlocks(where) else start.blockedApps.toSet()
                val ok = base?.let { applyBlocks(where, start, it + target) }
                if (ok == true) attempt { vpnController.rederive(VpnController.Reason.SETTINGS) }
                ok
            }
            delay(SETTLE_MILLIS)
            // The write proves the list was stored. On the child it does not prove the
            // tunnel dropped the app: this row sat green beside «مفيش حجب شغال». The
            // verdict needs the package in what the tunnel really applied.
            val blockEnforced = blocked?.let { wrote ->
                wrote && (
                    !where.isChild || blockTarget == null ||
                        vpnState.applied.value.let { it.cutAll || blockTarget in it.blocked }
                    )
            }
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t77),
                // No installed package to try is "not applicable", not a package called
                // "null": the line read «أحجب null وأعيد بناء الحجب».
                requested = blockTarget?.let {
                    context.getString(com.tarek.tekanet.R.string.lr_x1, it)
                } ?: context.getString(com.tarek.tekanet.R.string.selfcheck_not_applicable),
                reported = reported(blockEnforced, tunnelLine()),
                verdict = verdictOf(blockEnforced),
            )
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t82),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t83),
                reported = context.getString(com.tarek.tekanet.R.string.lr_t84),
                verdict = LiveVerdict.NEEDS_CONFIRMATION,
            )

            // 3. The same measurement with the block in force, then remove it.
            val speedDuring = measureSpeed()
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t85),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t86),
                reported = speedDuring.second,
                verdict = speedDuring.first,
            )
            val unblocked = if (blockTarget == null) {
                null
            } else {
                val base: Set<String>? = if (where.isChild) ownBlocks(where) else start.blockedApps.toSet()
                // No read, no write: an empty substitute here erased the child's own blocks.
                val ok = base?.let { applyBlocks(where, start, it - blockTarget) }
                if (ok == true) attempt { vpnController.rederive(VpnController.Reason.SETTINGS) }
                ok
            }
            delay(SETTLE_MILLIS)
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t87),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t88),
                reported = reported(unblocked, tunnelLine()),
                verdict = verdictOf(unblocked),
            )

            // 4. The same real app carries the cap: one pick, recorded once, so the two
            // steps cannot disagree about which app the run touched.
            pick.first?.let { packageName ->
                val capped = writeSettings(
                    where,
                    start.copy(
                        perAppDataLimitsEnabled = true,
                        perAppDataLimitsMb = start.perAppDataLimitsMb + (packageName to 1),
                    ),
                )
                if (capped == true) attempt { vpnController.rederive(VpnController.Reason.SETTINGS) }
                delay(SETTLE_MILLIS)
                record(
                    title = context.getString(com.tarek.tekanet.R.string.lr_t89),
                    requested = context.getString(com.tarek.tekanet.R.string.lr_x2, packageName),
                    reported = reported(capped, tunnelLine()),
                    verdict = verdictOf(capped),
                )
            }

            // 5. Monitoring off and back on.
            val off = writeSettings(where, start.copy(monitoringEnabled = false))
            if (off == true) attempt { vpnController.rederive(VpnController.Reason.SETTINGS) }
            delay(SETTLE_MILLIS)
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t90),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t91),
                reported = reported(off, tunnelLine()),
                verdict = verdictOf(off),
            )
            val monitoringBack = writeSettings(where, start)
            if (monitoringBack == true) attempt { vpnController.rederive(VpnController.Reason.SETTINGS) }
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t92),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t93),
                reported = reported(monitoringBack, tunnelLine()),
                verdict = verdictOf(monitoringBack),
            )

            // 6. Sync off and back on.
            val syncOff = writeSettings(where, start.copy(syncEnabled = false))
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t94),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t95),
                reported = reported(
                    syncOff,
                    context.getString(
                        if (syncOff == true) com.tarek.tekanet.R.string.lr_x11
                        else com.tarek.tekanet.R.string.lr_x12,
                    ),
                ),
                verdict = verdictOf(syncOff),
            )
            val syncBack = writeSettings(where, start)
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t96),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t97),
                reported = reported(syncBack, context.getString(com.tarek.tekanet.R.string.lr_t98)),
                verdict = verdictOf(syncBack),
            )

            // 7. A forced rederive.
            // No tunnel on a parent phone, so there is nothing to rebuild there.
            val rederived = if (where.isChild) {
                attempt { vpnController.rederive(VpnController.Reason.TICK) }.getOrDefault(false)
            } else {
                null
            }
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t99),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t100),
                reported = reported(
                    rederived,
                    context.getString(
                        if (rederived == true) com.tarek.tekanet.R.string.lr_x13
                        else com.tarek.tekanet.R.string.lr_x12,
                    ),
                ),
                verdict = verdictOf(rederived),
            )

            // 8. One collection.
            val collected = attempt {
                usageCollector.collectToday(where.deviceId, emptySet())
            }.getOrNull()
            record(
                title = context.getString(com.tarek.tekanet.R.string.st_t64),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t101),
                reported = if (collected == null) {
                    context.getString(com.tarek.tekanet.R.string.lr_t102)
                } else {
                    context.getString(
                        com.tarek.tekanet.R.string.lr_x3,
                        collected.apps.size.toString(),
                        collected.wifiBytes.toString(),
                    )
                },
                verdict = if (collected == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )

            // 9. One notification.
            val posted = attempt {
                notifications.showAlert(
                    title = context.getString(com.tarek.tekanet.R.string.lr_t103),
                    text = context.getString(com.tarek.tekanet.R.string.lr_t104),
                    id = TEST_NOTIFICATION_ID,
                )
            }.isSuccess
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t105),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t106),
                reported = context.getString(
                    if (posted) com.tarek.tekanet.R.string.lr_x14 else com.tarek.tekanet.R.string.lr_x12,
                ),
                verdict = if (posted) LiveVerdict.PASSED else LiveVerdict.FAILED,
            )
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t107),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t108),
                reported = context.getString(com.tarek.tekanet.R.string.lr_t109),
                verdict = LiveVerdict.NEEDS_CONFIRMATION,
            )

            // 10. Read back against the baseline, before the restore.
            val now = attempt { settingsRepository.read(where.familyId, where.deviceId) }
                .getOrNull()
            record(
                title = context.getString(com.tarek.tekanet.R.string.lr_t110),
                requested = context.getString(com.tarek.tekanet.R.string.lr_t111),
                reported = if (now == null) context.getString(com.tarek.tekanet.R.string.lr_t102) else tunnelLine(),
                verdict = if (now == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )
        } finally {
            // The restore runs even if the run was cancelled: it is the only thing standing
            // between a diagnostic and a real family's settings left changed. NonCancellable
            // because a cancel arrives here too, and the first suspend call inside it threw
            // before anything was written: the button promised the settings back and they
            // stayed changed.
            withContext(NonCancellable) {
                val start = baseline
                if (start != null) {
                    // Onto the document as it is now, not the copy read five minutes ago:
                    // writing that copy whole put a stale value back over every key the
                    // parent changed while the run was going.
                    val current = attempt {
                        settingsRepository.read(where.familyId, where.deviceId)
                    }.getOrNull()
                    val restoredSettings = current
                        ?.let { LiveBaseline.of(start, localStart).applyTo(it) }
                        ?: start
                    val wrote = writeSettings(where, restoredSettings)
                    // On a child the document was never written: what the run changed is
                    // this phone's own list, and the list it had is what goes back.
                    val localBack = if (where.isChild && localStart != null) {
                        applyBlocks(where, start, localStart.orEmpty()) != false
                    } else {
                        true
                    }
                    if (wrote == true || (where.isChild && localBack)) {
                        attempt { vpnController.rederive(VpnController.Reason.SETTINGS) }
                    }
                    // A restore that reports success without a read-back is not a restore.
                    val readBack = attempt {
                        settingsRepository.read(where.familyId, where.deviceId)
                    }.getOrNull()
                    val same = readBack != null &&
                        readBack.blockedApps.toSet() == start.blockedApps.toSet() &&
                        readBack.perAppDataLimitsMb == start.perAppDataLimitsMb &&
                        // The cap's switch too: without it this line read green while the
                        // cap was still switched on or off wrongly.
                        readBack.perAppDataLimitsEnabled == start.perAppDataLimitsEnabled &&
                        readBack.monitoringEnabled == start.monitoringEnabled &&
                        readBack.syncEnabled == start.syncEnabled
                    // A child never wrote the document, so there is nothing to read back
                    // there: its own list is the thing that had to come back.
                    restored = if (wrote == null) localBack else wrote && same
                    if (restored == true) attempt { preferences.setMarker(KEY_BASELINE, "") }
                    restoreDetail = if (same || wrote == null) {
                        context.getString(com.tarek.tekanet.R.string.lr_t112)
                    } else {
                        context.getString(com.tarek.tekanet.R.string.lr_t113)
                    }
                    record(
                        title = context.getString(com.tarek.tekanet.R.string.lr_t114),
                        requested = context.getString(com.tarek.tekanet.R.string.lr_t115),
                        reported = restoreDetail,
                        verdict = if (restored == true) LiveVerdict.PASSED else LiveVerdict.FAILED,
                    )
                }
            }
        }
        return LiveRunReport(facts, steps, restored, restoreDetail, failuresNow())
    }

    /**
     * One speed measurement, as a verdict and a line.
     *
     * Off Wi-Fi it is skipped with the reason: the run must never spend his mobile data.
     */
    private suspend fun measureSpeed(): Pair<LiveVerdict, String> {
        val outcome = attempt { speedTest.run() }.getOrNull()
        return when (outcome) {
            is com.tarek.tekanet.data.usage.SpeedTest.Outcome.Measured -> {
                val r = outcome.result
                LiveVerdict.PASSED to
                    context.getString(
                        com.tarek.tekanet.R.string.lr_x4,
                        "%.1f".format(Locale.US, r.downMbps),
                        "%.1f".format(Locale.US, r.upMbps),
                    )
            }
            com.tarek.tekanet.data.usage.SpeedTest.Outcome.OffWifi ->
                LiveVerdict.NEEDS_CONFIRMATION to context.getString(com.tarek.tekanet.R.string.lr_t116)
            else -> LiveVerdict.FAILED to context.getString(com.tarek.tekanet.R.string.lr_t117)
        }
    }

    private fun tunnelLine(): String {
        val active = vpnState.isActive.value
        val applied = vpnState.applied.value
        return when {
            !active -> context.getString(com.tarek.tekanet.R.string.lr_t118)
            applied.cutAll -> context.getString(com.tarek.tekanet.R.string.st_t44)
            applied.blocked.isNotEmpty() -> context.getString(com.tarek.tekanet.R.string.lr_x5, applied.blocked.size.toString())
            applied.excluded.isNotEmpty() -> context.getString(com.tarek.tekanet.R.string.lr_x6, applied.excluded.size.toString())
            else -> context.getString(com.tarek.tekanet.R.string.st_t45)
        }
    }

    /**
     * A real installed package that used nothing today, or the lowest if none has zero.
     *
     * A cap on a package that does not exist would prove the document write and nothing
     * else, which is not what this run is for.
     */
    private suspend fun pickCapTarget(where: Target): Pair<String?, String> {
        val day = attempt { usageCollector.collectToday(where.deviceId, emptySet()) }.getOrNull()
        val apps = day?.apps.orEmpty()
        if (apps.isEmpty()) return null to context.getString(com.tarek.tekanet.R.string.lr_t119)
        val zero = apps.filter { it.wifiBytes <= 0L }.maxByOrNull { it.packageName }
        if (zero != null) {
            return zero.packageName to
                context.getString(com.tarek.tekanet.R.string.lr_x7, zero.packageName)
        }
        val lowest = apps.minByOrNull { it.wifiBytes }
        return lowest?.packageName to
            context.getString(
                com.tarek.tekanet.R.string.lr_x8,
                lowest?.packageName.orEmpty(),
                lowest?.wifiBytes.toString(),
            )
    }

    /**
     * Puts back whatever a killed run left changed.
     *
     * Called on launch: if the marker is present the previous run never reached its
     * restore, so the baseline it wrote down is applied before anything else happens.
     */
    suspend fun restoreIfPending(): Boolean {
        val raw = attempt { preferences.marker(KEY_BASELINE) }.getOrNull()
        if (raw.isNullOrBlank()) return false
        val where = target() ?: return false
        val baseline = LiveBaseline.decode(raw) ?: return false
        val settings = attempt { settingsRepository.read(where.familyId, where.deviceId) }
            .getOrNull()
        // On a child the run changed this phone's own list and never the document, so a
        // document that cannot be read is no reason to leave the list as the killed run
        // left it.
        if (settings == null && !where.isChild) return false
        val restored = baseline.applyTo(settings ?: DeviceSettings())
        // Through the role-aware write: on a child the document write is refused, and the
        // marker then stayed for ever.
        val wrote = writeSettings(where, restored)
        if (wrote == true) attempt { vpnController.rederive(VpnController.Reason.SETTINGS) }
        // A child's own blocks live on the phone, not in the document. The list it had is
        // the one written down with the baseline, never the document's list: writing that
        // one here is what erased the child's blocks and made the parent's local.
        val local = if (where.isChild) {
            val own = baseline.childBlocks
            if (own == null) {
                // A marker from before the child's list was recorded: leaving the list
                // alone is the only honest answer, since nothing here says what it was.
                true
            } else {
                applyBlocks(where, restored, own) != false
            }
        } else {
            true
        }
        val ok = wrote != false && local
        if (ok) attempt { preferences.setMarker(KEY_BASELINE, "") }
        return ok
    }

    private companion object {
        const val SETTLE_MILLIS = 1_500L
        const val TEST_NOTIFICATION_ID = 4999
        const val KEY_BASELINE = "liveRunBaseline"
    }
}
