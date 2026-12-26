package com.tarek.tekanet.ui.parent

import com.tarek.tekanet.core.asString
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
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

        state.reports.forEach { report ->
            SectionCard(title = report.device.displayName) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.report_this_week),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = if (report.thisWeekMeasured) {
                            Size.format(report.thisWeekBytes).asString()
                        } else {
                            stringResource(R.string.report_not_measured)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.report_last_week),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (report.lastWeekMeasured) {
                            Size.format(report.lastWeekBytes).asString()
                        } else {
                            stringResource(R.string.report_not_measured)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (report.topApps.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.report_top_apps),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    report.topApps.forEach { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(app.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = Size.format(app.totalBytes).asString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
