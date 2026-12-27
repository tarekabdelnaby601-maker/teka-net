package com.tarek.tekanet.ui.child

import com.tarek.tekanet.domain.enforcedBlocks
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.local.db.AppUsageEntity
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.repository.ChildBlockRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.data.usage.AppCatalog
import com.tarek.tekanet.data.usage.AppIconRenderer
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.domain.AppBlockState
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.AppChart
import com.tarek.tekanet.domain.ChartPoint
import com.tarek.tekanet.domain.ChartRange
import com.tarek.tekanet.domain.AppLimits
import com.tarek.tekanet.service.vpn.VpnController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import com.tarek.tekanet.core.retryWithBackoff
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One app on the child's own phone: what it used, when it was last used, and whether its
 * internet is cut, with the reason when a data cap caused it.
 */
@HiltViewModel
class ChildAppDetailViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val childBlockRepository: ChildBlockRepository,
    private val preferences: AppPreferences,
    private val catalog: AppCatalog,
    private val iconRenderer: AppIconRenderer,
    private val usageCollector: UsageCollector,
    private val vpnController: VpnController,
    private val monitoringScheduler: com.tarek.tekanet.service.MonitoringScheduler,
) : ViewModel() {

    val packageName: String = savedStateHandle.get<String>("packageName").orEmpty()

    data class UiState(
        val label: String = "",
        val icon: String? = null,
        val todayBytes: Long = 0L,
        /** Whether today's row existed at all: 0 بايت was a measurement never made. */
        val todayMeasured: Boolean = false,
        val weekBytes: Long = 0L,
        val monthBytes: Long = 0L,
        /** A week with no rows at all is not a measured zero, like today. */
        val weekMeasured: Boolean = false,
        val monthMeasured: Boolean = false,
        val lastSeen: String? = null,
        val blocked: Boolean = false,
        val lockedByParent: Boolean = false,
        val reason: com.tarek.tekanet.core.UiText? = null,
        /** The span the chart shows, the bars for it, and their total. */
        val range: ChartRange = ChartRange.WEEK,
        val chart: List<ChartPoint> = emptyList(),
        val chartTotal: Long = 0L,
        val loading: Boolean = true,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    private var deviceId: String = ""
    private var settings: DeviceSettings = DeviceSettings()
    private var childBlocked: Set<String> = emptySet()

    /** This app's bytes per day, from the phone's own stored days. */
    private var chartDays: Map<String, Long> = emptyMap()

    private val blockState: AppBlockState
        get() = AppBlockState(parentBlocked = settings.enforcedBlocks(), childBlocked = childBlocked)

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            deviceId = session.deviceId
            if (packageName.isBlank() || deviceId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            childBlocked = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
            val label = withContext(Dispatchers.IO) {
                runCatching { catalog.label(packageName) }.getOrDefault(packageName)
            }
            _state.update {
                it.copy(
                    label = label,
                    blocked = blockState.isBlocked(packageName),
                    lockedByParent = blockState.lockedByParent(packageName),
                )
            }
            viewModelScope.launch {
                val png = runCatching { iconRenderer.pngBase64(packageName, preferredSize = 96) }.getOrNull()
                _state.update { it.copy(icon = png) }
            }
            viewModelScope.launch {
                usageRepository.observeAppHistory(deviceId, packageName, HISTORY_DAYS)
                    .retryWithBackoff()
                    .catch { }
                    .collect { history -> applyHistory(history) }
            }
            if (familyId.isNotBlank()) {
                viewModelScope.launch {
                    settingsRepository.observe(familyId, deviceId)
                        .retryWithBackoff()
                    .catch { }
                        .collect { updated ->
                            settings = updated
                            _state.update {
                                it.copy(
                                    blocked = blockState.isBlocked(packageName),
                                    lockedByParent = blockState.lockedByParent(packageName),
                                )
                            }
                            refreshReason()
                        }
                }
            }
            _state.update { it.copy(loading = false) }
        }
    }

    private suspend fun applyHistory(history: List<AppUsageEntity>) {
        val todayKey = usageCollector.todayKey()
        val today = history.firstOrNull { it.date == todayKey }
        // Rows exist only for days the app was used at all, so "the last seven rows" can
        // be a month of calendar time. Filter by date instead.
        val weekFrom = Dates.daysAgoKey(6)
        val monthFrom = Dates.daysAgoKey(29)
        val weekRows = history.filter { it.date >= weekFrom }
        val monthRows = history.filter { it.date >= monthFrom }
        val week = weekRows.sumOf { it.wifiBytes }
        val month = monthRows.sumOf { it.wifiBytes }
        val lastSeen = history.firstOrNull { it.wifiBytes > 0L || it.foregroundMillis > 0L }?.date
        chartDays = history.associate { row -> row.date to (row.wifiBytes) }
        _state.update {
            it.copy(
                todayBytes = (today?.wifiBytes ?: 0L),
                // The day row's freshness, not the app row's existence: an app row from six
                // hours ago was drawn as today's number.
                todayMeasured = usageRepository.storedDayIsCurrent(deviceId, todayKey),
                weekBytes = week,
                monthBytes = month,
                weekMeasured = weekRows.isNotEmpty(),
                monthMeasured = monthRows.isNotEmpty(),
                lastSeen = lastSeen,
            )
        }
        rebuildChart()
        refreshReason()
    }

    /** A span was picked: the bars come from the days already on the phone. */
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

    private fun rebuildChart() {
        val points = AppChart.series(_state.value.range, chartDays)
        _state.update { it.copy(chart = points, chartTotal = points.sumOf { point -> point.bytes }) }
    }

    /** Why it is cut off, when a limit caused it: a block always carries a reason. */
    private fun refreshReason() {
        val today = _state.value.todayBytes
        val blocked = AppLimits.blocked(
            settings = settings,
            bytesByPackage = com.tarek.tekanet.service.vpn.HomeNetwork.homeApps(mapOf(packageName to today)),
        )[packageName]
        _state.update {
            it.copy(reason = blocked?.let { block -> AppLimits.describe(block) })
        }
    }

    /** Cuts this app off, or gives it back. A parent's block is not the child's to lift. */
    fun setBlocked(blocked: Boolean) {
        // A block the main device set is not the child's to lift: the switch is drawn
        // disabled with that reason under it, and this is the same answer for a tap that
        // arrives anyway.
        if (blockState.lockedByParent(packageName)) return
        // The phone's own cap for today is not the child's to lift either: it lifts itself
        // at midnight, and writing a block over it here would make it permanent.
        if (AppLimits.blocked(
                settings,
                com.tarek.tekanet.service.vpn.HomeNetwork.homeApps(mapOf(packageName to _state.value.todayBytes)),
            ).containsKey(packageName)
        ) {
            return
        }
        childBlocked = if (blocked) childBlocked + packageName else childBlocked - packageName
        _state.update { it.copy(blocked = blocked) }
        viewModelScope.launch {
            // Persist first: the tunnel reads its inputs from here, so a kill between the
            // screen and the write cannot leave a block that only ever existed in memory.
            // Read, change, write in one go: this screen's copy was read when it opened, and
            // writing the whole set back undid every cut the list screen made since.
            val next = runCatching { preferences.changeChildBlockedApp(packageName, blocked) }
                .getOrDefault(childBlocked)
            if (blocked) runCatching { monitoringScheduler.startForChild() }
            // rederiveSoon, not rederive: this coroutine lives in the screen's scope, and
            // leaving the screen cancelled the rederive after the block had been written,
            // so it was stored and shown and never reached the tunnel. The controller's own
            // scope survives the screen.
            runCatching { vpnController.rederiveSoon(VpnController.Reason.CHILD_BLOCKS) }
            runCatching { com.tarek.tekanet.service.MonitoringService.refreshNotice(context) }
            // A preview on the parent's own phone publishes nothing: these are not a
            // child's blocks, and the parent's device record must not carry them.
            if (!runCatching { sessionRepository.childDataMustNotBePublished() }
                    .getOrDefault(false)
            ) {
                runCatching { childBlockRepository.publish(familyId, deviceId, next) }
            }
        }
    }

    private companion object {
        /** A year and a day: enough stored rows for the year view. */
        const val HISTORY_DAYS = 366
    }
}
