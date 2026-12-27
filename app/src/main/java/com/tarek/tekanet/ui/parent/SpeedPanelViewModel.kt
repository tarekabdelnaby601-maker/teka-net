package com.tarek.tekanet.ui.parent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.Dates
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Average speed per device, and each app's share of it.
 *
 * "Average speed" here means one thing and one thing only: the bytes the phone moved over
 * Wi-Fi in the period, divided by the seconds it was actually connected. Not a speed test,
 * not the best moment, not the link speed. Days are read when the panel opens, so nothing
 * runs while it is closed.
 */
@HiltViewModel
class SpeedPanelViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val familyRepository: FamilyRepository,
    private val usageRepository: UsageRepository,
) : ViewModel() {

    enum class Period(val days: Int) {
        TODAY(1),
        WEEK(7),
        MONTH(30),
    }

    data class AppSpeed(
        val packageName: String,
        val label: String,
        val mbps: Double,
        val sharePercent: Int,
    )

    data class DeviceSpeed(
        val deviceId: String,
        val name: String,
        val online: Boolean,
        /** Null when there is no average to show: no connected time, or no data moved. */
        val mbps: Double?,
        val connectedSeconds: Long,
        val bytes: Long,
        val apps: List<AppSpeed>,
        /** Connected, but nothing moved: a different sentence from "never connected". */
        val idleOnly: Boolean = false,
        /** Part of the period is older than the build that started counting connected time. */
        val partialHistory: Boolean = false,
        /** Connected time far below the period on a phone that is otherwise alive. */
        val shortTime: Boolean = false,
        /** The read failed: not a statement about the phone. */
        val readFailed: Boolean = false,
    )

    data class UiState(
        val loading: Boolean = true,
        val period: Period = Period.TODAY,
        val devices: List<DeviceSpeed> = emptyList(),
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    private var devices: List<DeviceDoc> = emptyList()
    private var lastLoadAt: Long = 0L
    private var loading: Boolean = false

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            if (familyId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            familyRepository.observeDevices(familyId)
                .catch { error -> _state.update { it.copy(error = error.toUiText()) } }
                .collect { list ->
                    devices = list
                    // The device list changes on every presence heartbeat. The days do
                    // not change that often, so a reload inside the minute is skipped
                    // rather than paid for on every emission.
                    if (System.currentTimeMillis() - lastLoadAt > REFRESH_TTL_MILLIS) {
                        viewModelScope.launch { load() }
                    }
                }
        }
    }

    fun setPeriod(period: Period) {
        if (_state.value.period == period) return
        _state.update { it.copy(period = period, loading = true) }
        viewModelScope.launch { load() }
    }

    fun retry() {
        viewModelScope.launch { load() }
    }

    private companion object {
        const val TOP_APPS = 6
        const val REFRESH_TTL_MILLIS = 60_000L
        const val MAX_LOADS_PER_REQUEST = 3
    }

    private suspend fun load() {
        if (familyId.isBlank() || loading) return
        loading = true
        try {
            var period = _state.value.period
            var rows: List<DeviceSpeed> = emptyList()
            // Two quick taps on the chips used to leave the first period's numbers under
            // the second period's label, because the second load returned early. The
            // period is captured here and the load repeats if it moved meanwhile.
            var attempt = 0
            while (attempt < MAX_LOADS_PER_REQUEST) {
                attempt++
                val from = Dates.daysAgoKey(period.days - 1)
                rows = devices.map { device ->
                    val read = runCatching {
                        usageRepository.fetchRecent(familyId, device.deviceId, period.days, from)
                    }
                    buildRow(device, period, read.getOrDefault(emptyList()), read.isFailure)
                }
                val latest = _state.value.period
                if (latest == period) break
                period = latest
            }
            lastLoadAt = System.currentTimeMillis()
            _state.update { it.copy(loading = false, devices = rows) }
        } finally {
            loading = false
        }
    }

    private fun buildRow(
        device: DeviceDoc,
        period: Period,
        days: List<UsageDay>,
        readFailed: Boolean = false,
    ): DeviceSpeed {
        // A day counts only when it carries connected time. Days written before this
        // build have bytes and no seconds, and dividing a month of bytes by ten days of
        // time is how a month average comes out three times too high.
        val counted = days.filter { it.connectedSeconds > 0L }
        val bytes = counted.sumOf { it.wifiBytes }
        val seconds = counted.sumOf { it.connectedSeconds }
        val mbps = if (seconds > 0L && bytes > 0L) bytes.toDouble() * 8.0 / 1_000_000.0 / seconds else null
        val periodSeconds = period.days * 86_400L

        val apps = counted.flatMap { it.apps }
            .groupBy { it.packageName }
            .map { (packageName, entries) ->
                val appBytes = entries.sumOf { it.wifiBytes }
                AppSpeed(
                    packageName = packageName,
                    label = entries.firstOrNull()?.label?.takeIf { it.isNotBlank() } ?: packageName,
                    mbps = if (seconds > 0L) appBytes.toDouble() * 8.0 / 1_000_000.0 / seconds else 0.0,
                    sharePercent = if (bytes > 0L) ((appBytes * 100) / bytes).toInt() else 0,
                )
            }
            .filter { it.sharePercent > 0 }
            .sortedByDescending { it.sharePercent }
            .take(TOP_APPS)

        return DeviceSpeed(
            deviceId = device.deviceId,
            name = device.displayName.ifBlank { device.deviceId },
            online = device.online,
            mbps = mbps,
            connectedSeconds = seconds,
            bytes = bytes,
            apps = apps,
            idleOnly = seconds > 0L && bytes == 0L,
            partialHistory = days.any { it.connectedSeconds == 0L && it.wifiBytes > 0L },
            shortTime = seconds in 1..(periodSeconds / 4),
            readFailed = readFailed,
        )
    }

    /** One decimal, Latin digits, whatever the phone's locale is. */
    fun format(mbps: Double): String = String.format(Locale.US, "%.1f", mbps)

}
