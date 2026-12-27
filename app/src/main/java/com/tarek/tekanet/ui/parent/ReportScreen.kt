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
            WeekHero(week.sumOf { it.second }, week.size)
            TwoDevicesCard(week)
            CategoryCard(ranked.map { it.categoryBytes })
            SavingsCard(daily)
            UpdatesCard(ranked.sumOf { it.updateBytes }, ranked.sumOf { it.thisWeekBytes })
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
