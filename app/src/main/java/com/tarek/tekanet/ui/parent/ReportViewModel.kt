package com.tarek.tekanet.ui.parent

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.model.isCurrentToday
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.AppRollup
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.Size
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Weekly report: this week against last week, top apps per device. */
/** Store, photos, drive and cloud backup: the usual background downloads. */
private val UPDATE_PACKAGES = setOf(
    "com.android.vending",
    "com.google.android.apps.photos",
    "com.google.android.apps.docs",
    "com.miui.cloudbackup",
)

@HiltViewModel
class ReportViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val familyRepository: FamilyRepository,
    private val usageRepository: UsageRepository,
    private val exporter: ReportExporter,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    data class DeviceReport(
        val device: DeviceDoc,
        val thisWeekBytes: Long,
        val lastWeekBytes: Long,
        val topApps: List<com.tarek.tekanet.data.model.AppUsage>,
        /** False when this device has no document at all in that week: not "used nothing". */
        val thisWeekMeasured: Boolean = true,
        val lastWeekMeasured: Boolean = true,
        val thisWeekDayCount: Int = 7,
        val updateBytes: Long = 0L,
        /** Bytes per day key over the two weeks read; a day with no document is absent. */
        val dayBytes: Map<String, Long> = emptyMap(),
        /** The same total split by app, for one bar each. */
        val updateApps: List<com.tarek.tekanet.data.model.AppUsage> = emptyList(),
        val categoryBytes: Map<com.tarek.tekanet.data.model.AppCategory, Long> = emptyMap(),
        val lastWeekDayCount: Int = 7,
    )

    data class UiState(
        val loading: Boolean = true,
        val familyName: String = "",
        val rangeLabel: String = "",
        /** True when a read failed: the screen says so instead of showing an empty week. */
        val readFailed: Boolean = false,
        val reports: List<DeviceReport> = emptyList(),
        val exporting: Boolean = false,
        val exportError: Boolean = false,
        val share: Intent? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    /** Re-runs the whole read, for the retry on a screen that never loaded. */
    fun retry() {
        _state.update { it.copy(loading = true) }
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val session = sessionRepository.current()
            val familyId = session.familyId ?: return@launch
            _state.update {
                it.copy(
                    familyName = session.familyName.orEmpty(),
                    rangeLabel = rangeLabel(),
                )
            }

            // A server read: first() on the listener is the local cache, so a child paired
            // since the parent last opened the app was missing from the report.
            val devicesRead = runCatching { familyRepository.fetchDevicesOnce(familyId) }
            val devices = devicesRead.getOrDefault(emptyList())
            val twoWeeksFrom = Dates.daysAgoKey(13)
            // The family calendar needs the whole month as well as the two weeks compared.
            val monthFrom = java.time.LocalDate.parse(Dates.daysAgoKey(0)).withDayOfMonth(1).toString()
            val from = minOf(twoWeeksFrom, monthFrom)
            val thisWeekFrom = Dates.daysAgoKey(6)

            var readFailed = devicesRead.isFailure
            val reports = devices.map { device ->
                val read = runCatching {
                    usageRepository.fetchForReport(familyId, device.deviceId, 31, from)
                }
                if (read.isFailure) readFailed = true
                if (read.getOrNull()?.second == true) readFailed = true
                // Same rule as the summary: a stale row for today is not today.
                val days: List<UsageDay> = read.getOrNull()?.first.orEmpty().filter {
                    it.date != com.tarek.tekanet.core.TrustedClock.dayKey() || it.isCurrentToday()
                }
                val thisWeekDays = days.filter { it.date >= thisWeekFrom }
                val lastWeekDays = days.filter { it.date >= twoWeeksFrom && it.date < thisWeekFrom }
                DeviceReport(
                    device = device,
                    thisWeekBytes = thisWeekDays.sumOf { it.totalBytes },
                    lastWeekBytes = lastWeekDays.sumOf { it.totalBytes },
                    topApps = AppRollup.topApps(thisWeekDays, 5),
                    categoryBytes = AppRollup.topApps(thisWeekDays, Int.MAX_VALUE)
                        .groupBy { it.category }
                        .mapValues { (_, apps) -> apps.sumOf { it.totalBytes } },
                    updateBytes = AppRollup.topApps(thisWeekDays, Int.MAX_VALUE)
                        .filter { it.packageName in UPDATE_PACKAGES }
                        .sumOf { it.totalBytes },
                    dayBytes = days.associate { it.date to it.totalBytes },
                    updateApps = AppRollup.topApps(thisWeekDays, Int.MAX_VALUE)
                        .filter { it.packageName in UPDATE_PACKAGES },
                    // A device added last week, a phone that was off, and a failed fetch all
                    // summed to 0, and the screen, the notification and the shared image said
                    // "0 bytes" as if that were a measurement.
                    thisWeekMeasured = thisWeekDays.isNotEmpty(),
                    lastWeekMeasured = lastWeekDays.isNotEmpty(),
                    thisWeekDayCount = thisWeekDays.size,
                    lastWeekDayCount = lastWeekDays.size,
                )
            }
            _state.update { it.copy(loading = false, reports = reports, readFailed = readFailed) }
        }
    }

    /** "الأحد 21 - السبت 27", the week the report covers. */
    private fun rangeLabel(): String =
        // A week across a month boundary read "الأحد 27 - السبت 2" with no month at all.
        "${Dates.shortLabel(Dates.daysAgoKey(6))} ${Dates.monthLabel(Dates.daysAgoKey(6))} - " +
            "${Dates.shortLabel(com.tarek.tekanet.core.TrustedClock.dayKey())} " +
            Dates.monthLabel(com.tarek.tekanet.core.TrustedClock.dayKey())

    /**
     * Renders the report to a PNG and hands back the share intent.
     *
     * The picture is drawn from the same numbers the screen shows, so what leaves the app
     * is what the parent is looking at, including the empty state when there is no data.
     */
    fun export() {
        val current = _state.value
        // Nothing to export while the read is still running: the image would say there is
        // no data, and that is the one thing a shared picture must never say wrongly.
        if (current.loading || current.exporting) return
        // A failed read is not a family that sent nothing: exporting now would render and
        // share an image saying the children reported no data, which is a claim about them.
        if (current.readFailed) return
        // Nothing measured anywhere is a read that did not happen, not a week of no data:
        // a shared PNG saying "no data this week" is a claim about the children's phones.
        if (current.reports.isNotEmpty() &&
            current.reports.none { it.thisWeekMeasured || it.lastWeekMeasured }
        ) {
            _state.update { it.copy(exportError = true) }
            return
        }
        _state.update { it.copy(exporting = true, exportError = false) }

        val blocks = current.reports.map { report ->
            ReportBlock(
                title = report.device.displayName,
                rows = listOf(
                    ReportRow(
                        label = context.getString(R.string.report_days_label),
                        value = context.getString(
                            R.string.report_days,
                            report.thisWeekDayCount,
                            report.lastWeekDayCount,
                        ),
                    ),
                    ReportRow(
                        label = context.getString(R.string.report_this_week),
                        value = if (report.thisWeekMeasured) {
                            Size.format(context, report.thisWeekBytes)
                        } else {
                            context.getString(R.string.report_not_measured)
                        },
                    ),
                    ReportRow(
                        label = context.getString(R.string.report_last_week),
                        value = if (report.lastWeekMeasured) {
                            Size.format(context, report.lastWeekBytes)
                        } else {
                            context.getString(R.string.report_not_measured)
                        },
                    ),
                ),
                topAppsTitle = context.getString(R.string.report_top_apps),
                topApps = report.topApps.map { ReportRow(it.label, Size.format(context, it.totalBytes)) },
            )
        }

        val ranked = current.reports.filter { it.thisWeekMeasured }.sortedByDescending { it.thisWeekBytes }
        val comparison = if (ranked.size > 1) {
            listOf(
                ReportBlock(
                    title = context.getString(R.string.report_compare),
                    rows = ranked.map { ReportRow(it.device.displayName, Size.format(context, it.thisWeekBytes)) },
                    topAppsTitle = "",
                    topApps = emptyList(),
                ),
            )
        } else {
            emptyList()
        }

        val categories = com.tarek.tekanet.data.model.AppCategory.entries.map { category ->
            val name = when (category) {
                com.tarek.tekanet.data.model.AppCategory.GAMES -> R.string.cat_games
                com.tarek.tekanet.data.model.AppCategory.SOCIAL -> R.string.cat_social
                com.tarek.tekanet.data.model.AppCategory.VIDEO -> R.string.cat_video
                com.tarek.tekanet.data.model.AppCategory.STUDY -> R.string.cat_study
                com.tarek.tekanet.data.model.AppCategory.OTHER -> R.string.cat_other
            }
            context.getString(name) to ranked.sumOf { it.categoryBytes[category] ?: 0L }
        }.filter { it.second > 0L }

        viewModelScope.launch {
            runCatching {
                exporter.export(
                    familyName = current.familyName,
                    rangeLabel = current.rangeLabel,
                    blocks = comparison + blocks,
                    categories = categories,
                )
            }.onSuccess { intent ->
                _state.update { it.copy(exporting = false, share = intent) }
            }.onFailure {
                _state.update { it.copy(exporting = false, exportError = true) }
            }
        }
    }

    /** Called once the share sheet has been opened. */
    fun consumeShare() = _state.update { it.copy(share = null) }
}
