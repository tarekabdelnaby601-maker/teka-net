package com.tarek.tekanet.ui.child

import com.tarek.tekanet.domain.enforcedBlocks
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.local.db.AppUsageEntity
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.repository.ChildBlockRepository
import com.tarek.tekanet.data.repository.CutReason
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.data.repository.VpnState
import com.tarek.tekanet.data.usage.AppCatalog
import com.tarek.tekanet.data.usage.AppIconRenderer
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.data.usage.InstalledApp
import com.tarek.tekanet.data.usage.SpeedTest
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.domain.AccuracyReport
import com.tarek.tekanet.domain.AppBlock
import com.tarek.tekanet.domain.AppBlockState
import com.tarek.tekanet.domain.AppLimits
import com.tarek.tekanet.domain.AppUpdater
import com.tarek.tekanet.service.MonitoringScheduler
import com.tarek.tekanet.service.vpn.VpnController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.tarek.tekanet.core.retryWithBackoff
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The child's own screen: data, and his own control over it.
 *
 * What this phone used today, what is left of the month's data, the ten apps that used
 * the most, and a panel where he can cut any app off himself. No minutes anywhere.
 */
@HiltViewModel
class ChildHomeViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val familyRepository: com.tarek.tekanet.data.remote.FamilyRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val childBlockRepository: ChildBlockRepository,
    private val syncManager: com.tarek.tekanet.data.repository.SyncManager,
    private val permissions: DevicePermissions,
    private val vpnController: VpnController,
    private val vpnState: VpnState,
    private val scheduler: MonitoringScheduler,
    private val usageCollector: UsageCollector,
    private val updater: AppUpdater,
    private val preferences: AppPreferences,
    private val iconRenderer: AppIconRenderer,
    private val catalog: AppCatalog,
    private val speedTester: SpeedTest,
    private val pinRepository: com.tarek.tekanet.data.repository.PinRepository,
) : ViewModel() {

    /**
     * The speed test, run only when someone taps the button.
     *
     * There is no meter any more: nothing on this screen reads speed on its own, and a
     * result stays on screen until the next tap.
     */
    sealed interface SpeedTestState {
        data object Idle : SpeedTestState
        data object Running : SpeedTestState
        data class Done(val downMbps: Double, val upMbps: Double) : SpeedTestState
        /** The measurement could not be made, with the reason kept for the sentence shown. */
        data class Failed(val failure: SpeedTest.Failure) : SpeedTestState
        data object OffWifi : SpeedTestState
    }

    private val _speedTest = MutableStateFlow<SpeedTestState>(SpeedTestState.Idle)
    val speedTest: StateFlow<SpeedTestState> = _speedTest.asStateFlow()

    /** The update the family has published, if it is newer than this phone. */
    val update = updater.state

    data class Accuracy(val report: AccuracyReport? = null, val measured: Boolean = false)

    private val _accuracy = MutableStateFlow(Accuracy())
    val accuracy: StateFlow<Accuracy> = _accuracy.asStateFlow()

    /** One tile in the control panel. */
    data class AppTile(
        val packageName: String,
        val label: String,
        val icon: String?,
        val blocked: Boolean,
        val lockedByParent: Boolean,
    )

    /** A block the child just set, with what it takes to put it back. */
    data class Undo(val packageName: String, val label: String, val wasBlocked: Boolean)

    data class UiState(
        val loading: Boolean = true,
        val familyName: String = "",
        val todayBytes: Long = 0L,
        /** False until a row for today exists: no row is not a measured zero. */
        val todayMeasured: Boolean = false,
        val monthBytes: Long = 0L,
        /** Whether the month could be read at all: 0 with the whole quota left was a lie. */
        val monthMeasured: Boolean = false,
        val quotaBytes: Long = 0L,
        /** Whether the parent has a quota switched on at all: off is not "not set". */
        val quotaEnabled: Boolean = false,
        val remainingBytes: Long = 0L,
        val tiles: List<AppTile> = emptyList(),
        val query: String = "",
        val blockedByChild: Set<String> = emptySet(),
        val blockedByParent: Set<String> = emptySet(),
        val undo: Undo? = null,
        val dataNoticesEnabled: Boolean = true,
        val vpnActive: Boolean = false,
        /** True when this phone has any block or cap of its own to enforce. */
        val hasBlocks: Boolean = false,
        /** Why this phone's internet is cut right now, or NONE when it is not. */
        val cutReason: CutReason = CutReason.NONE,
        /** Wi-Fi only: off Wi-Fi nothing is cut, and the row says so. */
        val onWifi: Boolean = true,
        val permissionsOk: Boolean = true,
        val lastSyncAt: Long = 0L,
        val hasUsageAccess: Boolean = true,
        val vpnPrepared: Boolean = true,
        val batteryOk: Boolean = true,
        val notificationsOk: Boolean = true,
        /** The family no longer has this phone: removed by the parent, or its doc is gone. */
        val orphaned: Boolean = false,
        /** The join could not add this phone to the family's member list. */
        val membersWriteFailed: Boolean = false,
        /**
         * This phone wiped itself on purpose and must restart into pairing. One-shot: the
         * orphaned flag below is set by the listener whenever the family no longer has this
         * phone, and recreating on that restarted the Activity in a loop that the re-pair
         * card could never be tapped out of.
         */
        val resetWiped: Boolean = false,
        val error: UiText? = null,
        /** This phone is showing the child side as a preview of the parent's own phone. */
        val previewChild: Boolean = false,
        /** The last code refused on the way back to the parent's side. */
        val previewCodeRejected: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    private var deviceId: String = ""
    private var settings: DeviceSettings = DeviceSettings()
    private var monthBytes: Long = 0L
    private var monthMeasured: Boolean = false
    private var usageApps: List<AppUsageEntity> = emptyList()
    private var installed: List<InstalledApp> = emptyList()
    private val icons = mutableMapOf<String, String?>()
    private val iconRequests = mutableSetOf<String>()

    private val blockState: AppBlockState
        get() = AppBlockState(
            parentBlocked = _state.value.blockedByParent,
            childBlocked = _state.value.blockedByChild,
        )

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            deviceId = session.deviceId
            updater.start(familyId)
            _state.update {
                it.copy(
                    familyName = session.familyName.orEmpty(),
                    // Recorded by the join: without this phone in the member list the rules
                    // refuse the family's update document to it, so a forced publish never
                    // arrives and nothing on screen said so.
                    membersWriteFailed = runCatching {
                        preferences.marker("membersWriteFailed")
                    }.getOrNull() == "1",
                )
            }
            refreshPermissions()
            if (familyId.isBlank() || deviceId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            runCatching { scheduler.startForChild() }
            // A phone removed from the family (or whose document was deleted) kept a
            // screen full of zeros forever, with nothing it could do about it.
            viewModelScope.launch {
                familyRepository.observeDevice(familyId, deviceId)
                    .catch { error ->
                        // A removed phone is denied its own document, and a denial is not
                        // retried. That error is the only signal it has been removed: it
                        // used to be swallowed, so the reset card never appeared and the
                        // phone was stuck on a screen of zeros.
                        val denied = (error as? com.google.firebase.firestore.FirebaseFirestoreException)
                            ?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
                        if (denied) _state.update { it.copy(orphaned = true) }
                    }
                    .collect { device ->
                        _state.update { it.copy(orphaned = device == null) }
                        // The parent's name for this phone is the one every alert and the
                        // dashboard should use. Without this the child kept the label from
                        // pairing for ever and every alert carried the old name.
                        val name = device?.displayName.orEmpty()
                        if (name.isNotBlank() && name != session.deviceLabel) {
                            runCatching { preferences.setDeviceLabel(name) }
                        }
                    }
            }
            _state.update { it.copy(blockedByChild = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())) }
            runCatching {
                // The app-scoped path, like the three block paths: a derive launched in
                // viewModelScope died with the screen mid-apply.
                vpnController.rederiveSoon(com.tarek.tekanet.service.vpn.VpnController.Reason.SETTINGS)
            }

            viewModelScope.launch {
                settingsRepository.observe(familyId, deviceId)
                    .retryWithBackoff()
                    .catch { }
                    .collect { updated ->
                        settings = updated
                        _state.update { it.copy(blockedByParent = updated.enforcedBlocks()) }
                        // The document changed, so the tunnel has to hear it. Only the
                        // monitoring service used to re-derive on a settings change, so
                        // with the service dead a block the parent set showed on this
                        // screen while the app kept working.
                        runCatching {
                            vpnController.rederiveSoon(
                                com.tarek.tekanet.service.vpn.VpnController.Reason.SETTINGS,
                            )
                        }
                        recomputeQuota()
                        // The line has to follow the document: it used to be computed once
                        // and never again when the snapshot landed.
                        refreshPermissions()
                    }
            }
            viewModelScope.launch {
                // The key is re-read on a timer, not once: a phone left open overnight kept
                // asking for yesterday's row and showed it as today's.
                kotlinx.coroutines.flow.flow {
                    while (true) {
                        emit(Unit)
                        kotlinx.coroutines.delay(60_000)
                    }
                }
                    .map { usageCollector.todayKey() }
                    .distinctUntilChanged()
                    .flatMapLatest { key -> usageRepository.observeCachedDay(deviceId, key) }
                    .retryWithBackoff()
                    // A collector that ends used to leave loading=true, so the ring kept its
                    // skeleton and the page never showed a number or a reason.
                    .catch { _state.update { it.copy(loading = false) } }
                    .collect { day ->
                        _state.update {
                            it.copy(
                                todayBytes = (day?.wifiBytes ?: 0L),
                                todayMeasured = day != null,
                                loading = false,
                            )
                        }
                    }
            }
            viewModelScope.launch {
                usageRepository.observeCachedApps(deviceId, usageCollector.todayKey())
                    .retryWithBackoff()
                    .catch { }
                    .collect { cached ->
                        usageApps = cached
                    }
            }
            viewModelScope.launch {
                vpnState.isActive.collect { active -> _state.update { it.copy(vpnActive = active) } }
            }
            viewModelScope.launch {
                vpnState.cutReason.collect { reason -> _state.update { it.copy(cutReason = reason) } }
            }
            viewModelScope.launch {
                preferences.dataNotices.collect { enabled ->
                    _state.update { it.copy(dataNoticesEnabled = enabled) }
                }
            }
            refresh()
        }
    }

    /**
     * Back to the parent's side, behind the control code.
     *
     * The way out has to exist on this screen: the settings page where the switch lives is
     * a parent screen, and a phone previewing the child side cannot reach it. Without this
     * the only way back would be wiping the app.
     */
    fun exitPreview(code: String) {
        viewModelScope.launch {
            val ok = runCatching { pinRepository.verify(code.trim()) }.getOrDefault(false)
            if (!ok) {
                _state.update { it.copy(previewCodeRejected = true) }
                return@launch
            }
            runCatching { sessionRepository.setPreviewChild(false) }
            _state.update { it.copy(previewChild = false, previewCodeRejected = false) }
        }
    }

    fun clearPreviewCodeError() {
        _state.update { it.copy(previewCodeRejected = false) }
    }

    /** Runs the speed test once, on a tap. The result stays until the next tap. */
    fun runSpeedTest() {
        if (_speedTest.value is SpeedTestState.Running) return
        _speedTest.value = SpeedTestState.Running
        viewModelScope.launch {
            _speedTest.value = when (val outcome = runCatching { speedTester.run() }.getOrNull()) {
                is SpeedTest.Outcome.Measured ->
                    SpeedTestState.Done(outcome.result.downMbps, outcome.result.upMbps)
                SpeedTest.Outcome.OffWifi -> SpeedTestState.OffWifi
                // A failed read is never a zero, and a failure to run at all is never a
                // measurement either.
                is SpeedTest.Outcome.Failed -> SpeedTestState.Failed(outcome.reason)
                // A failure to run at all is a network failure: nothing left the phone.
                null -> SpeedTestState.Failed(SpeedTest.Failure.NETWORK)
            }
        }
    }

    /**
     * Everything the screen shows, read once when it opens.
     *
     * One collection feeds the ring, the rows, the app list and the accuracy card, so the
     * page cannot show two different numbers for the same day. Android's own counters keep
     * counting while the app is closed, so this single read already covers the whole day,
     * and nothing here runs again until the screen is opened again.
     */
    fun refresh() {
        refreshPermissions()
        if (deviceId.isBlank()) {
            // A skeleton that never resolves is the worst state this page can be in: it
            // says nothing and never stops saying it. Only a phone that has a family and no
            // device id yet is "still setting up"; a phone with no family at all is handled
            // by the gate, and telling it to wait would be a lie about a state that will not
            // change on its own.
            _state.update {
                it.copy(
                    loading = false,
                    error = if (familyId.isBlank()) {
                        null
                    } else {
                        UiText.Res(com.tarek.tekanet.R.string.child_still_setting_up)
                    },
                )
            }
            return
        }
        viewModelScope.launch {
            // Through the sync manager, which holds the collection mutex: reading the
            // counters directly let a screen refresh and a sync write the same day
            // backwards. It caches the row itself, and the fill stays on the sync path.
            val day = runCatching {
                syncManager.collectToday(rulesOn(), fill = false)
            }.getOrNull()
            if (day != null) {
                // The same snapshot answers the accuracy card: what we attributed to apps
                // against the phone's own Wi-Fi total, measured at the same instant.
                _accuracy.value = Accuracy(
                    report = AccuracyReport(
                        appBytes = day.apps.sumOf { it.wifiBytes },
                        androidBytes = day.deviceBytes,
                    ),
                    measured = day.deviceBytes > 0L,
                )
            }
            // Unknown stays unknown: a zero here showed the whole quota as still
            // available on a month nobody could read. A failed read keeps the last number
            // rather than inventing one.
            val readMonth = runCatching {
                usageRepository.monthBytes(deviceId, usageCollector.monthKey())
            }.getOrNull()
            if (readMonth != null) {
                monthBytes = readMonth
                monthMeasured = true
            }
            val lastSync = preferences.marker("lastSyncAt")?.toLongOrNull() ?: 0L
            _state.update { it.copy(lastSyncAt = lastSync) }
            recomputeQuota()
        }
    }

    /**
     * The apps a rule is set on, kept in today's list even with no traffic.
     *
     * A per-app limit is judged from this list, so the app the limit is about has to be in
     * it whether or not it was used: otherwise the limit and the screen disagree about an
     * app that has not moved a byte yet.
     */
    private suspend fun rulesOn(): Set<String> {
        val settings = runCatching { settingsRepository.cached(deviceId) }.getOrNull()
        val local = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
        return settings?.perAppDataLimitsMb?.keys.orEmpty() +
            settings?.blockedApps.orEmpty() +
            local
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            val preview = runCatching { sessionRepository.previewChildEnabled() }
                .getOrDefault(false)
            if (preview != _state.value.previewChild) {
                _state.update { it.copy(previewChild = preview) }
            }
        }
        // rulesOn() reads DataStore, so this has to be a coroutine: calling it directly
        // from a plain fun does not compile, and the compile agent had been patching that
        // by hand.
        viewModelScope.launch {
        val rules = rulesOn()
        // From the stored document, not the snapshot field: on a cold start, and for ever
        // on a phone with no connection, that field is still the default and the line said
        // النت شغال with a green dot while the tunnel was cut.
        val live = runCatching { settingsRepository.cached(deviceId) }.getOrNull() ?: settings
        _state.update {
            val usage = permissions.hasUsageAccess()
            val vpnReady = vpnController.isPrepared()
            it.copy(
                // The status line needs to know whether there is anything to enforce before
                // it can say the protection is down rather than the internet is fine.
                // A quota counts only when it is really cutting: a phone with a monthly
                // quota and nothing else showed الحماية متوقفة from setup day until the
                // quota was spent, because the tunnel is deliberately not started until
                // something actually cuts.
                hasBlocks = rules.isNotEmpty() ||
                    // The parent's device-wide cut and a non-empty allowlist both put the
                    // tunnel up with no app rule behind them, and the green line said the
                    // internet was on while it was cut.
                    (live.cutMode == com.tarek.tekanet.data.model.CutMode.MANUAL &&
                        live.cutInternet) ||
                    live.whitelist.isNotEmpty() ||
                    live.foregroundOnly ||
                    (live.wifiQuotaEnabled && live.wifiQuotaMb > 0 &&
                        live.wifiQuotaAction == com.tarek.tekanet.data.model.QuotaAction.BLOCK_ALL &&
                        monthBytes >= live.wifiQuotaMb.toLong() * BYTES_PER_MB),
                onWifi = permissions.isOnWifi(),
                hasUsageAccess = usage,
                vpnPrepared = vpnReady,
                batteryOk = permissions.isIgnoringBatteryOptimizations(),
                notificationsOk = permissions.notificationsEnabled(),
                permissionsOk = usage && vpnReady,
            )
        }
        }
    }

    fun setDataNotices(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setDataNotices(enabled)
            _state.update { it.copy(dataNoticesEnabled = enabled) }
        }
    }

    private fun recomputeQuota() {
        // One quota: this device's own, the only one that is enforced.
        val quotaMb = if (settings.wifiQuotaEnabled) settings.wifiQuotaMb else 0
        val quotaBytes = if (quotaMb > 0) quotaMb.toLong() * BYTES_PER_MB else 0L
        val remaining = (quotaBytes - monthBytes).coerceAtLeast(0L)
        _state.update {
            it.copy(
                monthBytes = monthBytes,
                monthMeasured = monthMeasured,
                quotaBytes = quotaBytes,
                quotaEnabled = settings.wifiQuotaEnabled,
                remainingBytes = remaining,
            )
        }
    }

    /**
     * Measures the accuracy again, from a fresh read of the same two numbers.
     *
     * The card measures itself when the screen opens; this is only for a person who
     * wants the comparison taken again right now.
     */
    fun measureAccuracy() {
        refresh()
    }

    fun downloadUpdate() = updater.download()

    fun installUpdate() = updater.install()

    /** Forgets the family on this phone, so it can be paired again with a new code. */
    /**
     * Puts this phone back in the family's member list.
     *
     * The join's write is the only one that puts it there, and a phone that paired after
     * the last publish is in no list: until this lands, every read of the family's update
     * document is refused and no forced build reaches the phone.
     */
    fun retryMembersWrite() {
        viewModelScope.launch {
            val written = runCatching { familyRepository.retryMembersWrite() }.getOrDefault(false)
            _state.update { it.copy(membersWriteFailed = !written) }
        }
    }

    fun resetPairing() {
        viewModelScope.launch {
            runCatching { scheduler.stop() }
            // The updater is a singleton holding the gate: left watching, a phone that
            // reset pairing kept required = true and the forced screen was drawn over
            // onboarding until the process died.
            runCatching { updater.stop() }
            runCatching { sessionRepository.clearLocalState() }
            // The screen restarts on this flag, not on orphaned: the listener sets that one
            // whenever the family no longer has the phone, and recreating on it looped.
            _state.update { it.copy(orphaned = true, resetWiped = true) }
        }
    }

    fun openInstallSettings() {
        updater.openInstallSettings()
    }

    fun refreshUpdatePermission() = updater.refreshPermission()

    /** Asks for the family's published build again after a denied read. */
    fun retryUpdate() {
        if (familyId.isNotBlank()) updater.start(familyId)
    }

    fun startProtection() {
        // The tunnel publishes its own state when it is really up. Reading isActive in the
        // same breath as the request said الحماية متوقفة right after the tap, because
        // establish() has not run yet.
        // The line and the counts are re-read on the same beat: this runs every time the
        // screen comes back to the front, which is exactly after a block was set or lifted
        // on the apps page, and the status used to describe the list as it was when the
        // screen was first built.
        viewModelScope.launch {
            _state.update {
                it.copy(
                    blockedByChild = runCatching { preferences.childBlockedApps() }
                        .getOrDefault(emptySet()),
                )
            }
            refreshPermissions()
        }
        vpnController.rederiveSoon(VpnController.Reason.CHILD_BLOCKS)
    }

    private companion object {
        const val BYTES_PER_MB = 1_000_000L
        /** Icons are drawn for the tiles that exist now, not for every app at once. */
        const val MAX_ICON_TILES = 40
    }
}
