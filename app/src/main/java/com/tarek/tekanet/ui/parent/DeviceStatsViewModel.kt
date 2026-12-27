package com.tarek.tekanet.ui.parent

import androidx.lifecycle.SavedStateHandle
import com.tarek.tekanet.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.DeviceAlert
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.AlertRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.Dates
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One device's dashboard: today against the quota, the Wi-Fi split, the chart, the apps
 * using the most, the accuracy check, and what this phone has reported lately.
 */
@HiltViewModel
class DeviceStatsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val familyRepository: FamilyRepository,
    private val alertRepository: AlertRepository,
) : ViewModel() {

    val deviceId: String = savedStateHandle.get<String>("deviceId").orEmpty()

    data class UiState(
        val loading: Boolean = true,
        val settingsLoaded: Boolean = false,
        val settings: DeviceSettings = DeviceSettings(),
        val today: UsageDay? = null,
        val days: List<UsageDay> = emptyList(),
        val device: DeviceDoc? = null,
        val alerts: List<DeviceAlert> = emptyList(),
        val rangeDays: Int = 7,
        /** Two months of days, read only when asked for. */
        val months: List<UsageDay>? = null,
        val offline: Boolean = false,
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            if (familyId.isBlank() || deviceId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            viewModelScope.launch {
                settingsRepository.observe(familyId, deviceId)
                    .catch { }
                    .collect { settings ->
                        _state.update {
                            it.copy(settings = settings, loading = false, settingsLoaded = true)
                        }
                    }
            }
            viewModelScope.launch {
                usageRepository.observeDay(familyId, deviceId, com.tarek.tekanet.core.TrustedClock.dayKey())
                    .catch { }
                    .collect { day -> _state.update { it.copy(today = day) } }
            }
            loadHistory()
            viewModelScope.launch {
                familyRepository.observeDevices(familyId)
                    .catch { }
                    .collect { devices ->
                        val device = devices.firstOrNull { it.deviceId == deviceId }
                        // Offline is "was here, now absent": the first emission can arrive
                        // before the cache is read, and a null then flashed the red offline
                        // warning on every open. The hub carries the same guard.
                        _state.update {
                            it.copy(device = device, offline = device == null && it.device != null)
                        }
                    }
            }
            viewModelScope.launch {
                alertRepository.observeRecent(familyId)
                    .catch { }
                    .collect { alerts ->
                        _state.update { it.copy(alerts = alerts.filter { alert -> alert.deviceId == deviceId }) }
                    }
            }
        }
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
        // The chart and the calendar are one-off reads, so a refresh has to ask again.
        loadHistory()
        if (_state.value.rangeDays > 7 || _state.value.months != null) loadMonths()
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { settingsRepository.read(familyId, deviceId) }
                .onSuccess { settings ->
                    if (settings == null) {
                        _state.update { it.copy(loading = false, error = null) }
                    } else {
                        _state.update {
                            it.copy(settings = settings, loading = false, settingsLoaded = true)
                        }
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = error.toUiText()) }
                }
        }
    }

    fun loadMonths() {
        viewModelScope.launch {
            runCatching { usageRepository.fetchRecent(familyId, deviceId, 62, Dates.daysAgoKey(61)) }
                .onSuccess { days -> _state.update { it.copy(months = days, error = null) } }
                .onFailure { _state.update { it.copy(error = UiText.Res(R.string.stats_read_failed)) } }
        }
    }

    fun setRange(days: Int) {
        _state.update { it.copy(rangeDays = days) }
        loadHistory()
    }

    private var historyJob: kotlinx.coroutines.Job? = null

    private fun loadHistory() {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            val range = _state.value.rangeDays
            val read = runCatching {
                usageRepository.fetchRecent(familyId, deviceId, range, Dates.daysAgoKey(range - 1))
            }
            ensureActive()
            _state.update {
                it.copy(
                    days = read.getOrDefault(emptyList()),
                    // A failed read used to draw an empty chart and say there was no data:
                    // that is a claim about the phone produced by a network error.
                    // Cleared on success: a single dropped read used to leave the red card
                    // up for the rest of the session.
                    error = if (read.isFailure) UiText.Res(R.string.stats_read_failed) else null,
                )
            }
        }
    }
}
