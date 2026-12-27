package com.tarek.tekanet.ui.child

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.local.db.isCurrentToday
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.RangeMath
import com.tarek.tekanet.domain.RangeTotals
import com.tarek.tekanet.domain.UsageRange
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The usage panel: one range at a time, from the days this phone really stored.
 *
 * The home screen used to carry the range chips and the chart under its ring, so the
 * numbers on the same screen answered different questions depending on a chip nobody
 * explained. The ranges live here now, and the home keeps today's ring.
 *
 * The two tables this reads keep different amounts: `usage_days` keeps 31 days of day
 * totals, `app_usage` keeps 366 days of per-app rows. That is why a year is answerable at
 * all - its days are added up from the per-app rows, and a day that also has its own row
 * uses that number instead, because it is the accurate one.
 */
@HiltViewModel
class UsagePanelViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val usageRepository: UsageRepository,
    private val usageCollector: UsageCollector,
) : ViewModel() {

    /** One app in the list: its bytes, and how big that is against the biggest. */
    data class AppRow(val packageName: String, val label: String, val bytes: Long, val share: Float)

    /** One bar: a day for the short ranges, a month for the year. */
    data class BarRow(val label: String, val bytes: Long, val measured: Boolean)

    data class UiState(
        val loading: Boolean = true,
        val range: UsageRange = UsageRange.DAY,
        val fromDate: String? = null,
        val futureRejected: Boolean = false,
        val total: Long = 0L,
        /** How many days in the range have a row: the number the panel says out loud. */
        val measuredDays: Int = 0,
        val bars: List<BarRow> = emptyList(),
        val apps: List<AppRow> = emptyList(),
        /** The range is longer than the chart draws: the chart shows its last days. */
        val chartTrimmed: Boolean = false,
        /** No day in the range has a row: not the same thing as zero bytes. */
        val nothingStored: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var deviceId: String = ""

    /** The running load: a slow answer for the previous range must not land under a new one. */
    private var loadJob: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch {
            deviceId = runCatching { sessionRepository.current().deviceId }.getOrDefault("")
            load()
        }
    }

    fun setRange(range: UsageRange) {
        _state.update { it.copy(range = range, futureRejected = false) }
        reload()
    }

    /**
     * A start date for the from-date range.
     *
     * A day in the future is refused rather than counted: nothing is stored for it, and a
     * zero would read as "used nothing".
     */
    fun setFromDate(date: String?) {
        if (date != null && date > usageCollector.todayKey()) {
            _state.update { it.copy(futureRejected = true) }
            return
        }
        _state.update { it.copy(range = UsageRange.FROM, fromDate = date, futureRejected = false) }
        reload()
    }

    /** Cancelled first, including on the empty path: the last range's answer is not this one's. */
    private fun reload() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val current = _state.value
        _state.update { it.copy(loading = true) }
        val todayKey = usageCollector.todayKey()
        val today = Dates.dateOf(todayKey)
        if (today == null) {
            // A key that cannot be parsed is not a reason to spin for ever: the panel says
            // it has nothing rather than staying in loading.
            _state.update { it.copy(loading = false, nothingStored = true) }
            return
        }
        val kind = when (current.range) {
            UsageRange.DAY -> RangeMath.Kind.DAY
            UsageRange.WEEK -> RangeMath.Kind.WEEK
            UsageRange.MONTH -> RangeMath.Kind.MONTH
            UsageRange.YEAR -> RangeMath.Kind.YEAR
            UsageRange.FROM -> RangeMath.Kind.FROM
        }
        val start = RangeMath.startOf(kind, today, current.fromDate)
        val startKey = Dates.keyOf(start)

        val now = com.tarek.tekanet.core.TrustedClock.now()
        val dayTotals = runCatching { usageRepository.dayRowsBetween(deviceId, startKey, todayKey) }
            .getOrDefault(emptyList())
            // Today's row counts only while it is still current. A row written at two in
            // the morning is history, and the home screen shows a dash for it; the panel
            // was showing it as this morning's number.
            .filter { row -> row.date != todayKey || row.isCurrentToday(now) }
            .associate { it.date to it.wifiBytes }
        val appTotals = runCatching { usageRepository.appTotalsByDate(deviceId, startKey, todayKey) }
            .getOrDefault(emptyList())
            // Today's row is dropped here too: the two tables are written at the same moment,
            // so an app sum for today is as old as the day row that was just filtered out.
            // Keeping it put a number on the panel under a dash on the home screen.
            .filter { row -> row.date != todayKey || dayTotals.containsKey(row.date) }
            .associate { it.date to it.wifiBytes }
        val perDay = RangeTotals.perDay(dayTotals, appTotals)
        // A cancelled load must not go on to write an empty answer over the range that
        // replaced it: runCatching around a DAO call swallows the cancellation.
        kotlinx.coroutines.currentCoroutineContext().ensureActive()

        val appRows = runCatching {
            usageRepository.appTotalsByPackage(deviceId, startKey, todayKey)
        }.getOrDefault(emptyList())
        // Today's per-app rows are as old as today's day row. When today is not current it
        // is dropped from the totals above, so it is taken out of the per-app totals here
        // too: otherwise the list under a "nothing measured" line showed numbers, and a
        // range's list added up to more than the range's own total.
        val todayByPackage = if (dayTotals.containsKey(todayKey)) {
            emptyMap()
        } else {
            runCatching { usageRepository.appTotalsByPackage(deviceId, todayKey, todayKey) }
                .getOrDefault(emptyList())
                .associate { it.packageName to it.wifiBytes }
        }
        val netRows = appRows.mapNotNull { row ->
            val left = row.wifiBytes - (todayByPackage[row.packageName] ?: 0L)
            if (left <= 0L) null else row.copy(wifiBytes = left)
        }
        kotlinx.coroutines.currentCoroutineContext().ensureActive()

        val bars = when (current.range) {
            // A year is twelve bars: a month with no row is unmeasured, the same way a day
            // with no row is, so the year does not draw as eleven months of zeros.
            UsageRange.YEAR -> {
                val byMonth = perDay.entries
                    .groupBy { Dates.monthKey(it.key) }
                    .mapValues { entry -> entry.value.sumOf { it.value } }
                RangeMath.monthBars(today.year, today, byMonth).map { bar ->
                    BarRow(
                        label = Dates.monthLabel(bar.date + "-01"),
                        bytes = bar.bytes,
                        measured = bar.measured,
                    )
                }
            }
            // Today is the app list, not a chart of one bar.
            UsageRange.DAY -> emptyList()
            else -> RangeMath.bars(start, today, perDay).map { bar ->
                BarRow(
                    label = Dates.dayOfMonth(bar.date),
                    bytes = bar.bytes,
                    measured = bar.measured,
                )
            }
        }

        val total = if (current.range == UsageRange.DAY) {
            perDay[todayKey] ?: 0L
        } else {
            perDay.values.sum()
        }
        val biggest = netRows.maxOfOrNull { it.wifiBytes } ?: 0L
        // A from-date range can be a year long. The totals above are for the whole range;
        // the chart draws its last two months, and says so, because 365 bars are a smear
        // and a silently short chart is a lie.
        val trimmed = bars.size > CHART_DAYS
        _state.update {
            it.copy(
                loading = false,
                total = total,
                measuredDays = perDay.size,
                chartTrimmed = trimmed,
                bars = if (trimmed) bars.takeLast(CHART_DAYS) else bars,
                apps = netRows
                    .filter { row -> row.wifiBytes > 0L }
                    // Today lists every app that used anything; a longer range is a top
                    // ten, the same ten the dashboard shows.
                    .take(if (current.range == UsageRange.DAY) DAY_ROWS else TOP_APPS)
                    .map { row ->
                        AppRow(
                            packageName = row.packageName,
                            label = row.label,
                            bytes = row.wifiBytes,
                            share = if (biggest > 0L) {
                                row.wifiBytes.toFloat() / biggest.toFloat()
                            } else {
                                0f
                            },
                        )
                    },
                nothingStored = perDay.isEmpty(),
            )
        }
    }

    private companion object {
        const val TOP_APPS = 10
        const val DAY_ROWS = 60
        /** Two months of columns: past this the bars are thinner than the gaps. */
        const val CHART_DAYS = 62
    }
}
