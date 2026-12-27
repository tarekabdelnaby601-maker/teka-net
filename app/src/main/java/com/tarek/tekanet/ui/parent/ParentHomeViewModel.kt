package com.tarek.tekanet.ui.parent

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.AppConstants
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.isCurrentToday
import com.tarek.tekanet.data.model.DeviceAlert
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.CommandRepository
import com.tarek.tekanet.data.repository.ParentUnlockState
import com.tarek.tekanet.data.repository.AlertRepository
import com.tarek.tekanet.data.repository.BlockReconciler
import com.tarek.tekanet.data.repository.PinRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.AppRollup
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.Limits
import com.tarek.tekanet.ui.components.Bar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ParentHomeViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val sessionRepository: SessionRepository,
    private val usageRepository: UsageRepository,
    private val alertRepository: AlertRepository,
    private val commandRepository: CommandRepository,
    private val unlockState: ParentUnlockState,
    private val blockReconciler: BlockReconciler,
    private val pinRepository: PinRepository,
    private val appUpdater: com.tarek.tekanet.domain.AppUpdater,
    private val pickerHold: com.tarek.tekanet.data.repository.PickerHold,
    private val publishRunner: com.tarek.tekanet.data.repository.PublishRunner,
    private val deviceSettings: com.tarek.tekanet.data.repository.SettingsRepository,
    private val childBlocks: com.tarek.tekanet.data.repository.ChildBlockRepository,
) : ViewModel() {

    /** Cuts or restores the Wi-Fi of every child phone. The answer is how many were written. */
    fun setAllCut(cut: Boolean, only: String? = null) {
        val family = familyId ?: return
        val children = devices.filter {
            it.role == com.tarek.tekanet.data.model.DeviceRole.CHILD &&
                (only == null || it.deviceId == only)
        }
        viewModelScope.launch {
            var done = 0
            val written = mutableListOf<String>()
            _state.update { it.copy(allCutResult = null, allCutArrived = null) }
            children.forEach { child ->
                runCatching {
                    val old = deviceSettings.read(family, child.deviceId) ?: return@runCatching
                    val next = if (cut) {
                        old.copy(cutMode = com.tarek.tekanet.data.model.CutMode.MANUAL, cutInternet = true)
                    } else {
                        old.copy(cutMode = com.tarek.tekanet.data.model.CutMode.AUTO, cutInternet = false)
                    }
                    deviceSettings.write(
                        family,
                        child.deviceId,
                        next,
                        changedKeys = setOf("cutMode", "cutInternet"),
                    )
                    done++
                    written += child.deviceId
                }
            }
            _state.update { it.copy(allCutResult = done to children.size) }
            refresh()
            // Together, not one after another: one phone that is off must not hold the rest.
            val arrived = kotlinx.coroutines.coroutineScope {
                written.map { id ->
                    async {
                        runCatching {
                            commandRepository.sendAndConfirm(
                                family,
                                id,
                                com.tarek.tekanet.data.model.CommandType.RELOAD_SETTINGS,
                            )
                        }.getOrDefault(false)
                    }
                }.awaitAll().count { it }
            }
            _state.update { it.copy(allCutArrived = arrived) }
        }
    }


    /** A publish picker is open: the code lock waits until the app resumes. */
    fun beginPick() {
        pickerHold.picker = true
    }

    /** The notification permission dialog is up: the code lock waits for it too. */
    fun beginDialog() {
        pickerHold.dialog = true
    }

    data class DeviceCard(
        val device: DeviceDoc,
        val todayBytes: Long,
        /** False when today's row is missing or old: the tile says so, not "0". */
        val todayMeasured: Boolean = true,
        /** Cut off on purpose, which must never look like merely being offline. */
        val cut: Boolean = false,
        /** This month's bytes, or null when the phone has not reported this month. */
        val monthBytes: Long? = null,
    )

    data class UiState(
        val loading: Boolean = true,
        val familyName: String = "",
        /** Apps the children paused themselves; null when a list could not be read. */
        val selfPaused: Int? = null,
        val rangeDays: Int = 7,
        val devices: List<DeviceCard> = emptyList(),
        val todayWifi: Long = 0L,
        val todayMeasured: Boolean = false,
        val bars: List<Bar> = emptyList(),
        /** The package the family pays for, in MB. The parent's number, never enforced. */
        val packageMb: Int = 0,
        /** What the phones measured this month, in MB, including the parent's own. */
        val measuredMb: Double = 0.0,
        /**
         * The same figure in bytes.
         *
         * The card formatted whole megabytes derived from the Double, so 1.9 MB printed as
         * 1 MB and the dashboard and the package screen disagreed on one number.
         */
        val measuredBytes: Long = 0L,
        /** Any phone has a row for this month at all: without it the total is not zero,
         *  it is unread. */
        val monthMeasured: Boolean = false,
        /** False when the parent's own phone cannot be measured, so the total is short. */
        val parentMeasured: Boolean = false,
        val parentUsageGranted: Boolean = true,
        /** A usage read failed: the numbers shown are the last ones that arrived. */
        val readFailed: Boolean = false,
        val forecastDate: String? = null,
        val topApps: List<AppUsage> = emptyList(),
        /** Heaviest apps this week, each with the name of the phone it ran on. */
        val homeApps: List<Pair<AppUsage, String>> = emptyList(),
        val alerts: List<DeviceAlert> = emptyList(),
        val categories: Map<com.tarek.tekanet.data.model.AppCategory, Long> = emptyMap(),
        val error: UiText? = null,
        val publishingUpdate: Boolean = false,
        val forceUpdate: Boolean = false,
        val pinDraft: String = "",
        val pinSaved: Boolean = false,
        val pinError: UiText? = null,
        val updatePublished: Boolean = false,
        val updateError: UiText? = null,
        /** This phone is showing the child side, for trying it without a second device. */
        val previewChild: Boolean = false,
        /** The last code that was refused, so the dialog can say why it stayed open. */
        val previewCodeRejected: Boolean = false,
        /** Devices written by the last cut-all or restore-all, out of how many. */
        val allCutResult: Pair<Int, Int>? = null,
        /** How many of those confirmed, or null while still waiting. */
        val allCutArrived: Int? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String? = null
    private var parentDeviceId: String = ""
    private var devices: List<DeviceDoc> = emptyList()
    private var usageByDevice: Map<String, List<UsageDay>> = emptyMap()
    private var lastFetch = 0L
    private var lastReconcile = 0L
    private var parentSettings: DeviceSettings = DeviceSettings()
    private var usageJob: Job? = null

    // Below every property it reads: these collectors run at once, inside the constructor.
    init {
        // What the last publish did, followed rather than read once: the code lock may clear
        // this view model before the upload finishes, and the next screen that opens takes
        // the outcome from the runner and clears it as it shows it.
        viewModelScope.launch {
            publishRunner.publishing.collect { running ->
                _state.update { it.copy(publishingUpdate = running) }
            }
        }
        viewModelScope.launch {
            publishRunner.outcome.collect { outcome ->
                if (outcome == null) return@collect
                // Only the screen that claimed it shows it: the dashboard and the update
                // screen can both be alive when the answer lands.
                if (!publishRunner.consume(outcome)) return@collect
                _state.update {
                    if (outcome.error == null) {
                        it.copy(
                            publishingUpdate = false,
                            updatePublished = true,
                            forceUpdate = false,
                        )
                    } else {
                        it.copy(
                            publishingUpdate = false,
                            updateError = outcome.error.toUiText(),
                        )
                    }
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            val on = runCatching { sessionRepository.previewChildEnabled() }.getOrDefault(false)
            _state.update { it.copy(previewChild = on) }
        }
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId
            parentDeviceId = session.deviceId
            _state.update { it.copy(familyName = session.familyName.orEmpty()) }
            val id = session.familyId
            if (id.isNullOrBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            collectDevices(id)
            collectAlerts(id)
            // A recovered parent's own device document can fail to be written, and nothing
            // said so: the phone then has no own usage, no month total and no row in the
            // package breakdown. Retried every time the dashboard opens.
            runCatching {
                familyRepository.retryParentDevice(
                    id,
                    session.familyName.orEmpty(),
                    session.deviceLabel,
                )
            }
        }
    }

    private fun collectDevices(familyId: String) {
        viewModelScope.launch {
            familyRepository.observeDevices(familyId)
                .catch { error -> _state.update { it.copy(error = error.toUiText()) } }
                .collect { list ->
                    devices = list
                    recompute()
                    if (System.currentTimeMillis() - lastFetch > REFRESH_TTL_MILLIS) refresh()
                }
        }
    }

    private fun collectAlerts(familyId: String) {
        viewModelScope.launch {
            alertRepository.observeRecent(familyId)
                .catch { }
                .collect { alerts -> _state.update { it.copy(alerts = alerts) } }
        }
    }

    fun refresh(force: Boolean = true) {
        val familyId = familyId ?: return
        if (!force && System.currentTimeMillis() - lastFetch < REFRESH_TTL_MILLIS) return
        if (usageJob?.isActive == true) return
        usageJob = viewModelScope.launch {
            val today = com.tarek.tekanet.core.TrustedClock.dayKey()
            val from = Dates.daysAgoKey(HISTORY_DAYS - 1)
            val collected = mutableMapOf<String, List<UsageDay>>()
            if (usageByDevice.isEmpty()) {
                usageByDevice = devices.associate { device ->
                    device.deviceId to runCatching {
                        usageRepository.fetchRecent(
                            familyId, device.deviceId, HISTORY_DAYS, from,
                            source = com.google.firebase.firestore.Source.CACHE,
                        )
                    }.getOrDefault(emptyList())
                }.filterValues { it.isNotEmpty() }
                if (usageByDevice.isNotEmpty()) recompute()
            }
            var failed = false
            val reads = devices.map { device ->
                async {
                    device to runCatching {
                        usageRepository.fetchRecent(familyId, device.deviceId, HISTORY_DAYS, from)
                    }.getOrNull()
                }
            }.awaitAll()
            reads.forEach { (device, days) ->
                // A failed read keeps what was already on screen. Replacing it with an
                // empty list rendered "the family used nothing today", which is a lie a
                // bad connection tells very easily.
                if (days == null) {
                    failed = true
                    usageByDevice[device.deviceId]?.let { collected[device.deviceId] = it }
                } else {
                    collected[device.deviceId] = days
                }
            }
            usageByDevice = collected
            _state.update { it.copy(readFailed = failed) }
            lastFetch = System.currentTimeMillis()
            recompute()
            val paused = devices.filter { it.role == com.tarek.tekanet.data.model.DeviceRole.CHILD }
                .map { device -> async { childBlocks.fetch(familyId, device.deviceId)?.size } }
                .awaitAll()
            _state.update {
                it.copy(selfPaused = if (paused.any { n -> n == null }) null else paused.filterNotNull().sum())
            }
            // A rule for an app the phone no longer has is dropped here, not left to the
            // tunnel to ignore. Twice a day is enough: the list changes when a person
            // installs something, and every check costs one read per phone.
            if (System.currentTimeMillis() - lastReconcile > RECONCILE_TTL_MILLIS) {
                lastReconcile = System.currentTimeMillis()
                runCatching { blockReconciler.reconcile(familyId, devices) }
            }
        }
    }

    fun setRange(days: Int) {
        _state.update { it.copy(rangeDays = days) }
        recompute()
    }

    private fun recompute() {
        val rangeDays = _state.value.rangeDays
        val today = com.tarek.tekanet.core.TrustedClock.dayKey()
        val todayDays = devices
            .filter { it.role == com.tarek.tekanet.data.model.DeviceRole.CHILD }
            .mapNotNull { device ->
                usageByDevice[device.deviceId]?.firstOrNull { it.date == today }
            }

        // The dashboard's device tiles are the phones being watched. The parent's own
        // phone is measured too now, but it is the controller: it has no tile, no cut and
        // no quota, and it appears only in the package breakdown.
        val monitored = devices.filter { it.role == com.tarek.tekanet.data.model.DeviceRole.CHILD }
        // The trusted clock: lastSeenAt is written with a server timestamp, so a phone whose
        // own clock is ahead read every device as offline and a slow one kept a dead device
        // online for ever.
        val now = com.tarek.tekanet.core.TrustedClock.now()
        val cards = monitored.map { device ->
            val day = usageByDevice[device.deviceId]?.firstOrNull { it.date == today }
            DeviceCard(
                // Presence is judged now, not when the document was read: a phone that
                // stops reporting kept a green "متصل" for as long as this screen stayed
                // open, because nothing re-read the snapshot.
                device = device.copy(
                    online = device.lastSeenAt > 0L && now - device.lastSeenAt < ONLINE_WINDOW_MILLIS,
                ),
                todayBytes = day?.totalBytes ?: 0L,
                todayMeasured = day.isCurrentToday(),
                cut = device.settings.cutMode == CutMode.MANUAL && device.settings.cutInternet,
                monthBytes = device.monthBytes.takeIf {
                    com.tarek.tekanet.domain.MonthCoverage.isShowable(
                        device.monthKey,
                        com.tarek.tekanet.core.TrustedClock.monthKey(),
                        device.monthDays,
                    )
                },
            )
        }

        // The chart used every device while the tiles above it showed only the watched
        // phones, so the parent's own phone was in the bars and nowhere else on the page.
        val bars = (rangeDays - 1 downTo 0).map { offset ->
            val key = Dates.daysAgoKey(offset)
            val days = monitored.mapNotNull { device ->
                usageByDevice[device.deviceId]?.firstOrNull { it.date == key }
            }
            Bar(
                // A weekday plus a day does not fit a 30-day bar; the day number does.
                label = if (rangeDays > 7) Dates.dayOfMonth(key) else Dates.shortLabel(key),
                wifi = days.sumOf { it.wifiBytes },
                // The same rule as the day's total above: a day counts as measured only
                // when every watched phone reported it, so a bar and the number under the
                // hero never disagree about which days are complete.
                measured = monitored.isNotEmpty() && days.size == monitored.size,
            )
        }

        val parentDevice = devices.firstOrNull { it.deviceId == parentDeviceId }
        if (parentDevice != null) parentSettings = parentDevice.settings

        val monthDays = devices.flatMap { usageByDevice[it.deviceId].orEmpty() }
        // Two different numbers, kept apart on purpose: the package is what the parent
        // says the line is, and the measured total is what the phones counted. Nothing
        // adds them, nothing treats one as the other, and the card says which is which.
        val packageMb = parentSettings.packageMb
        // Only the phones whose number belongs to this month. On the 1st the rest still
        // carry last month's figure, and the dashboard counted it as this month's use.
        val thisMonth = com.tarek.tekanet.core.TrustedClock.monthKey()
        // The same test the package card, the hub and the stats card use: a phone with no
        // row at all this month is not a zero in the family total, and the dashboard used
        // to sum it while the other three screens left it out.
        val showable = devices.filter {
            com.tarek.tekanet.domain.MonthCoverage.isShowable(it.monthKey, thisMonth, it.monthDays)
        }
        val measuredBytes = showable.sumOf { it.monthBytes }
        val measuredMb = measuredBytes / 1_000_000.0
        // The permission is the honest test: without it this phone measures nothing, so
        // the total is short and the card says so instead of quietly understating.
        val parentMeasured = parentDevice?.usageAccessGranted ?: false
        // The month's bytes come from each phone's own counter, the one it cuts on. Summing
        // the stored days instead made the dashboard and the phone disagree on the 3rd.
        val lastWeek = monthDays.filter { it.date >= Dates.daysAgoKey(6) }
        // Divided by the days actually present, not by seven: two days of history divided
        // by seven made every forecast months away.
        val daysPresent = lastWeek.map { it.date }.distinct().size.coerceAtLeast(1)
        val dailyAverage = lastWeek.sumOf { it.totalBytes } / (1_000_000.0) / daysPresent
        // Only the watched phones: the card could list an app used solely on the parent's
        // own phone, which has no tile and no bar on this page.
        val rangeDaysList = monitored.flatMap { device -> usageByDevice[device.deviceId].orEmpty() }
            .filter { it.date >= Dates.daysAgoKey(rangeDays - 1) }

        _state.update {
            it.copy(
                loading = false,
                devices = cards,
                // The tiles say "not measured" for a phone that has not sent today; the
                // biggest number on the page must not say 0 for the same phone.
                todayWifi = todayDays.sumOf { day -> day.wifiBytes },
                // Measured only when every watched phone has a current row for today: the
                // hero sums whatever arrived, and calling that measured while a phone was
                // missing understated the family's day.
                todayMeasured = monitored.isNotEmpty() && monitored.all { device ->
                    todayDays.any { day -> day.deviceId == device.deviceId && day.isCurrentToday() }
                },
                bars = bars,
                packageMb = packageMb,
                measuredMb = measuredMb,
                measuredBytes = measuredBytes,
                monthMeasured = showable.isNotEmpty(),
                parentMeasured = parentMeasured,
                parentUsageGranted = parentDevice?.usageAccessGranted ?: false,
                forecastDate = Limits.forecastDate(packageMb, measuredMb, dailyAverage),
                topApps = AppRollup.topApps(rangeDaysList, 5),
                categories = com.tarek.tekanet.domain.AppRollup.byCategory(rangeDaysList),
                homeApps = monitored.flatMap { device ->
                    AppRollup.topApps(rangeDaysList.filter { it.deviceId == device.deviceId }, 5)
                        .map { it to device.displayName }
                }.sortedByDescending { it.first.totalBytes }.take(6),
            )
        }
    }

    /** Parent phone: publish a picked APK for every device in the family. */
    fun publishUpdate(uri: Uri) {
        val familyId = familyId
        if (familyId.isNullOrBlank()) {
            // The picker result can arrive after a process kill, when the family id has not
            // been read yet. It used to return silently: the picked file vanished with no
            // word on screen.
            _state.update { it.copy(updateError = UiText.Res(R.string.update_publish_no_family)) }
            return
        }
        val forced = _state.value.forceUpdate
        _state.update { it.copy(publishingUpdate = true, updatePublished = false, updateError = null) }
        // Through the app's own runner: the code lock clears this view model on the way back
        // from the picker, and an upload started on viewModelScope was cancelled by it. The
        // outcome and the "still uploading" flag both come back through the runner, so the
        // screen that shows them is whichever one is alive when they land.
        publishRunner.publish(familyId, uri, forced = forced)
    }

    fun setForceUpdate(force: Boolean) = _state.update { it.copy(forceUpdate = force) }

    fun setPinDraft(value: String) {
        val digits = value.filter(Char::isDigit).take(AppConstants.PIN_MAX_LENGTH)
        _state.update { it.copy(pinDraft = digits, pinSaved = false, pinError = null) }
    }

    /** Sets the parent code again, for a parent who cleared a forgotten one. */
    fun savePin() {
        val pin = _state.value.pinDraft
        if (pin.length !in AppConstants.PIN_MIN_LENGTH..AppConstants.PIN_MAX_LENGTH) {
            _state.update { it.copy(pinError = UiText.Res(R.string.create_error_pin_length)) }
            return
        }
        viewModelScope.launch {
            runCatching { pinRepository.setPin(pin) }
                .onSuccess {
                    // A code set here has to start locking the app now, not at the next
                    // relaunch: the gate and the graph read this flag.
                    unlockState.setHasCode(true)
                    _state.update { it.copy(pinDraft = "", pinSaved = true, pinError = null) }
                }
                .onFailure { error -> _state.update { it.copy(pinError = error.toUiText()) } }
        }
    }



    fun lock() = unlockState.lock()

    /**
     * The parent's own phone is never gated, so it never got the update screen either: a
     * newer build sat on the family's document with nowhere on this phone to install it.
     */
    val updateState: StateFlow<com.tarek.tekanet.domain.AppUpdater.State> = appUpdater.state

    fun downloadOwnUpdate() = appUpdater.download()

    fun installOwnUpdate() {
        appUpdater.install()
    }

    fun openOwnUpdateSettings() = appUpdater.openInstallSettings()

    fun refreshOwnUpdatePermission() = appUpdater.refreshPermission()

    /** A system picker is open: the parent's re-lock waits until it closes. */
    /**
     * Flips this phone between the parent's side and the child's, behind the control code.
     *
     * Nothing about the family is touched: the role in storage, the device document and the
     * account stay as they are, and turning it off restores the parent side exactly. The
     * code is asked for in both directions, because leaving the preview is a parent action
     * too.
     */
    fun setPreviewChild(on: Boolean, code: String) {
        viewModelScope.launch {
            // Throttled, like the lock screen: the preview is the same lock, and a phone
            // left on this dialog accepted four digits as fast as they could be typed.
            val verdict = runCatching { pinRepository.verifyThrottled(code.trim()) }
                .getOrDefault(com.tarek.tekanet.data.repository.PinRepository.AppLockVerdict.Wrong(0L, 0))
            if (verdict !is com.tarek.tekanet.data.repository.PinRepository.AppLockVerdict.Correct) {
                _state.update { it.copy(previewCodeRejected = true) }
                return@launch
            }
            runCatching { sessionRepository.setPreviewChild(on) }
            _state.update { it.copy(previewChild = on, previewCodeRejected = false) }
        }
    }

    /** Clears the refusal so the next attempt starts from a clean dialog. */
    fun clearPreviewCodeError() {
        _state.update { it.copy(previewCodeRejected = false) }
    }





    private companion object {
        const val HISTORY_DAYS = 30
        const val REFRESH_TTL_MILLIS = 5 * 60 * 1000L
        const val RECONCILE_TTL_MILLIS = 2 * 60 * 60 * 1000L
        const val ONLINE_WINDOW_MILLIS = 20L * 60L * 1000L
    }
}
