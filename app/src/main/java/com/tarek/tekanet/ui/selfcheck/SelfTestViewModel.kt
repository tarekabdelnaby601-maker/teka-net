package com.tarek.tekanet.ui.selfcheck

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.VpnState
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.domain.enforcedBlocks
import com.tarek.tekanet.domain.selfcheck.SelfCheckGroup
import com.tarek.tekanet.domain.selfcheck.SelfCheckReport
import com.tarek.tekanet.domain.selfcheck.SelfCheckRow
import com.tarek.tekanet.domain.selfcheck.SelfCheckState
import com.tarek.tekanet.domain.selfcheck.SettingRow
import com.tarek.tekanet.domain.selfcheck.SettingTarget
import com.tarek.tekanet.widget.UsageWidgetProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * The self test: one button, every part of the app checked in order, each row green or red.
 *
 * Built for someone who cannot run a manual test - a parent at work, a child who will not
 * follow steps. Every check is bounded and every check is allowed to fail: a red row never
 * stops the run, and nothing here can crash the screen.
 */
@HiltViewModel
class SelfTestViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionRepository: SessionRepository,
    private val auth: AuthRepository,
    private val familyRepository: FamilyRepository,
    private val settingsRepository: SettingsRepository,
    private val usageCollector: UsageCollector,
    private val preferences: AppPreferences,
    private val pinRepository: com.tarek.tekanet.data.repository.PinRepository,
    private val permissions: DevicePermissions,
    private val vpnState: VpnState,
    private val liveRunner: LiveRunRunner,
    private val usageRepository: com.tarek.tekanet.data.repository.UsageRepository,
    private val catalog: com.tarek.tekanet.data.usage.AppCatalog,
    private val featureChecks: FeatureChecks,
    private val syncManager: com.tarek.tekanet.data.repository.SyncManager,
) : ViewModel() {


    private val _rows = MutableStateFlow<List<SelfCheckRow>>(emptyList())
    val rows: StateFlow<List<SelfCheckRow>> = _rows.asStateFlow()

    private val _facts = MutableStateFlow<List<String>>(emptyList())
    val facts: StateFlow<List<String>> = _facts.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _settings = MutableStateFlow<List<SettingRow>>(emptyList())

    /** The general settings card: every setting in the app and its value now. */
    val settings: StateFlow<List<SettingRow>> = _settings.asStateFlow()

    init {
        // A run killed by the system never reaches its finally: the baseline it wrote down
        // is applied here, before anything else, on the next launch.
        viewModelScope.launch {
            runCatching { liveRunner.restoreIfPending() }
            // Filled on open, not only after a run: the card is the app's state, and it is
            // worth reading before anything has been checked.
            _settings.value = buildSettings()
        }
    }

    private val _report = MutableStateFlow<String?>(null)

    /** The text the copy button puts on the clipboard, once a run has finished. */
    val report: StateFlow<String?> = _report.asStateFlow()

    /** Each check gets its own budget: one that hangs must not hold the screen. */
    private val budget = 8_000L

    // ---- the guided run -------------------------------------------------------------

    /** One step of the guided run: what to do, and what the phone can measure after it. */
    data class GuidedStep(
        val title: String,
        val instruction: String,
        /** The package whose bytes this step measures, when there is one. */
        val measure: String? = null,
        /** This step checks that a block was lifted, not that bytes moved. */
        val expectUnblocked: Boolean = false,
    )

    data class GuidedState(
        val steps: List<GuidedStep> = emptyList(),
        val index: Int = 0,
        /** Between "start" and the first answer the panel waits for him, and says so. */
        val waiting: Boolean = false,
        /** One line per answered step, in order. */
        val answers: List<String> = emptyList(),
        val finished: Boolean = false,
    ) {
        val current: GuidedStep? get() = steps.getOrNull(index)
        val answered: Int get() = answers.size
    }

    private val _guided = MutableStateFlow(GuidedState())
    val guided: StateFlow<GuidedState> = _guided.asStateFlow()

    /** What the measured package had used when the step began. */
    /** Null when the step before it could not be measured: no baseline is not zero. */
    private var guidedBaseline: Long? = null

    /**
     * Starts the guided run: the app names what to open and waits for his word.
     *
     * The automatic run changed settings and judged them by itself, which could never see
     * the two things that matter most - a real app losing its internet, and a notification
     * reaching a person. Here he does the thing, the phone measures what it can around it,
     * and every step is either confirmed by him or skipped by him. Nothing changes this
     * phone's settings, so there is nothing to put back.
     */
    fun startGuided() {
        viewModelScope.launch {
            val blocked = vpnState.applied.value.blocked.firstOrNull()
            val label = blocked?.let { runCatching { catalog.label(it) }.getOrDefault(it) }
            val steps = buildList {
                if (blocked != null && label != null) {
                    add(
                        GuidedStep(
                            title = context.getString(com.tarek.tekanet.R.string.st_t1),
                            instruction = context.getString(com.tarek.tekanet.R.string.st_x1, label),
                            measure = blocked,
                        ),
                    )
                }
                add(
                    GuidedStep(
                        title = context.getString(com.tarek.tekanet.R.string.st_t2),
                        instruction = context.getString(com.tarek.tekanet.R.string.st_t3),
                    ),
                )
                if (blocked != null && label != null) {
                    add(
                        GuidedStep(
                            title = context.getString(com.tarek.tekanet.R.string.st_t4),
                            instruction = context.getString(com.tarek.tekanet.R.string.st_x2, label),
                            measure = blocked,
                            expectUnblocked = true,
                        ),
                    )
                    add(
                        GuidedStep(
                            title = context.getString(com.tarek.tekanet.R.string.st_t5),
                            instruction = context.getString(com.tarek.tekanet.R.string.st_x3, label),
                            measure = blocked,
                        ),
                    )
                }
            }
            guidedBaseline = bytesNow(steps.firstOrNull()?.measure)
            _guided.value = GuidedState(steps = steps, waiting = true)
        }
    }

    /** He did the step: measure what the phone can see and move on. */
    fun guidedConfirm() {
        val state = _guided.value
        val step = state.current ?: return
        viewModelScope.launch {
            val line = runCatching { judge(step) }.getOrDefault(
                context.getString(com.tarek.tekanet.R.string.st_x4, step.title),
            )
            _guided.value = state.copy(
                answers = state.answers + line,
                index = state.index + 1,
                waiting = false,
            )
            advanceGuided()
        }
    }

    /** He skipped it: recorded as skipped, not as a pass. */
    fun guidedSkip() {
        val state = _guided.value
        val step = state.current ?: return
        _guided.value = state.copy(
            answers = state.answers + context.getString(com.tarek.tekanet.R.string.st_x5, step.title),
            index = state.index + 1,
            waiting = false,
        )
        viewModelScope.launch { advanceGuided() }
    }

    fun guidedClose() {
        _guided.value = GuidedState()
    }

    /** Moves to the next step, or closes the run when there is nothing after this one. */
    private suspend fun advanceGuided() {
        val state = _guided.value
        val next = state.steps.getOrNull(state.index) ?: run {
            _guided.value = state.copy(finished = true, waiting = false)
            return
        }
        // Collected before the baseline, not read from the stored row: the row is written
        // by a sync every fifteen minutes or by opening the child's screen, so opening the
        // blocked app and coming back inside the same minute moved the number by nothing.
        runCatching { syncManager.collectToday(fill = false) }
        guidedBaseline = bytesNow(next.measure)
        _guided.value = state.copy(waiting = true)
    }

    /**
     * Today's bytes for one package, or null when it could not be measured.
     *
     * Null, not zero: a failed read and a row that has not been written yet both used to
     * come back as 0, so a step that could not measure anything reported the app as stopped
     * - the one step that is supposed to prove the block works.
     */
    private suspend fun bytesNow(packageName: String?): Long? {
        if (packageName == null) return null
        return runCatching {
            val session = sessionRepository.current()
            usageRepository.observeCachedApps(session.deviceId, usageCollector.todayKey())
                .first()
                .firstOrNull { it.packageName == packageName }
                ?.wifiBytes
        }.getOrNull()
    }

    /**
     * What the step came out as.
     *
     * The two measurements that mean something: a blocked app that moved bytes was not
     * blocked, and an app that was given back and moved nothing was still cut. Everything
     * else is his word, recorded as his word rather than as a pass.
     */
    private suspend fun judge(step: GuidedStep): String {
        if (step.expectUnblocked) {
            val stillBlocked = runCatching { preferences.childBlockedApps() }
                .getOrDefault(emptySet())
                .contains(step.measure)
            val parentBlocked = runCatching { vpnState.applied.value.blocked }
                .getOrDefault(emptySet())
                .contains(step.measure)
            return if (stillBlocked || parentBlocked) {
                context.getString(com.tarek.tekanet.R.string.st_x6, step.title)
            } else {
                context.getString(com.tarek.tekanet.R.string.st_x7, step.title)
            }
        }
        val measure = step.measure
        if (measure == null) {
            return context.getString(com.tarek.tekanet.R.string.st_x8, step.title)
        }
        // The real counter, collected now: the stored row lags by up to a quarter of an
        // hour, so this step - the only one that proves the block works - always measured
        // zero and said «متوقف».
        runCatching { syncManager.collectToday(fill = false) }
        val now = bytesNow(measure)
        val base = guidedBaseline
        if (now == null || base == null) {
            return context.getString(com.tarek.tekanet.R.string.st_x_measure_failed, step.title)
        }
        val moved = now - base
        return if (moved > 0L) {
            context.getString(com.tarek.tekanet.R.string.st_x9, step.title, moved.toString())
        } else {
            context.getString(com.tarek.tekanet.R.string.st_x10, step.title)
        }
    }

    private val _liveSteps = MutableStateFlow<List<com.tarek.tekanet.domain.selfcheck.LiveStep>>(emptyList())
    val liveSteps: StateFlow<List<com.tarek.tekanet.domain.selfcheck.LiveStep>> =
        _liveSteps.asStateFlow()

    private val _liveReport = MutableStateFlow<String?>(null)

    /** The five-minute run's timeline, once it has finished. */
    val liveReport: StateFlow<String?> = _liveReport.asStateFlow()

    private val _liveRunning = MutableStateFlow(false)
    val liveRunning: StateFlow<Boolean> = _liveRunning.asStateFlow()

    private var liveJob: kotlinx.coroutines.Job? = null

    /**
     * The five-minute live run.
     *
     * It changes this phone's own settings and puts them back in the runner's finally, so a
     * cancel still restores. It refuses to start without a family, and it never touches any
     * device document except this phone's own.
     */
    fun runLive() {
        if (_liveRunning.value) return
        _liveRunning.value = true
        _liveReport.value = null
        _liveSteps.value = emptyList()
        liveJob = viewModelScope.launch {
            try {
                // Inside the coroutine: the facts read the preference store, whose reads
                // are suspend functions.
                _facts.value = buildFacts()
                val report = liveRunner.run(_facts.value) { step ->
                    _liveSteps.update { it + step }
                }
                _liveReport.value = report.toPlainText(context)
            } finally {
                _liveRunning.value = false
            }
        }
    }

    /** Stops the live run; its finally still restores the settings it changed. */
    fun cancelLive() {
        liveJob?.cancel()
    }

    fun run() {
        if (_running.value) return
        _running.value = true
        _report.value = null
        _rows.value = CHECKS.mapIndexed { index, check ->
            SelfCheckRow(id = index, title = context.getString(check.first), group = check.second)
        } + featureChecks.checks.mapIndexed { index, check ->
            SelfCheckRow(
                id = CHECKS.size + index,
                title = check.first,
                group = SelfCheckGroup.FEATURES,
            )
        }
        viewModelScope.launch {
            // Inside the coroutine, for the same reason as the live run's facts.
            _facts.value = buildFacts()
            _settings.value = buildSettings()
            // In order, one at a time, each depending only on what is above it.
            step(0) { Result(true, "") }
            step(1) { account() }
            step(2) { firestore() }
            step(3) { family() }
            step(4) { settingsDocument() }
            step(5) { vpnConsent() }
            step(6) { usageAccess() }
            step(7) { notifications() }
            step(8) { tunnel() }
            step(9) { Result(true, tunnelDecision()) }
            step(10) { collector() }
            step(11) { markers() }
            step(12) { pairingOrMint() }
            step(13) { widget() }
            featureChecks.checks.forEachIndexed { index, check ->
                step(CHECKS.size + index) {
                    val result = check.second()
                    Result(result.ok, result.detail, result.skipped)
                }
            }
            _settings.value = buildSettings()
            _report.value = SelfCheckReport(
                rows = _rows.value,
                facts = _facts.value,
                settings = _settings.value,
            ).toPlainText(context)
            _running.value = false
        }
    }

    /** Runs one check with its own timeout, and turns any throw into a red row. */
    private suspend fun step(index: Int, block: suspend () -> Result) {
        set(index, SelfCheckState.RUNNING, "")
        val result = try {
            withTimeout(budget) { block() }
        } catch (error: Throwable) {
            // A class name is not a sentence: the report is Arabic and "IOException" says
            // nothing to the person reading it.
            Result(false, context.getString(com.tarek.tekanet.R.string.selfcheck_step_failed))
        }
        val state = when {
            result.skipped -> SelfCheckState.SKIPPED
            result.ok -> SelfCheckState.PASSED
            else -> SelfCheckState.FAILED
        }
        set(index, state, result.detail)
    }

    private fun set(index: Int, state: SelfCheckState, detail: String) {
        _rows.update { rows ->
            rows.map { row ->
                if (row.id == index) row.copy(state = state, detail = detail) else row
            }
        }
    }

    private data class Result(
        val ok: Boolean,
        val detail: String,
        val skipped: Boolean = false,
    )

    /**
     * The tunnel's last decision, as its own row in the report.
     *
     * A phone with a tunnel up and no rule to explain it could only say "the tunnel is up".
     * This prints the inputs that produced it and the moment it was computed, so the next
     * report from the field answers the question instead of asking it again. When the
     * decision and the live flag disagree, the row says the decision is the older of the two
     * rather than printing two answers as if they were one.
     */
    private fun tunnelDecision(): String {
        val upNow = context.getString(
            if (vpnState.isActive.value) {
                com.tarek.tekanet.R.string.st_x_tunnel_up
            } else {
                com.tarek.tekanet.R.string.st_x_tunnel_down
            },
        )
        val decision = vpnState.decision.value
            ?: return context.getString(com.tarek.tekanet.R.string.st_x_tunnel_decision_none, upNow)
        val at = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date(decision.atMillis))
        val line = context.getString(
            com.tarek.tekanet.R.string.st_x_tunnel_decision,
            upNow,
            decision.active.toString(),
            decision.cutAll.toString(),
            decision.restricted.toString(),
            decision.blocked,
            decision.excluded,
            decision.foreground ?: "-",
            at,
            decision.reason,
            if (decision.quotaExhausted) "quota" else "-",
            if (decision.nothingInFront) "screenOff" else "-",
            decision.onWifi?.let { if (it) "wifi" else "mobile" } ?: "-",
            // The phone in the field took a platform update mid-test, and the app still
            // targets 34: the API level belongs next to the decision it may be deciding.
            android.os.Build.VERSION.SDK_INT,
        )
        return if (decision.active == vpnState.isActive.value) {
            line
        } else {
            line + " " + context.getString(com.tarek.tekanet.R.string.st_x_tunnel_decision_stale)
        }
    }

    private suspend fun buildFacts(): List<String> = try {
        listOf(
            context.getString(com.tarek.tekanet.R.string.st_x11, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString()),
            context.getString(com.tarek.tekanet.R.string.st_x12, android.os.Build.VERSION.RELEASE, android.os.Build.VERSION.SDK_INT.toString()),
            context.getString(com.tarek.tekanet.R.string.st_x13, android.os.Build.MANUFACTURER, android.os.Build.MODEL),
            context.getString(com.tarek.tekanet.R.string.st_x14, spaceLabel()),
            context.getString(com.tarek.tekanet.R.string.st_x15, installId()),
        )
    } catch (error: Throwable) {
        emptyList()
    }

    /**
     * The general settings card: every setting the app has, and what it is set to now.
     *
     * Read from where each one really lives rather than from this screen's own copies: the
     * point of the card is to answer "what is this phone set to" in one look, and a value
     * read from a screen's state would answer a different question.
     */
    private suspend fun buildSettings(): List<SettingRow> = try {
        val session = sessionRepository.current()
        val cached = runCatching { settingsRepository.cachedOrNull(session.deviceId) }.getOrNull()
        val settings = cached ?: com.tarek.tekanet.data.model.DeviceSettings()
        // The card is a reading of this phone's settings, so it says which of the three
        // states it is in. The cache holds defaults for a document with no settings, and
        // showing those said «المتابعة مفعّلة» and «مفيش حصة» about a phone nobody had read.
        val document = runCatching {
            settingsRepository.documentState(session.familyId.orEmpty(), session.deviceId)
        }.getOrNull()
        val known = document is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Settings ||
            document is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.NoSettings
        val placeholder = context.getString(
            if (known) {
                com.tarek.tekanet.R.string.st_x_settings_none
            } else {
                com.tarek.tekanet.R.string.st_x_settings_unread
            },
        )
        fun doc(value: String): String =
            if (document is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Settings) {
                value
            } else {
                placeholder
            }
        val childBlocks = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
        val limitBlocks = runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet())
        val notices = runCatching { preferences.dataNoticesEnabled() }.getOrDefault(true)
        val appLock = runCatching { pinRepository.hasAppLock() }.getOrDefault(false)
        val code = runCatching { pinRepository.hasPin() }.getOrDefault(false)
        // The switches that exist: the screen hides two, and a count of ten with nine rows
        // read as a feature he could not find.
        val offFeatures = com.tarek.tekanet.domain.features.FeatureFlags.switchable.filter {
            !com.tarek.tekanet.domain.features.FeatureFlags.isOn(settings, it)
        }
        fun onOff(value: Boolean): String = context.getString(
            if (value) com.tarek.tekanet.R.string.common_on else com.tarek.tekanet.R.string.common_off,
        )
        listOf(
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t6),
                value = auth.currentEmail ?: context.getString(com.tarek.tekanet.R.string.st_t7),
                target = SettingTarget.ACCOUNT,
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t8),
                value = onOff(appLock),
                target = SettingTarget.SETTINGS,
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t9),
                value = when {
                    session.isParent -> context.getString(com.tarek.tekanet.R.string.st_t10)
                    session.isChild -> context.getString(com.tarek.tekanet.R.string.st_t11)
                    else -> context.getString(com.tarek.tekanet.R.string.st_t12)
                },
                target = SettingTarget.SETTINGS,
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_x24),
                value = session.familyName
                    ?: context.getString(com.tarek.tekanet.R.string.st_x25),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_x26),
                value = context.getString(
                    if (code) com.tarek.tekanet.R.string.st_x27 else com.tarek.tekanet.R.string.st_x28,
                ),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t13),
                value = doc(
                    if (offFeatures.isEmpty()) {
                        context.getString(com.tarek.tekanet.R.string.st_t14)
                    } else {
                        context.getString(
                            com.tarek.tekanet.R.string.st_x16,
                            offFeatures.size.toString(),
                            com.tarek.tekanet.domain.features.FeatureFlags.switchable.size.toString(),
                        )
                    },
                ),
                target = SettingTarget.FEATURES,
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t15),
                value = doc(onOff(settings.monitoringEnabled)),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t16),
                value = doc(onOff(settings.syncEnabled)),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t17),
                value = doc(onOff(settings.foregroundOnly)),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t18),
                value = doc(
                    if (settings.wifiQuotaEnabled && settings.wifiQuotaMb > 0) {
                        context.getString(com.tarek.tekanet.R.string.st_x17, settings.wifiQuotaMb.toString())
                    } else if (settings.wifiQuotaEnabled && settings.wifiDailyQuotaMb > 0) {
                        context.getString(com.tarek.tekanet.R.string.st_daily_only, settings.wifiDailyQuotaMb.toString())
                    } else {
                        context.getString(com.tarek.tekanet.R.string.st_t19)
                    },
                ),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t20),
                value = doc(
                    if (settings.packageMb > 0) {
                        context.getString(com.tarek.tekanet.R.string.st_x17, settings.packageMb.toString())
                    } else {
                        context.getString(com.tarek.tekanet.R.string.st_x18)
                    },
                ),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t21),
                value = doc("${settings.blockedApps.size + childBlocks.size + limitBlocks.size}"),
            ),
            SettingRow(
                label = context.getString(com.tarek.tekanet.R.string.st_t22),
                value = onOff(notices),
            ),
        )
    } catch (error: Throwable) {
        emptyList()
    }

    /**
     * Which space this installation is in.
     *
     * Two builds on one phone - the main space and the second space - produce two reports
     * that otherwise look identical, and the data directory is the thing that differs.
     */
    private fun spaceLabel(): String = try {
        context.getString(
            if (context.filesDir.absolutePath.contains("/user/")) {
                com.tarek.tekanet.R.string.st_x31
            } else {
                com.tarek.tekanet.R.string.st_x32
            },
        )
    } catch (error: Throwable) {
        context.getString(com.tarek.tekanet.R.string.st_t23)
    }

    // Suspend: the preference store's reads are suspend functions, and a plain fun that
    // calls one does not compile. buildFacts() runs inside the run's coroutine.
    private suspend fun installId(): String = try {
        val existing = preferences.marker("installId")?.takeIf { it.isNotBlank() }
        if (existing != null) {
            existing
        } else {
            // Written on the first read, so every phone has one from its first self test
            // rather than reporting "مش متسجل" for ever.
            val fresh = java.util.UUID.randomUUID().toString().take(8)
            preferences.setMarker("installId", fresh)
            fresh
        }
    } catch (error: Throwable) {
        context.getString(com.tarek.tekanet.R.string.st_t24)
    }

    // ---- the checks ----------------------------------------------------------------

    private suspend fun account(): Result = try {
        // A child phone is anonymous by design and has no account card: this row was red on
        // every child phone for ever.
        if (sessionRepository.isReallyChild()) {
            Result(true, context.getString(com.tarek.tekanet.R.string.st_t25), skipped = true)
        } else {
            val uid = auth.currentUid
            val email = auth.currentEmail
        when {
                uid.isNullOrBlank() -> Result(false, context.getString(com.tarek.tekanet.R.string.st_t26))
                email.isNullOrBlank() -> Result(false, context.getString(com.tarek.tekanet.R.string.st_t27))
                else -> Result(true, email)
            }
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t28))
    }

    private suspend fun firestore(): Result = try {
        val familyId = sessionRepository.current().familyId
        if (familyId.isNullOrBlank()) {
            // Nothing to read yet: it says nothing about the app, so it is skipped, not red.
            Result(true, context.getString(com.tarek.tekanet.R.string.st_t29), skipped = true)
        } else if (sessionRepository.isReallyChild()) {
            // A child may read its own device document, not the family's list of devices:
            // the list rule is the parent's, so this row was red on every child phone.
            val own = runCatching {
                settingsRepository.documentState(familyId, sessionRepository.current().deviceId)
            }.getOrNull()
            when (own) {
                // No document yet, or a read that failed: this is the failure it looks like.
                null, is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Missing ->
                    Result(false, context.getString(com.tarek.tekanet.R.string.st_t30))
                // A document with no settings is a phone that paired and whose parent has
                // not opened its settings yet: nothing is wrong, so it is not a red row.
                com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.NoSettings ->
                    Result(
                        true,
                        context.getString(com.tarek.tekanet.R.string.st_x_document_no_settings),
                        skipped = true,
                    )
                // An offline cache with no document in it says nothing: red here was a
                // failure reported over a document that had never been synced yet.
                com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Unknown ->
                    Result(
                        true,
                        context.getString(com.tarek.tekanet.R.string.st_x_document_unknown),
                        skipped = true,
                    )
                is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Settings ->
                    Result(true, context.getString(com.tarek.tekanet.R.string.st_t31))
            }
        } else {
            val devices = familyRepository.fetchDevicesOnce(familyId)
            Result(true, context.getString(com.tarek.tekanet.R.string.st_x19, devices.size.toString()))
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t32))
    }

    private suspend fun family(): Result = try {
        val session = sessionRepository.current()
        when {
            session.familyId.isNullOrBlank() -> Result(false, context.getString(com.tarek.tekanet.R.string.st_t33))
            session.isChild -> Result(true, context.getString(com.tarek.tekanet.R.string.st_t11))
            session.isParent -> Result(true, context.getString(com.tarek.tekanet.R.string.st_t10))
            else -> Result(false, context.getString(com.tarek.tekanet.R.string.st_t34))
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t35))
    }

    private suspend fun settingsDocument(): Result = try {
        val session = sessionRepository.current()
        val document = settingsRepository.documentState(session.familyId.orEmpty(), session.deviceId)
        val cached = (document as? com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Settings)
            ?.settings
        if (cached == null) {
            // Two different reasons, two different rows: nothing written yet is not the
            // same as a document that could not be read.
            val state = if (document is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.NoSettings) {
                // The same state, named for whoever is holding the phone: on the main
                // device the settings come from this phone, not from a parent's one.
                val text = if (sessionRepository.isReallyChild()) {
                    com.tarek.tekanet.R.string.st_x_document_no_settings
                } else {
                    com.tarek.tekanet.R.string.st_x_document_no_settings_parent
                }
                Result(true, context.getString(text), skipped = true)
            } else if (document is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Unknown) {
                Result(
                    true,
                    context.getString(com.tarek.tekanet.R.string.st_x_document_unknown),
                    skipped = true,
                )
            } else {
                Result(false, context.getString(com.tarek.tekanet.R.string.st_t36))
            }
            state
        } else {
            Result(
                true,
                if (cached.monitoringEnabled) {
                    context.getString(com.tarek.tekanet.R.string.st_x33)
                } else {
                    context.getString(com.tarek.tekanet.R.string.st_x34)
                },
            )
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t37))
    }

    private suspend fun vpnConsent(): Result = try {
        // A parent phone runs no tunnel, so a missing VPN consent there is not a fault.
        if (!sessionRepository.isReallyChild()) {
            Result(true, context.getString(com.tarek.tekanet.R.string.st_t38), skipped = true)
        } else if (VpnService.prepare(context) == null) {
            Result(true, context.getString(com.tarek.tekanet.R.string.st_t39))
        } else {
            Result(false, context.getString(com.tarek.tekanet.R.string.st_t40))
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t41))
    }

    private fun usageAccess(): Result = try {
        if (permissions.hasUsageAccess()) {
            Result(true, context.getString(com.tarek.tekanet.R.string.st_x35))
        } else {
            Result(false, context.getString(com.tarek.tekanet.R.string.st_x36))
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t41))
    }

    private fun notifications(): Result = try {
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            Result(true, context.getString(com.tarek.tekanet.R.string.st_t39))
        } else {
            Result(false, context.getString(com.tarek.tekanet.R.string.st_t42))
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t41))
    }

    /**
     * The tunnel, in the state it is really in.
     *
     * The row used to say "no blocking right now" for a phone with rules and no tunnel,
     * which read as a pass over the one failure that matters: an app the list says is cut
     * off and the internet reaching it anyway. It names stopped as stopped, and a rule with
     * no tunnel as the failure it is.
     */
    private suspend fun tunnel(): Result = try {
        val active = vpnState.isActive.value
        val applied = vpnState.applied.value
        val session = sessionRepository.current()
        val child = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
        val limits = runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet())
        val cached = runCatching { settingsRepository.cachedOrNull(session.deviceId) }.getOrNull()
        // The switches decide, not the stored lists: a document keeps the names of an area
        // that is switched off, so counting them raw turned this row red for a parent who
        // had switched blocking off on purpose.
        val parentRules = cached?.enforcedBlocks().orEmpty().size
        val capOn = cached != null &&
            com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(cached, com.tarek.tekanet.domain.features.FeatureId.APP_CAP) &&
            cached.perAppDataLimitsEnabled
        val rules = child.size + (if (capOn) limits.size else 0) + parentRules
        when {
            // An unread document is not "nothing is set": the parent's list could be in it,
            // and this row said «الحجب متوقف ومفيش حاجة متوقفة» over a phone that never
            // read what the parent set.
            cached == null -> Result(
                false,
                context.getString(com.tarek.tekanet.R.string.st_x_settings_unread_tunnel),
            )
            // The tunnel is down and no rule is set: stopped, and that is the whole truth.
            // The always-allowed list is not a rule - the app says so itself, on the screen
            // that holds it - so counting it here turned this row red on a phone whose
            // tunnel was correctly down.
            !active && rules == 0 -> Result(true, context.getString(com.tarek.tekanet.R.string.st_t43))
            // The tunnel is down while apps are still set: the block exists on paper and
            // nothing is enforcing it.
            !active -> Result(
                false,
                context.getString(com.tarek.tekanet.R.string.st_x20, rules.toString()),
            )
            applied.cutAll -> Result(true, context.getString(com.tarek.tekanet.R.string.st_t44))
            applied.blocked.isNotEmpty() ->
                Result(
                    true,
                    context.getString(com.tarek.tekanet.R.string.st_x21, applied.blocked.size.toString()),
                )
            applied.excluded.isNotEmpty() ->
                Result(
                    true,
                    context.getString(com.tarek.tekanet.R.string.st_x22, applied.excluded.size.toString()),
                )
            else -> Result(true, context.getString(com.tarek.tekanet.R.string.st_t45))
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t46))
    }

    private suspend fun collector(): Result = try {
        val session = sessionRepository.current()
        val day = usageCollector.collectToday(session.deviceId, emptySet())
        if (day == null) {
            Result(false, context.getString(com.tarek.tekanet.R.string.st_t47))
        } else {
            Result(
                true,
                context.getString(
                    com.tarek.tekanet.R.string.st_x23,
                    day.apps.size.toString(),
                    day.wifiBytes.toString(),
                ),
            )
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t48))
    }

    private suspend fun markers(): Result = try {
        val key = "selfTestMarker"
        // The '|' is the point: the preference store splits its whole contents on it, and a
        // value carrying one is how the widget lost its month number in this round.
        val value = "ok|1"
        preferences.setMarker(key, value)
        val read = preferences.marker(key)
        if (read != value) {
            Result(false, context.getString(com.tarek.tekanet.R.string.st_x37))
        } else {
            Result(true, context.getString(com.tarek.tekanet.R.string.st_x35))
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t49))
    }

    private suspend fun pairingOrMint(): Result = try {
        val session = sessionRepository.current()
        if (session.isChild) {
            // A child cannot read the family's code document, so the row says what it can
            // say: this phone is paired.
            Result(true, context.getString(com.tarek.tekanet.R.string.st_t50), skipped = true)
        } else {
            // A real round trip on the parent's own phone: write the pairing marker, read it
            // back, clear it. The row used to return true without measuring anything.
            val key = "selfcheckPairing"
            val value = System.currentTimeMillis().toString()
            preferences.setMarker(key, value)
            val read = preferences.marker(key)
            preferences.setMarker(key, "")
            if (read != value) {
                Result(false, context.getString(com.tarek.tekanet.R.string.selfcheck_code_failed))
            } else {
                Result(true, context.getString(com.tarek.tekanet.R.string.st_t51))
            }
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t52))
    }

    private fun widget(): Result = try {
        val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, UsageWidgetProvider::class.java),
        )
        // Not on the home screen is not a fault: it is skipped, with the reason.
        if (ids.isEmpty()) {
            Result(true, context.getString(com.tarek.tekanet.R.string.st_t53), skipped = true)
        } else {
            // A count on its own read as a stray digit next to rows that are sentences, and
            // «%1$s جهاز» is the device count elsewhere in this same report.
            Result(
                true,
                context.getString(
                    com.tarek.tekanet.R.string.selfcheck_widget_count,
                    ids.size.toString(),
                ),
            )
        }
    } catch (error: Throwable) {
        Result(false, context.getString(com.tarek.tekanet.R.string.st_t54))
    }

    /**
     * The checks, in the order they run, each in the section it belongs to.
     *
     * The index is the row id and the run order at once: the steps below are called by
     * number, so this list and that sequence have to stay the same length.
     */
    private companion object {
        val CHECKS = listOf(
            com.tarek.tekanet.R.string.st_t55 to SelfCheckGroup.VERSION,
            com.tarek.tekanet.R.string.st_t56 to SelfCheckGroup.ACCOUNT,
            com.tarek.tekanet.R.string.st_t57 to SelfCheckGroup.DATA,
            com.tarek.tekanet.R.string.st_t58 to SelfCheckGroup.ACCOUNT,
            com.tarek.tekanet.R.string.st_t59 to SelfCheckGroup.DATA,
            com.tarek.tekanet.R.string.st_t60 to SelfCheckGroup.PERMISSIONS,
            com.tarek.tekanet.R.string.st_t61 to SelfCheckGroup.PERMISSIONS,
            com.tarek.tekanet.R.string.st_t62 to SelfCheckGroup.PERMISSIONS,
            com.tarek.tekanet.R.string.st_t63 to SelfCheckGroup.BLOCKING,
            com.tarek.tekanet.R.string.st_t68 to SelfCheckGroup.BLOCKING,
            com.tarek.tekanet.R.string.st_t64 to SelfCheckGroup.BLOCKING,
            com.tarek.tekanet.R.string.st_t65 to SelfCheckGroup.DATA,
            com.tarek.tekanet.R.string.st_t66 to SelfCheckGroup.DATA,
            com.tarek.tekanet.R.string.st_t67 to SelfCheckGroup.WIDGET,
        )
    }
}
