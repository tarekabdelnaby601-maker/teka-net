package com.tarek.tekanet.ui.parent

import kotlinx.coroutines.flow.first
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.AppInfo
import com.tarek.tekanet.data.model.CommandType
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.repository.AppInventoryRepository
import com.tarek.tekanet.data.repository.CommandRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.AppChart
import com.tarek.tekanet.domain.ChartPoint
import com.tarek.tekanet.domain.ChartRange
import com.tarek.tekanet.domain.Dates
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One app on one device: what it used today and over the last week and month, and every
 * rule the app already knows how to enforce for a single package.
 */
@HiltViewModel
class AppDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val inventoryRepository: AppInventoryRepository,
    private val commandRepository: CommandRepository,
    private val familyRepository: com.tarek.tekanet.data.remote.FamilyRepository,
) : ViewModel() {

    /** How many other child phones took the limit, or null before the parent asked. */
    val appliedToAll = MutableStateFlow<Int?>(null)

    /**
     * The same daily data limit on every other child phone that has this app. A rule never
     * lands on a phone without the app, or on one whose settings cannot be read.
     */
    fun applyLimitToAll() {
        val mb = _state.value.settings.perAppDataLimitsMb[packageName] ?: return
        if (familyId.isBlank()) return
        save()
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch {
            var done = 0
            runCatching {
                familyRepository.observeDevices(familyId).first()
                    .filter { it.deviceId != deviceId && it.role == com.tarek.tekanet.data.model.DeviceRole.CHILD }
                    .forEach { device ->
                        runCatching {
                            val apps = inventoryRepository.inventoryOnce(familyId, device.deviceId)?.apps.orEmpty()
                            if (apps.none { it.packageName == packageName }) return@runCatching
                            val old = settingsRepository.read(familyId, device.deviceId) ?: return@runCatching
                            settingsRepository.write(
                                familyId,
                                device.deviceId,
                                old.copy(
                                    perAppDataLimitsMb = old.perAppDataLimitsMb + (packageName to mb),
                                    perAppDataLimitsEnabled = true,
                                ),
                                changedKeys = setOf("perAppDataLimitsMb", "perAppDataLimitsEnabled"),
                            )
                            runCatching {
                                commandRepository.send(familyId, device.deviceId, CommandType.RELOAD_SETTINGS)
                            }
                            done++
                        }
                    }
            }
            appliedToAll.value = done
        }
    }

    val deviceId: String = savedStateHandle.get<String>("deviceId").orEmpty()
    val packageName: String = savedStateHandle.get<String>("packageName").orEmpty()

    data class UiState(
        val loading: Boolean = true,
        val settingsLoaded: Boolean = false,
        val settings: DeviceSettings = DeviceSettings(),
        val info: AppInfo? = null,
        val png: String? = null,
        val today: UsageDay? = null,
        /** Over today's own cap: the phone stopped it, and it is not the parent's to lift. */
        val capBlocked: Boolean = false,
        val bytes7: Long = 0L,
        val bytes30: Long = 0L,
        /** A day in the window for this app at all: no row is not a measured zero. */
        val weekHasRow: Boolean = false,
        val monthHasRow: Boolean = false,
        /** Whether the history read succeeded: 0 for a failed read was a measured zero. */
        val historyMeasured: Boolean = false,
        val lastUsedDate: String? = null,
        /** The span the chart shows, the bars for it, and their total. */
        val range: ChartRange = ChartRange.WEEK,
        val chart: List<ChartPoint> = emptyList(),
        val chartTotal: Long = 0L,
        val saving: Boolean = false,
        val saved: Boolean = false,
        /** Something was changed here and has not been written yet. */
        val dirty: Boolean = false,
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    /**
     * This app's bytes per day, from the phone's own cache of days it has already synced.
     *
     * The chart never reads the network: the 30 days this page fetches on open land in
     * that cache, and the year is whatever of it is stored. A month the cache has never
     * seen stays at zero, which is the honest answer and costs nothing.
     */
    private var chartDays: Map<String, Long> = emptyMap()

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            if (familyId.isBlank() || deviceId.isBlank() || packageName.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            viewModelScope.launch {
                inventoryRepository.observeInventory(familyId, deviceId)
                    .catch { }
                    .collect { inventory ->
                        _state.update {
                            it.copy(info = inventory?.apps?.firstOrNull { app -> app.packageName == packageName })
                        }
                    }
            }
            viewModelScope.launch {
                inventoryRepository.observeIcons(deviceId)
                    .catch { }
                    .collect { icons ->
                        _state.update { it.copy(png = icons.firstOrNull { icon -> icon.packageName == packageName }?.png) }
                    }
            }
            viewModelScope.launch {
                usageRepository.observeDay(familyId, deviceId, com.tarek.tekanet.core.TrustedClock.dayKey())
                    .catch { }
                    .collect { day ->
                        // The cap is decided from the same pure rule the service cuts on,
                        // from today's own bytes for this app.
                        val cap = runCatching {
                            com.tarek.tekanet.domain.AppLimits.blocked(
                                settings = _state.value.settings,
                                bytesByPackage = day?.apps
                                    ?.associate { app -> app.packageName to app.totalBytes }
                                    .orEmpty(),
                            ).containsKey(packageName)
                        }.getOrDefault(false)
                        _state.update { it.copy(today = day, capBlocked = cap && it.settings.homeSsid.isBlank()) }
                    }
            }
            loadHistory()
            // The chart's own source: the days this phone has already stored for the app.
            viewModelScope.launch {
                usageRepository.observeAppHistory(deviceId, packageName, HISTORY_DAYS)
                    .catch { }
                    .collect { history ->
                        chartDays = history.associate { row ->
                            row.date to (row.wifiBytes)
                        }
                        rebuildChart()
                    }
            }
            viewModelScope.launch {
                runCatching { inventoryRepository.refreshIcons(familyId, deviceId, listOf(packageName)) }
            }
            settingsRepository.observe(familyId, deviceId)
                .catch { }
                .collect { settings ->
                    _state.update {
                        it.copy(
                                settings = if (it.dirty) it.settings else settings,
                                loading = false,
                                settingsLoaded = true,
                            )
                    }
                }
        }
    }

    /** 7 and 30 day totals for this one app, plus the last day it was used at all. */
    private fun loadHistory() {
        viewModelScope.launch {
            val read = runCatching {
                usageRepository.fetchRecent(familyId, deviceId, 30, Dates.daysAgoKey(29))
            }
            val days = read.getOrDefault(emptyList())
            val byDate = days.sortedBy { it.date }
            // By date, not by row: a document only exists for a day the phone reported, so
            // "the last seven rows" could reach back a month and call it a week.
            // Null when the app has no row in the window at all: printing 0 بايت for a
            // week nobody measured is a number, not an absence.
            fun slice(range: Int): Long? {
                val from = Dates.daysAgoKey(range - 1)
                var bytes = 0L
                var seen = false
                byDate.forEach { day ->
                    if (day.date < from) return@forEach
                    val app = day.apps.firstOrNull { it.packageName == packageName } ?: return@forEach
                    seen = true
                    bytes += app.totalBytes
                }
                return if (seen) bytes else null
            }
            val week = slice(7)
            val month = slice(30)
            val lastUsed = byDate.lastOrNull { day ->
                day.apps.any { app -> app.packageName == packageName && (app.totalBytes > 0L || app.foregroundMillis > 0L) }
            }?.date
            _state.update {
                it.copy(
                    bytes7 = week ?: 0L,
                    bytes30 = month ?: 0L,
                    weekHasRow = week != null,
                    monthHasRow = month != null,
                    // From the read, not from reaching this line: a network failure
                    // printed 0 بايت and "لسه ما استخدمش" for a week nobody had read.
                    historyMeasured = read.isSuccess,
                    lastUsedDate = lastUsed,
                )
            }
        }
    }

    /** A span was picked. The bars are rebuilt from the cache already in hand. */
    fun selectRange(range: ChartRange) {
        if (_state.value.range == range) return
        _state.update { it.copy(range = range) }
        rebuildChart()
        fetchSpan(range)
    }

    /**
     * Reads the chosen span from the family's documents once.
     *
     * The chart was drawn from the local cache alone, which only ever held the days this
     * phone had already opened: the month view was a handful of bars and the year view was
     * empty for anything older than this session.
     */
    private fun fetchSpan(range: ChartRange) {
        if (familyId.isBlank() || deviceId.isBlank()) return
        val days = when (range) {
            ChartRange.WEEK -> 7
            ChartRange.MONTH -> 30
            ChartRange.YEAR -> HISTORY_DAYS
        }
        if (days <= (spansFetched[range] ?: 0)) return
        spansFetched[range] = days
        viewModelScope.launch {
            runCatching {
                usageRepository.fetchRecent(familyId, deviceId, days, Dates.daysAgoKey(days - 1))
            }
        }
    }

    /** How many days each span has already been read for, so it is read once. */
    private val spansFetched = mutableMapOf<ChartRange, Int>()

    /** The bars for the chosen span, oldest first, from days already stored. */
    private fun rebuildChart() {
        val points = AppChart.series(_state.value.range, chartDays)
        _state.update { it.copy(chart = points, chartTotal = points.sumOf { point -> point.bytes }) }
    }

    /**
     * Reads the device's settings from the family's document.
     *
     * It used to read the local cache, which returns defaults when there is nothing
     * cached: the page then showed those defaults as the phone's settings, and a later
     * save diffed them against the live document and turned the child's real quota or
     * blocking off. settingsLoaded stays false when the read fails, which is what stops a
     * save from writing anything.
     */
    fun retry() {
        if (familyId.isBlank() || deviceId.isBlank()) return
        // The history as well: retry used to re-read the settings only, so a page whose
        // numbers had failed stayed wrong after the tap.
        loadHistory()
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { settingsRepository.read(familyId, deviceId) }
                .onSuccess { settings ->
                    if (settings == null) {
                        _state.update { it.copy(loading = false, error = null) }
                    } else {
                        _state.update {
                            it.copy(
                                settings = if (it.dirty) it.settings else settings,
                                loading = false,
                                settingsLoaded = true,
                            )
                        }
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = error.toUiText()) }
                }
        }
    }

    /** The keys this screen changed, so the save writes them and nothing else. */
    private val touchedKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** One background save at a time: ON_PAUSE and ON_STOP both fire, and both wrote. */
    private val backgroundSave = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun takeTouched(): Set<String> = synchronized(touchedKeys) { touchedKeys.toSet() }

    /** Clears only the keys that were written, so an edit made meanwhile stays unsaved. */
    private fun clearTouched(taken: Set<String>) = synchronized(touchedKeys) {
        touchedKeys.removeAll(taken)
    }


    fun edit(transform: (DeviceSettings) -> DeviceSettings) {
        _state.update { current ->
            val next = transform(current.settings)
            touchedKeys.addAll(next.changedFrom(current.settings).keys)
            current.copy(settings = next, saved = false, dirty = true)
        }
    }

    /** Cut this app off the network entirely, whatever else is switched on. */
    fun setBlocked(blocked: Boolean) {
        // A cap that stopped the app today is the phone's, not the parent's: writing a
        // parent block over it turned a one-day stop into a permanent one that survived
        // midnight, from a single tap on a switch that was already off.
        if (_state.value.capBlocked) return
        edit { settings ->
            val list = if (blocked) {
                settings.blockedApps + packageName
            } else {
                settings.blockedApps - packageName
            }
            settings.copy(blockedApps = list.distinct())
        }
    }


    fun setAlwaysAllowed(allowed: Boolean) = edit { settings ->
        val list = if (allowed) settings.whitelist + packageName else settings.whitelist - packageName
        settings.copy(whitelist = list.distinct())
    }

    fun setDataLimit(mb: Int) = edit { settings ->
        val limits = settings.perAppDataLimitsMb.toMutableMap()
        if (mb <= 0) limits.remove(packageName) else limits[packageName] = mb
        settings.copy(perAppDataLimitsMb = limits, perAppDataLimitsEnabled = limits.isNotEmpty())
    }

    fun save(onSaved: (() -> Unit)? = null) {
        if (!_state.value.settingsLoaded) {
            onSaved?.invoke()
            return
        }
        if (familyId.isBlank() || deviceId.isBlank()) {
            onSaved?.invoke()
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                // Only the keys this screen touched: its copy of the settings is from the
                // moment it opened, and writing the whole of it put stale values back over
                // whatever another screen changed in between.
                val taken = takeTouched()
                settingsRepository.write(
                    familyId,
                    deviceId,
                    _state.value.settings,
                    changedKeys = taken,
                )
                clearTouched(taken)
                // Refused reload is not a failed save: the settings are written, and an
                // exception here showed an error with the change already stored.
                runCatching { commandRepository.send(familyId, deviceId, CommandType.RELOAD_SETTINGS) }
                _state.update {
                    it.copy(saving = false, saved = true, dirty = takeTouched().isNotEmpty())
                }
                onSaved?.invoke()
            } catch (error: Throwable) {
                _state.update { it.copy(saving = false, error = error.toUiText()) }
            }
        }
    }


    /**
     * Saves from a scope that outlives this view model.
     *
     * The app lock is drawn on pause, which cuts the graph and clears this view model with
     * it, so a write launched on [viewModelScope] was cancelled by the very lock that
     * arrived right after it: the switch went back to whatever the document said and the
     * parent saw a change that had never been written.
     */
    fun saveFromBackground() {
        if (!_state.value.settingsLoaded || !_state.value.dirty) return
        val keys = takeTouched()
        if (keys.isEmpty() || familyId.isBlank() || deviceId.isBlank()) return
        // Pause and stop both call this, and the second call has nothing left to write.
        if (!backgroundSave.compareAndSet(false, true)) return
        val snapshot = _state.value.settings
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch {
            try {
                runCatching {
                    settingsRepository.write(familyId, deviceId, snapshot, changedKeys = keys)
                }.onSuccess {
                    clearTouched(keys)
                    // Written is saved: the page must not keep offering to save it - but an
                    // edit made while this write was in flight is still unsaved.
                    _state.update { it.copy(saved = true, dirty = takeTouched().isNotEmpty()) }
                    runCatching { commandRepository.send(familyId, deviceId, CommandType.RELOAD_SETTINGS) }
                }
            } finally {
                backgroundSave.set(false)
            }
        }
    }

    /**
     * Leaves the page, writing first if anything was changed.
     *
     * The switch was already flipped on screen and only written from the save button, so
     * going back left the child with its internet while the parent had seen it off.
     */
    fun saveAndExit(onDone: () -> Unit) {
        if (!_state.value.dirty) {
            onDone()
            return
        }
        save(onSaved = onDone)
    }

    private companion object {
        /** A year and a day: enough rows for the year view, still one local query. */
        const val HISTORY_DAYS = 366
    }
}
