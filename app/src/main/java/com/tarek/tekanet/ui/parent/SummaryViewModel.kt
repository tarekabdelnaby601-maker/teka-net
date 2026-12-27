package com.tarek.tekanet.ui.parent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.isCurrentToday
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.AppRollup
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.SummaryPeriod
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The summary: one period, the family's total, each device's share, the biggest apps.
 *
 * Display only, and built from the day documents every other screen reads, so it cannot
 * disagree with the dashboard about a number.
 *
 * The rule that matters here is about gaps. A day with no document is not a day of zero:
 * it is a day nobody measured, and it is reported as missing. Summing gaps as zeros is how
 * a summary quietly lies about a month.
 */
@HiltViewModel
class SummaryViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val familyRepository: FamilyRepository,
    private val usageRepository: UsageRepository,
) : ViewModel() {

    /** Which chip the screen is on. The two pickers are their own choices. */
    enum class Kind { TODAY, WEEK, MONTH, ONE_DAY, ONE_MONTH }

    data class DeviceShare(
        val deviceId: String,
        val name: String,
        val bytes: Long,
        val sharePercent: Int,
        /** Days in the period this device has no document for. */
        val missingDays: Int,
        /** False when the device has nothing at all for the period. */
        val measured: Boolean,
    )

    data class UiState(
        val loading: Boolean = true,
        val kind: Kind = Kind.TODAY,
        val period: SummaryPeriod = SummaryPeriod.Today,
        val periodLabel: String = "",
        val totalBytes: Long = 0L,
        val devices: List<DeviceShare> = emptyList(),
        val topApps: List<AppUsage> = emptyList(),
        val missingDays: Int = 0,
        val dayChoices: List<String> = emptyList(),
        val monthChoices: List<String> = emptyList(),
        val error: UiText? = null,
        /** A read failed: the screen must not dress that up as "nothing measured". */
        val readFailed: Boolean = false,
    ) {
        /** Nothing measured at all: a different sentence from "used nothing". */
        val nothingMeasured: Boolean
            get() = !loading && !readFailed && devices.isNotEmpty() && totalBytes == 0L &&
                devices.all { !it.measured }
        val noDevices: Boolean get() = !loading && devices.isEmpty() && !readFailed
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    private var devices: List<DeviceDoc> = emptyList()
    private var loadedOnce = false

    /** The trusted day: a moved phone date must not choose the period. */
    private fun trustedToday(): LocalDate = runCatching {
        LocalDate.parse(com.tarek.tekanet.core.TrustedClock.dayKey())
    }.getOrDefault(LocalDate.now())

    init {
        val today = trustedToday()
        _state.update {
            it.copy(
                dayChoices = SummaryPeriod.recentDays(today, DAY_CHOICES),
                monthChoices = SummaryPeriod.recentMonths(today, MONTH_CHOICES),
            )
        }
        load()
    }

    fun retry() {
        loadedOnce = false
        load()
    }

    fun select(kind: Kind) {
        val today = trustedToday()
        val current = _state.value
        val period = when (kind) {
            Kind.TODAY -> SummaryPeriod.Today
            Kind.WEEK -> SummaryPeriod.ThisWeek
            Kind.MONTH -> SummaryPeriod.ThisMonth
            Kind.ONE_DAY -> SummaryPeriod.OneDay(
                (current.period as? SummaryPeriod.OneDay)?.date
                    ?: current.dayChoices.firstOrNull()
                    ?: SummaryPeriod.key(today),
            )
            Kind.ONE_MONTH -> SummaryPeriod.OneMonth(
                (current.period as? SummaryPeriod.OneMonth)?.month
                    ?: current.monthChoices.firstOrNull()
                    ?: SummaryPeriod.key(today).take(7),
            )
        }
        if (current.kind == kind && current.period == period) return
        _state.update { it.copy(kind = kind, period = period, loading = true) }
        load()
    }

    fun pickDay(date: String) {
        _state.update {
            it.copy(kind = Kind.ONE_DAY, period = SummaryPeriod.OneDay(date), loading = true)
        }
        load()
    }

    fun pickMonth(month: String) {
        _state.update {
            it.copy(kind = Kind.ONE_MONTH, period = SummaryPeriod.OneMonth(month), loading = true)
        }
        load()
    }

    private var loadJob: kotlinx.coroutines.Job? = null

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                if (familyId.isBlank()) {
                    val session = sessionRepository.current()
                    familyId = session.familyId.orEmpty()
                    if (familyId.isBlank()) {
                        _state.update { it.copy(loading = false, devices = emptyList()) }
                        return@launch
                    }
                }
                // A failed device read is a failed read, not a family with no phones: the
                // total then says it could not be read instead of printing zero.
                var devicesReadFailed = false
                if (!loadedOnce) {
                    // Only a successful read is remembered: caching a failure kept the
                    // screen empty until the app was restarted.
                    // Server, not cache: a phone paired since the last app open was missing
                    // from the summary.
                    val read = runCatching { familyRepository.fetchDevicesOnce(familyId) }
                    if (read.isFailure) devicesReadFailed = true
                    read.getOrNull()?.let { devices = it; loadedOnce = true }
                }

                val period = _state.value.period
                val days = period.days(trustedToday())
                val wanted = days.toSet()
                val from = days.firstOrNull()

                // One read per device for the whole period, kept: the rows and the apps come
                // from the same documents, so a second fetch could only disagree with the
                // first.
                var readFailed = devicesReadFailed
                val perDevice: List<Pair<DeviceDoc, List<UsageDay>>> = if (from == null) {
                    devices.map { it to emptyList() }
                } else {
                    devices.map { device ->
                        val read = runCatching {
                            usageRepository.fetchForReport(
                                familyId = familyId,
                                deviceId = device.deviceId,
                                days = days.size,
                                fromDate = from,
                                // The period's own last day: for a past month the bound used
                                // to be today, which left the answer to Firestore's order.
                                untilDate = days.lastOrNull()?.toString() ?: from,
                            )
                        }
                        if (read.isFailure) readFailed = true
                        if (read.getOrNull()?.second == true) readFailed = true
                        val stored = read.getOrNull()?.first.orEmpty()
                        // A today row written at 00:05 and then dead is not a measured
                        // today: the dashboard shows a dash for that phone, and this screen
                        // must not read it as zero.
                        val fresh = stored.filter { it.date in wanted }
                            .filter { day ->
                                day.date != com.tarek.tekanet.core.TrustedClock.dayKey() ||
                                    day.isCurrentToday()
                            }
                        device to fresh
                    }
                }

                val rows = perDevice.map { (device, present) ->
                    DeviceShare(
                        deviceId = device.deviceId,
                        name = device.displayName.ifBlank { device.deviceId },
                        bytes = present.sumOf { it.totalBytes },
                        sharePercent = 0,
                        missingDays = (days.size - present.size).coerceAtLeast(0),
                        measured = present.isNotEmpty(),
                    )
                }

                val total = rows.sumOf { it.bytes }
                val sortedRows = rows.sortedWith(
                    compareByDescending<DeviceShare> { it.bytes }.thenBy { it.name },
                )
                // Integer division left the column at 98 or 102. The remainder goes to the
                // largest row, not the last one: the last row of a descending sort is the
                // smallest phone, so it carried a point it had not used and read as a few
                // percent when it had almost none.
                val withShare = sortedRows.mapIndexed { index, row ->
                    val share = if (total > 0L) ((row.bytes * 100) / total).toInt() else 0
                    row.copy(
                        sharePercent = if (index == 0 && total > 0L) {
                            (100 - sortedRows.drop(1).sumOf { other ->
                                ((other.bytes * 100) / total).toInt()
                            }).coerceAtLeast(0)
                        } else {
                            share
                        },
                    )
                }

                // A newer selection cancelled this read: its numbers must not land.
                ensureActive()
                _state.update {
                    it.copy(
                        loading = false,
                        periodLabel = label(period),
                        totalBytes = total,
                        devices = withShare,
                        topApps = AppRollup.topApps(perDevice.flatMap { it.second }, TOP_APPS),
                        missingDays = withShare.maxOfOrNull { row -> row.missingDays } ?: 0,
                        error = null,
                        readFailed = readFailed,
                    )
                }
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                _state.update { it.copy(loading = false, error = error.toUiText(), readFailed = true) }
            }
        }
    }

    /** "21 ديسمبر 2026", "ديسمبر 2026": the label under the picker for a chosen period. */
    private fun label(period: SummaryPeriod): String = when (period) {
        SummaryPeriod.Today, SummaryPeriod.ThisWeek, SummaryPeriod.ThisMonth -> ""
        is SummaryPeriod.OneDay -> {
            val day = Dates.dayOfMonth(period.date)
            val month = Dates.monthLabel(period.date)
            "$day $month ${period.date.take(4)}"
        }
        is SummaryPeriod.OneMonth -> {
            val index = period.month.split("-").getOrNull(1)?.toIntOrNull()
            val name = index?.let { Dates.ARABIC_MONTHS.getOrNull(it - 1) } ?: period.month
            "$name ${period.month.take(4)}"
        }
    }

    private companion object {
        const val TOP_APPS = 6
        const val DAY_CHOICES = 30
        const val MONTH_CHOICES = 12
    }
}
