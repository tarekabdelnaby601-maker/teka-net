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
import com.tarek.tekanet.domain.selfcheck.SelfCheckReport
import com.tarek.tekanet.domain.selfcheck.SelfCheckRow
import com.tarek.tekanet.domain.selfcheck.SelfCheckState
import com.tarek.tekanet.widget.UsageWidgetProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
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
    private val permissions: DevicePermissions,
    private val vpnState: VpnState,
    private val liveRunner: LiveRunRunner,
) : ViewModel() {

    init {
        // A run killed by the system never reaches its finally: the baseline it wrote down
        // is applied here, before anything else, on the next launch.
        viewModelScope.launch { runCatching { liveRunner.restoreIfPending() } }
    }

    private val _rows = MutableStateFlow<List<SelfCheckRow>>(emptyList())
    val rows: StateFlow<List<SelfCheckRow>> = _rows.asStateFlow()

    private val _facts = MutableStateFlow<List<String>>(emptyList())
    val facts: StateFlow<List<String>> = _facts.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _report = MutableStateFlow<String?>(null)

    /** The text the copy button puts on the clipboard, once a run has finished. */
    val report: StateFlow<String?> = _report.asStateFlow()

    /** Each check gets its own budget: one that hangs must not hold the screen. */
    private val budget = 8_000L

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
        _rows.value = TITLES.mapIndexed { index, title -> SelfCheckRow(id = index, title = title) }
        viewModelScope.launch {
            // Inside the coroutine, for the same reason as the live run's facts.
            _facts.value = buildFacts()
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
            _report.value = SelfCheckReport(_rows.value, _facts.value).toPlainText()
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

    private fun tunnel(): Result = try {
        val active = vpnState.isActive.value
        val applied = vpnState.applied.value
        when {
            !active -> Result(true, "مفيش حجب شغال دلوقتي")
            applied.cutAll -> Result(true, "الحجب شغال: كل النت مقطوع")
            applied.blocked.isNotEmpty() -> Result(true, "الحجب شغال: ${applied.blocked.size} تطبيق")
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

    private companion object {
        val TITLES = listOf(
            "النسخة والجهاز",
            "الحساب",
            "الاتصال بقاعدة البيانات",
            "الفاميلي",
            "إعدادات الجهاز",
            "إذن الـ VPN",
            "إذن الاستخدام",
            "التنبيهات",
            "حالة الحجب",
            "قراءة الاستهلاك",
            "مخزن العلامات",
            "الكود",
            "الويدجت",
        )
    }
}
