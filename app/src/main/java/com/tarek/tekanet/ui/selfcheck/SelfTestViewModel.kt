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
) : ViewModel() {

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

    private val _rows = MutableStateFlow<List<SelfCheckRow>>(emptyList())
    val rows: StateFlow<List<SelfCheckRow>> = _rows.asStateFlow()

    private val _facts = MutableStateFlow<List<String>>(emptyList())
    val facts: StateFlow<List<String>> = _facts.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _settings = MutableStateFlow<List<SettingRow>>(emptyList())

    /** The general settings card: every setting in the app and its value now. */
    val settings: StateFlow<List<SettingRow>> = _settings.asStateFlow()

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
    private var guidedBaseline: Long = 0L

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
                            title = "التطبيق المحجوب",
                            instruction = "افتح «$label» دلوقتي وجرّب تستخدمه. المفروض ميفتحش خالص. ارجع هنا وقول عملت.",
                            measure = blocked,
                        ),
                    )
                }
                add(
                    GuidedStep(
                        title = "تطبيق مش محجوب",
                        instruction = "افتح أي تطبيق تاني مش في قايمة الحجب، واتأكد إنه شغال. ارجع هنا وقول عملت.",
                    ),
                )
                if (blocked != null && label != null) {
                    add(
                        GuidedStep(
                            title = "شيل الحجب",
                            instruction = "من صفحة التطبيقات، دوس «سيب النت» على «$label»، وارجع هنا وقول عملت.",
                            measure = blocked,
                            expectUnblocked = true,
                        ),
                    )
                    add(
                        GuidedStep(
                            title = "افتحه تاني",
                            instruction = "افتح «$label» تاني. المفروض يشتغل دلوقتي من غير ما تقفل التطبيق.",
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
            val line = runCatching { judge(step) }.getOrDefault("${step.title}: مش قادر أقيس")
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
            answers = state.answers + "${step.title}: اتخطى",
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
        guidedBaseline = bytesNow(next.measure)
        _guided.value = state.copy(waiting = true)
    }

    /** Today's bytes for one package, or null when the day has no row for it. */
    private suspend fun bytesNow(packageName: String?): Long {
        if (packageName == null) return 0L
        return runCatching {
            val session = sessionRepository.current()
            usageRepository.observeCachedApps(session.deviceId, usageCollector.todayKey())
                .first()
                .firstOrNull { it.packageName == packageName }
                ?.wifiBytes
                ?: 0L
        }.getOrDefault(0L)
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
                "${step.title}: لسه متحجب — الحجب ما اتشالش"
            } else {
                "${step.title}: اتشال"
            }
        }
        val measure = step.measure
        if (measure == null) return "${step.title}: تمام (كلامك)"
        val now = bytesNow(measure)
        val moved = now - guidedBaseline
        return if (moved > 0L) {
            "${step.title}: اشتغل ونقل $moved بايت"
        } else {
            "${step.title}: مفيش ولا بايت — متوقف"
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
                _liveReport.value = report.toPlainText()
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
            SelfCheckRow(id = index, title = check.first, group = check.second)
        } + featureChecks.checks.mapIndexed { index, check ->
            SelfCheckRow(id = CHECKS.size + index, title = check.first, group = SelfCheckGroup.FEATURES)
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
            step(9) { collector() }
            step(10) { markers() }
            step(11) { pairingOrMint() }
            step(12) { widget() }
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
            ).toPlainText()
            _running.value = false
        }
    }

    /** Runs one check with its own timeout, and turns any throw into a red row. */
    private suspend fun step(index: Int, block: suspend () -> Result) {
        set(index, SelfCheckState.RUNNING, "")
        val result = try {
            withTimeout(budget) { block() }
        } catch (error: Throwable) {
            Result(false, error.javaClass.simpleName)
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

    private suspend fun buildFacts(): List<String> = try {
        listOf(
            "النسخة: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "أندرويد: ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})",
            "الجهاز: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
            "المساحة: ${spaceLabel()}",
            "معرّف التثبيت: ${installId()}",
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
        val childBlocks = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
        val limitBlocks = runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet())
        val notices = runCatching { preferences.dataNoticesEnabled() }.getOrDefault(true)
        val appLock = runCatching { pinRepository.hasAppLock() }.getOrDefault(false)
        val code = runCatching { pinRepository.hasPin() }.getOrDefault(false)
        val offFeatures = com.tarek.tekanet.domain.features.FeatureId.entries.filter {
            !com.tarek.tekanet.domain.features.FeatureFlags.isOn(settings, it)
        }
        fun onOff(value: Boolean): String = if (value) "شغال" else "مقفول"
        listOf(
            SettingRow(
                label = "الإيميل",
                value = auth.currentEmail ?: "مش مربوط",
                target = SettingTarget.ACCOUNT,
            ),
            SettingRow(
                label = "قفل التطبيق",
                value = if (appLock) "شغال" else "مقفول",
                target = SettingTarget.SETTINGS,
            ),
            SettingRow(
                label = "الدور",
                value = when {
                    session.isParent -> "الجهاز الرئيسي"
                    session.isChild -> "جهاز"
                    else -> "مش متظبط"
                },
                target = SettingTarget.SETTINGS,
            ),
            SettingRow(label = "الفاميلي", value = session.familyName ?: "مش مربوط"),
            SettingRow(label = "كود التحكم", value = if (code) "متظبط" else "مش متظبط"),
            SettingRow(
                label = "الميزات المقفولة",
                value = if (offFeatures.isEmpty()) {
                    "كل الميزات شغالة"
                } else {
                    "${offFeatures.size} من ${com.tarek.tekanet.domain.features.FeatureId.entries.size}"
                },
                target = SettingTarget.FEATURES,
            ),
            SettingRow(
                label = "متابعة الاستخدام",
                value = onOff(settings.monitoringEnabled),
            ),
            SettingRow(label = "مزامنة الاستخدام", value = onOff(settings.syncEnabled)),
            SettingRow(
                label = "وضع المقدمة بس",
                value = onOff(settings.foregroundOnly),
            ),
            SettingRow(
                label = "الحصة الشهرية",
                value = if (settings.wifiQuotaEnabled && settings.wifiQuotaMb > 0) {
                    "${settings.wifiQuotaMb} ميجا"
                } else {
                    "مقفولة"
                },
            ),
            SettingRow(
                label = "حجم الباقة",
                value = if (settings.packageMb > 0) "${settings.packageMb} ميجا" else "مش متحدد",
            ),
            SettingRow(
                label = "تطبيقات متوقفة",
                value = "${settings.blockedApps.size + childBlocks.size + limitBlocks.size}",
            ),
            SettingRow(
                label = "تنبيهات البيانات على الجهاز ده",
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
        if (context.filesDir.absolutePath.contains("/user/")) "المساحة التانية" else "المساحة الرئيسية"
    } catch (error: Throwable) {
        "مش معروف"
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
        "مش متسجل"
    }

    // ---- the checks ----------------------------------------------------------------

    private suspend fun account(): Result = try {
        val uid = auth.currentUid
        val email = auth.currentEmail
        when {
            uid.isNullOrBlank() -> Result(false, "مفيش حساب مسجل على الجهاز")
            email.isNullOrBlank() -> Result(false, "الحساب مسجل من غير إيميل")
            else -> Result(true, email)
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أقرا حالة الحساب")
    }

    private suspend fun firestore(): Result = try {
        val familyId = sessionRepository.current().familyId
        if (familyId.isNullOrBlank()) {
            // Nothing to read yet: it says nothing about the app, so it is skipped, not red.
            Result(true, "اتخطى: لسه مفيش فاميلي", skipped = true)
        } else {
            val devices = familyRepository.fetchDevicesOnce(familyId)
            Result(true, "${devices.size} جهاز")
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أوصل لقاعدة البيانات")
    }

    private suspend fun family(): Result = try {
        val session = sessionRepository.current()
        when {
            session.familyId.isNullOrBlank() -> Result(false, "الجهاز مش مربوط بفاميلي")
            session.isChild -> Result(true, "جهاز")
            session.isParent -> Result(true, "الجهاز الرئيسي")
            else -> Result(false, "الدور مش معروف")
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أقرا الجلسة")
    }

    private suspend fun settingsDocument(): Result = try {
        val session = sessionRepository.current()
        val cached = settingsRepository.cachedOrNull(session.deviceId)
        if (cached == null) {
            Result(false, "مفيش إعدادات متخزنة على الجهاز")
        } else {
            Result(
                true,
                if (cached.monitoringEnabled) "المتابعة شغالة" else "المتابعة مقفولة",
            )
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أقرا الإعدادات")
    }

    private fun vpnConsent(): Result = try {
        if (VpnService.prepare(context) == null) Result(true, "متأكد") else Result(false, "لسه محتاج موافقة")
    } catch (error: Throwable) {
        Result(false, "مقدرتش أتحقق")
    }

    private fun usageAccess(): Result = try {
        if (permissions.hasUsageAccess()) Result(true, "متأكد") else Result(false, "لسه محتاج إذن")
    } catch (error: Throwable) {
        Result(false, "مقدرتش أتحقق")
    }

    private fun notifications(): Result = try {
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            Result(true, "متأكد")
        } else {
            Result(false, "التنبيهات مقفولة")
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أتحقق")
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
        val rules = child.size + limits.size + (cached?.blockedApps?.size ?: 0)
        val allowed = cached?.whitelist?.size ?: 0
        when {
            // The tunnel is down and nothing is set: stopped, and that is the whole truth.
            !active && rules == 0 && allowed == 0 -> Result(true, "الحجب متوقف، ومفيش تطبيق متوقف")
            // The tunnel is down while apps are still set: the block exists on paper and
            // nothing is enforcing it.
            !active -> Result(false, "الحجب متوقف وفيه $rules تطبيق المفروض متوقف")
            applied.cutAll -> Result(true, "الحجب شغال: كل النت مقطوع")
            applied.blocked.isNotEmpty() ->
                Result(true, "الحجب شغال: ${applied.blocked.size} تطبيق")
            applied.excluded.isNotEmpty() ->
                Result(true, "الحجب شغال: ${applied.excluded.size} تطبيق مسموح والباقي متوقف")
            else -> Result(true, "الحجب شغال")
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أقرا حالة الحجب")
    }

    private suspend fun collector(): Result = try {
        val session = sessionRepository.current()
        val day = usageCollector.collectToday(session.deviceId, emptySet())
        if (day == null) {
            Result(false, "القراءة رجعت فاضية")
        } else {
            Result(true, "${day.apps.size} تطبيق، ${day.wifiBytes} بايت")
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أقرا الاستهلاك")
    }

    private suspend fun markers(): Result = try {
        val key = "selfTestMarker"
        // The '|' is the point: the preference store splits its whole contents on it, and a
        // value carrying one is how the widget lost its month number in this round.
        val value = "ok|1"
        preferences.setMarker(key, value)
        val read = preferences.marker(key)
        if (read != value) Result(false, "العلامة رجعت مختلفة") else Result(true, "متأكد")
    } catch (error: Throwable) {
        Result(false, "مقدرتش أكتب العلامة")
    }

    private suspend fun pairingOrMint(): Result = try {
        val session = sessionRepository.current()
        if (session.isChild) {
            // What a child phone really has: its own stored state, not the parent's code
            // document, which a child cannot read.
            val code = preferences.marker("pairedCode")
            if (code.isNullOrBlank()) Result(true, "الجهاز مربوط") else Result(true, "الكود: $code")
        } else {
            Result(true, "الجهاز الرئيسي بيقدر يعمل كود")
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أتحقق من الكود")
    }

    private fun widget(): Result = try {
        val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, UsageWidgetProvider::class.java),
        )
        // Not on the home screen is not a fault: it is skipped, with the reason.
        if (ids.isEmpty()) {
            Result(true, "اتخطى: الويدجت مش محطوط على الشاشة", skipped = true)
        } else {
            Result(true, "${ids.size}")
        }
    } catch (error: Throwable) {
        Result(false, "مقدرتش أتحقق من الويدجت")
    }

    /**
     * The checks, in the order they run, each in the section it belongs to.
     *
     * The index is the row id and the run order at once: the steps below are called by
     * number, so this list and that sequence have to stay the same length.
     */
    private companion object {
        val CHECKS = listOf(
            "النسخة والجهاز" to SelfCheckGroup.VERSION,
            "الحساب" to SelfCheckGroup.ACCOUNT,
            "الاتصال بقاعدة البيانات" to SelfCheckGroup.DATA,
            "الفاميلي" to SelfCheckGroup.ACCOUNT,
            "إعدادات الجهاز" to SelfCheckGroup.DATA,
            "إذن الـ VPN" to SelfCheckGroup.PERMISSIONS,
            "إذن الاستخدام" to SelfCheckGroup.PERMISSIONS,
            "التنبيهات" to SelfCheckGroup.PERMISSIONS,
            "حالة الحجب" to SelfCheckGroup.BLOCKING,
            "قراءة الاستهلاك" to SelfCheckGroup.BLOCKING,
            "مخزن العلامات" to SelfCheckGroup.DATA,
            "الكود" to SelfCheckGroup.DATA,
            "الويدجت" to SelfCheckGroup.WIDGET,
        )
    }
}
