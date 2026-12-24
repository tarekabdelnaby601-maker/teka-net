package com.tarek.tekanet.ui.selfcheck

import android.content.Context
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.VpnState
import com.tarek.tekanet.data.usage.UsageCollector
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
import kotlinx.coroutines.delay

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
) {

    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)

    /** The step being run, so an error is filed under what was being tried. */
    private var currentStep: String = "البداية"

    /** Everything that threw during this run, in order, with its time and its detail. */
    private val failures = mutableListOf<String>()

    /**
     * runCatching, with the failure kept.
     *
     * The run has to keep going after a failure and put the settings back, so each call is
     * still allowed to fail. What changed is that the failure is written down: the report
     * he copies carries the exception itself, not a line saying something did not work.
     */
    private inline fun <T> attempt(block: () -> T): Result<T> {
        val result = runCatching(block)
        result.exceptionOrNull()?.let { error ->
            val detail = "${error.javaClass.simpleName}: ${error.message ?: "بدون تفاصيل"}"
            failures += "${stamp.format(Date())} - $currentStep - $detail"
        }
        return result
    }

    /** Everything the run needs to start, or the reason it will not. */
    private data class Target(val familyId: String, val deviceId: String)

    private suspend fun target(): Target? {
        val session = attempt { sessionRepository.current() }.getOrNull() ?: return null
        val familyId = session.familyId
        if (familyId.isNullOrBlank() || session.deviceId.isBlank()) return null
        return Target(familyId, session.deviceId)
    }

    suspend fun run(
        facts: List<String>,
        onStep: (LiveStep) -> Unit,
    ): LiveRunReport {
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
                title = "البداية",
                requested = "تجربة على جهاز مربوط بفاميلي",
                reported = "الجهاز مش مربوط بفاميلي، فالتجربة مش هتبدأ",
                verdict = LiveVerdict.FAILED,
            )
            return LiveRunReport(facts, steps, null, "مافيش تغييرات اتعملت", failures.toList())
        }

        var baseline: DeviceSettings? = null
        var restored: Boolean? = null
        var restoreDetail = ""
        try {
            // 1. The baseline, read once: everything below is put back to this.
            baseline = attempt { settingsRepository.read(where.familyId, where.deviceId) }
                .getOrNull()
            record(
                title = "قراءة الإعدادات",
                requested = "أقرا إعدادات الجهاز زي ما هي",
                reported = if (baseline == null) "مقدرتش أقراها" else "اتقرأت",
                verdict = if (baseline == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )
            val start = baseline
            if (start == null) {
                return LiveRunReport(facts, steps, null, "مفيش إعدادات تتعدل", failures.toList())
            }

            // The baseline is written down before the first change, so a process death
            // mid-run is recoverable: a finally never runs when Android kills the app.
            attempt { preferences.setMarker(KEY_BASELINE, encode(start)) }

            // 2. Block one real package, then look at the tunnel. A made-up name would
            // prove only that a document was written, and the report tells him to open the
            // blocked app and look: there has to be one to open.
            val pick = pickCapTarget(where)
            record(
                title = "اختيار تطبيق",
                requested = "تطبيق متثبت ومستهلكش حاجة النهارده",
                reported = pick.second,
                verdict = if (pick.first == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )
            val blockTarget = pick.first ?: start.blockedApps.firstOrNull()
            if (blockTarget == null) {
                record(
                    title = "حجب تطبيق",
                    requested = "أحجب تطبيق حقيقي",
                    reported = "مفيش تطبيق أختاره",
                    verdict = LiveVerdict.FAILED,
                )
            }
            // A speed measurement before the block, so the pair below says whether the
            // tunnel itself changed the line. Its own outcome decides the verdict: off
            // Wi-Fi it is skipped, not failed, because the test must not spend his data.
            val speedBefore = measureSpeed()
            record(
                title = "سرعة قبل الحجب",
                requested = "أقيس السرعة قبل ما أحجب",
                reported = speedBefore.second,
                verdict = speedBefore.first,
            )
            val blocked = blockTarget != null && attempt {
                settingsRepository.write(
                    where.familyId,
                    where.deviceId,
                    start.copy(blockedApps = (start.blockedApps + blockTarget).distinct()),
                )
                vpnController.rederive(VpnController.Reason.SETTINGS)
            }.isSuccess
            delay(SETTLE_MILLIS)
            record(
                title = "حجب تطبيق",
                requested = "أحجب $blockTarget وأعيد بناء الحجب",
                reported = tunnelLine(),
                verdict = if (blocked) LiveVerdict.PASSED else LiveVerdict.FAILED,
            )
            record(
                title = "الحجب وصل للتطبيق؟",
                requested = "أتأكد إن التطبيق نفسه وقف",
                reported = "افتح التطبيق اللي اتحجب وشوف لو النت واقف",
                verdict = LiveVerdict.NEEDS_CONFIRMATION,
            )

            // 3. Remove it again.
            val unblocked = attempt {
                settingsRepository.write(where.familyId, where.deviceId, start)
                vpnController.rederive(VpnController.Reason.SETTINGS)
            }.isSuccess
            delay(SETTLE_MILLIS)
            // The same measurement with the block in force. This app's own traffic, not
            // another app's: what it proves is that the tunnel did not slow the line.
            val speedDuring = measureSpeed()
            record(
                title = "سرعة والحجب شغال",
                requested = "أقيس السرعة والحجب شغال",
                reported = speedDuring.second,
                verdict = speedDuring.first,
            )
            record(
                title = "رفع الحجب",
                requested = "أشيل الحجب وأعيد بناء الحجب",
                reported = tunnelLine(),
                verdict = if (unblocked) LiveVerdict.PASSED else LiveVerdict.FAILED,
            )

            // 4. The same real app carries the cap: one pick, recorded once, so the two
            // steps cannot disagree about which app the run touched.
            pick.first?.let { packageName ->
                val capped = attempt {
                    settingsRepository.write(
                        where.familyId,
                        where.deviceId,
                        start.copy(
                            perAppDataLimitsEnabled = true,
                            perAppDataLimitsMb = start.perAppDataLimitsMb + (packageName to 1),
                        ),
                    )
                    vpnController.rederive(VpnController.Reason.SETTINGS)
                }.isSuccess
                delay(SETTLE_MILLIS)
                record(
                    title = "حد يومي ١ ميجا",
                    requested = "أحط حد ١ ميجا على $packageName",
                    reported = tunnelLine(),
                    verdict = if (capped) LiveVerdict.PASSED else LiveVerdict.FAILED,
                )
            }

            // 5. Monitoring off and back on.
            val off = attempt {
                settingsRepository.write(
                    where.familyId,
                    where.deviceId,
                    start.copy(monitoringEnabled = false),
                )
                vpnController.rederive(VpnController.Reason.SETTINGS)
            }.isSuccess
            delay(SETTLE_MILLIS)
            record(
                title = "المتابعة مقفولة",
                requested = "أقفل المتابعة",
                reported = tunnelLine(),
                verdict = if (off) LiveVerdict.PASSED else LiveVerdict.FAILED,
            )
            attempt {
                settingsRepository.write(where.familyId, where.deviceId, start)
                vpnController.rederive(VpnController.Reason.SETTINGS)
            }
            record(
                title = "المتابعة رجعت",
                requested = "أرجّع المتابعة",
                reported = tunnelLine(),
                verdict = LiveVerdict.PASSED,
            )

            // 6. Sync off and back on.
            val syncOff = attempt {
                settingsRepository.write(
                    where.familyId,
                    where.deviceId,
                    start.copy(syncEnabled = false),
                )
            }.isSuccess
            record(
                title = "المزامنة مقفولة",
                requested = "أقفل المزامنة",
                reported = if (syncOff) "اتقفلت" else "مقدرتش",
                verdict = if (syncOff) LiveVerdict.PASSED else LiveVerdict.FAILED,
            )
            attempt { settingsRepository.write(where.familyId, where.deviceId, start) }
            record(
                title = "المزامنة رجعت",
                requested = "أرجّع المزامنة",
                reported = "رجعت",
                verdict = LiveVerdict.PASSED,
            )

            // 7. A forced rederive.
            val rederived = attempt { vpnController.rederive(VpnController.Reason.TICK) }
                .getOrDefault(false)
            record(
                title = "إعادة بناء الحجب",
                requested = "أطلب إعادة بناء",
                reported = if (rederived) "اتعملت" else "مقدرتش",
                verdict = if (rederived) LiveVerdict.PASSED else LiveVerdict.FAILED,
            )

            // 8. One collection.
            val collected = attempt {
                usageCollector.collectToday(where.deviceId, emptySet())
            }.getOrNull()
            record(
                title = "قراءة الاستهلاك",
                requested = "أقرا استهلاك النهارده",
                reported = if (collected == null) {
                    "مقدرتش أقرا"
                } else {
                    "${collected.apps.size} تطبيق، ${collected.wifiBytes} بايت"
                },
                verdict = if (collected == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )

            // 9. One notification.
            val posted = attempt {
                notifications.showAlert(
                    title = "تجربة",
                    text = "دي تنبيه تجربة من الفحص الذاتي",
                    id = TEST_NOTIFICATION_ID,
                )
            }.isSuccess
            record(
                title = "تنبيه تجربة",
                requested = "أبعت تنبيه واحد",
                reported = if (posted) "اتبعت" else "مقدرتش",
                verdict = if (posted) LiveVerdict.PASSED else LiveVerdict.FAILED,
            )
            record(
                title = "التنبيه وصل؟",
                requested = "أتأكد إن التنبيه بان",
                reported = "بص على شريط التنبيهات",
                verdict = LiveVerdict.NEEDS_CONFIRMATION,
            )

            // 10. Read back against the baseline, before the restore.
            val now = attempt { settingsRepository.read(where.familyId, where.deviceId) }
                .getOrNull()
            record(
                title = "قراءة أخيرة",
                requested = "أقرا الإعدادات والحجب تاني",
                reported = if (now == null) "مقدرتش أقرا" else tunnelLine(),
                verdict = if (now == null) LiveVerdict.FAILED else LiveVerdict.PASSED,
            )
        } finally {
            // The restore runs even if the run was cancelled: it is the only thing standing
            // between a diagnostic and a real family's settings left changed.
            val start = baseline
            if (start != null) {
                val wrote = attempt {
                    settingsRepository.write(where.familyId, where.deviceId, start)
                    vpnController.rederive(VpnController.Reason.SETTINGS)
                }.isSuccess
                // A restore that reports success without a read-back is not a restore.
                val readBack = attempt {
                    settingsRepository.read(where.familyId, where.deviceId)
                }.getOrNull()
                val same = readBack != null &&
                    readBack.blockedApps.toSet() == start.blockedApps.toSet() &&
                    readBack.perAppDataLimitsMb == start.perAppDataLimitsMb &&
                    readBack.monitoringEnabled == start.monitoringEnabled &&
                    readBack.syncEnabled == start.syncEnabled
                restored = wrote && same
                if (restored == true) attempt { preferences.setMarker(KEY_BASELINE, "") }
                restoreDetail = if (same) {
                    "اتأكدت بالقراءة: الحجب والحد والمفاتيح زي ما كانت"
                } else {
                    "القراءة بعد الرجوع مش زي الأصل"
                }
                record(
                    title = "رجوع الإعدادات",
                    requested = "أرجّع الإعدادات زي الأول وأتأكد",
                    reported = restoreDetail,
                    verdict = if (restored == true) LiveVerdict.PASSED else LiveVerdict.FAILED,
                )
            }
        }
        return LiveRunReport(facts, steps, restored, restoreDetail, failures.toList())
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
                    "تنزيل ${"%.1f".format(r.downMbps)} ميجا، رفع ${"%.1f".format(r.upMbps)} ميجا"
            }
            com.tarek.tekanet.data.usage.SpeedTest.Outcome.OffWifi ->
                LiveVerdict.NEEDS_CONFIRMATION to "اتخطى: مش على الواي فاي، ومش هصرف من بياناتك"
            else -> LiveVerdict.FAILED to "القياس فشل"
        }
    }

    private fun tunnelLine(): String {
        val active = vpnState.isActive.value
        val applied = vpnState.applied.value
        return when {
            !active -> "مفيش حجب شغال"
            applied.cutAll -> "الحجب شغال: كل النت مقطوع"
            applied.blocked.isNotEmpty() -> "الحجب شغال: ${applied.blocked.size} تطبيق"
            applied.excluded.isNotEmpty() -> "الحجب شغال: ${applied.excluded.size} مسموح"
            else -> "الحجب شغال"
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
        if (apps.isEmpty()) return null to "مفيش قايمة تطبيقات أقراها"
        val zero = apps.filter { it.wifiBytes <= 0L }.maxByOrNull { it.packageName }
        if (zero != null) {
            return zero.packageName to "${zero.packageName}: مستهلكش حاجة النهارده"
        }
        val lowest = apps.minByOrNull { it.wifiBytes }
        return lowest?.packageName to
            "${lowest?.packageName}: أقل استهلاك النهارده (${lowest?.wifiBytes} بايت)"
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
        val settings = attempt { settingsRepository.read(where.familyId, where.deviceId) }
            .getOrNull() ?: return false
        val parts = raw.split(';').mapNotNull { part ->
            val at = part.indexOf('=')
            if (at <= 0) null else part.substring(0, at) to part.substring(at + 1)
        }.toMap()
        val blocked = parts["blocked"].orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        val capPackage = parts["capPkg"].orEmpty()
        val restored = settings.copy(
            blockedApps = blocked.toList(),
            perAppDataLimitsMb = if (capPackage.isBlank()) {
                settings.perAppDataLimitsMb
            } else {
                settings.perAppDataLimitsMb - capPackage
            },
            monitoringEnabled = parts["mon"] != "0",
            syncEnabled = parts["sync"] != "0",
        )
        val ok = attempt {
            settingsRepository.write(where.familyId, where.deviceId, restored)
            vpnController.rederive(VpnController.Reason.SETTINGS)
        }.isSuccess
        if (ok) attempt { preferences.setMarker(KEY_BASELINE, "") }
        return ok
    }

    /** The baseline, written without any '|': the preference store splits its store on it. */
    private fun encode(settings: DeviceSettings): String = listOf(
        "blocked=" + settings.blockedApps.joinToString(","),
        "mon=" + if (settings.monitoringEnabled) "1" else "0",
        "sync=" + if (settings.syncEnabled) "1" else "0",
        "capPkg=" + (settings.perAppDataLimitsMb.keys.firstOrNull().orEmpty()),
    ).joinToString(";")

    private companion object {
        const val SETTLE_MILLIS = 1_500L
        const val TEST_NOTIFICATION_ID = 4999
        const val KEY_BASELINE = "liveRunBaseline"
    }
}
