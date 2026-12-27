package com.tarek.tekanet.ui.parent

import com.tarek.tekanet.core.asString
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StuckNotice

@Composable
fun ReportScreen(
    onBack: () -> Unit,
    viewModel: ReportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val share = state.share

    // The image is ready: open the share sheet, then clear it so a rotation cannot
    // reopen the sheet by itself.
    LaunchedEffect(share) {
        if (share != null) {
            runCatching {
                context.startActivity(
                    Intent.createChooser(share, context.getString(R.string.report_share_title)),
                )
            }
            viewModel.consumeShare()
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.report_title),
        subtitle = stringResource(R.string.report_subtitle),
        onBack = onBack,
        onRefresh = viewModel::retry,
    ) {
        PrimaryButton(
            text = stringResource(R.string.report_export),
            onClick = viewModel::export,
            modifier = Modifier.fillMaxWidth(),
            loading = state.exporting,
        )
        if (state.exportError) {
            Text(
                text = stringResource(R.string.report_export_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(8.dp))

        PeriodCompareCard()

        StuckNotice(loading = state.loading, onRetry = viewModel::retry)

        if (state.readFailed) {
            NoticeCard(stringResource(R.string.report_read_failed), NoticeTone.Warning)
        }

        if (!state.loading && state.reports.isEmpty() && !state.readFailed) {
            SectionCard {
                Text(
                    text = stringResource(R.string.report_empty),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.report_empty_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Comparison between kids: only measured weeks, and only with two or more.
        val ranked = state.reports.filter { it.thisWeekMeasured }.sortedByDescending { it.thisWeekBytes }
        if (ranked.size > 1) {
            val max = ranked.first().thisWeekBytes.coerceAtLeast(1L)
            SectionCard(title = stringResource(R.string.report_compare)) {
                ranked.forEach { report ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(report.device.displayName, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = Size.format(report.thisWeekBytes).asString(),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((report.thisWeekBytes.toFloat() / max).coerceIn(0.02f, 1f))
                            .height(8.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        // Only measured devices: a missing week is not a week of zero.
        if (ranked.isNotEmpty() && !state.readFailed) {
            val daily = ranked.sumOf { it.thisWeekBytes / it.thisWeekDayCount.coerceAtLeast(1) }
            val week = ranked.map { it.device.displayName to it.thisWeekBytes }
            // Daily averages of phones measured in both weeks, so missing days do not skew it.
            val both = ranked.filter { it.lastWeekMeasured }
            val nowDaily = both.sumOf { it.thisWeekBytes / it.thisWeekDayCount.coerceAtLeast(1) }
            val oldDaily = both.sumOf { it.lastWeekBytes / it.lastWeekDayCount.coerceAtLeast(1) }
            val change = if (oldDaily > 0L) ((nowDaily - oldDaily) * 100 / oldDaily).toInt() else null
            WeekHero(week.sumOf { it.second }, week.size, change)
            val monthStart = com.tarek.tekanet.domain.Dates.daysAgoKey(0).take(8) + "01"
            val capped = state.reports.filter {
                com.tarek.tekanet.domain.features.FeatureFlags.quotaOn(it.device.settings) &&
                    com.tarek.tekanet.domain.DailyQuota.monthLimitMb(it.device.settings) > 0
            }
            val remaining = capped.sumOf { report ->
                val used = report.dayBytes.filterKeys { it >= monthStart }.values.sum()
                (com.tarek.tekanet.domain.DailyQuota.monthLimitMb(report.device.settings) * 1_000_000L - used)
                    .coerceAtLeast(0L)
            }
            TwoDevicesCard(week)
            CategoryCard(ranked.map { it.categoryBytes })
            SavingsCard(
                daily,
                com.tarek.tekanet.data.model.AppCategory.entries.associateWith { category ->
                    ranked.sumOf { (it.categoryBytes[category] ?: 0L) / it.thisWeekDayCount.coerceAtLeast(1) }
                },
                remaining,
            )
            FamilyCalendar(state.reports.map { it.device.displayName to it.dayBytes })
            UpdatesCard(
                updates = ranked.sumOf { it.updateBytes },
                total = ranked.sumOf { it.thisWeekBytes },
                apps = ranked.flatMap { it.updateApps }
                    .groupBy { it.packageName }
                    .map { (_, same) -> same.first().label to same.sumOf { it.totalBytes } }
                    .filter { it.second > 0L }
                    .sortedByDescending { it.second },
            )
            CopyMessageCard(ranked.map { it.device.displayName to it.thisWeekBytes })
        }
        state.reports.forEach { report ->
            SectionCard(title = report.device.displayName) {
                Text(
                    text = if (report.thisWeekMeasured) {
                        Size.format(report.thisWeekBytes).asString()
                    } else {
                        stringResource(R.string.report_not_measured)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (report.thisWeekMeasured && report.lastWeekMeasured && report.lastWeekBytes > 0L) {
                    ChangeText(report.thisWeekBytes, report.lastWeekBytes)
                }
                Text(
                    text = stringResource(R.string.report_days, report.thisWeekDayCount, report.lastWeekDayCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val max = maxOf(report.thisWeekBytes, report.lastWeekBytes, 1L)
                CompareBar(stringResource(R.string.report_this_week), report.thisWeekBytes, report.thisWeekMeasured, max)
                CompareBar(stringResource(R.string.report_last_week), report.lastWeekBytes, report.lastWeekMeasured, max)
                if (report.topApps.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.report_top_apps),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    val biggest = report.topApps.maxOf { it.totalBytes }.coerceAtLeast(1L)
                    report.topApps.forEach { app ->
                        com.tarek.tekanet.ui.components.AppUsageLine(
                            app.packageName, app.label, app.totalBytes, app.totalBytes.toFloat() / biggest,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** The whole family's month; a day no device reported stays unmeasured. */
@Composable
private fun FamilyCalendar(devices: List<Pair<String, Map<String, Long>>>) {
    val today = java.time.LocalDate.parse(com.tarek.tekanet.domain.Dates.daysAgoKey(0))
    val first = today.withDayOfMonth(1)
    val bars = (0 until today.lengthOfMonth()).map { offset ->
        val key = first.plusDays(offset.toLong()).toString()
        com.tarek.tekanet.ui.components.Bar(
            label = "${offset + 1}",
            wifi = devices.sumOf { it.second[key] ?: 0L },
            measured = devices.any { key in it.second },
        )
    }
    SectionCard(title = stringResource(R.string.family_grid_title)) {
        com.tarek.tekanet.ui.components.DayGrid(
            bars,
            weekdays = true,
            start = first,
            todayIndex = today.dayOfMonth - 1,
            topDevice = { index ->
                val key = first.plusDays(index.toLong()).toString()
                devices.filter { (it.second[key] ?: 0L) > 0L }.maxByOrNull { it.second[key] ?: 0L }?.first
            },
        ) { Size.format(it).asString() }
    }
}
