package com.tarek.tekanet.ui.child

import androidx.compose.runtime.setValue
import com.tarek.tekanet.core.asString
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.AppAvatar
import com.tarek.tekanet.ui.components.AppUsageChartCard
import com.tarek.tekanet.ui.components.KeyValueRow
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard

/**
 * One app, from the child's side: what it used, when it was last used, and the switch
 * that cuts its internet. A block set by the parent is shown, not offered.
 */
@Composable
fun ChildAppDetailScreen(
    onBack: () -> Unit,
    viewModel: ChildAppDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ScreenScaffold(
        title = state.label.ifBlank { viewModel.packageName },
        subtitle = viewModel.packageName,
        onBack = onBack,
    ) {
        com.tarek.tekanet.ui.components.AppHero(
            state.label.ifBlank { viewModel.packageName },
            viewModel.packageName,
            state.icon,
        )
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppAvatar(
                    packageName = viewModel.packageName,
                    label = state.label,
                    png = state.icon,
                    size = 56.dp,
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = state.lastSeen?.let { key ->
                            // A use from an earlier year read as this year without it.
                            val thisYear = com.tarek.tekanet.core.TrustedClock.dayKey().take(4)
                            val label = com.tarek.tekanet.domain.Dates.shortLabel(key) +
                                " " + com.tarek.tekanet.domain.Dates.monthLabel(key) +
                                if (key.take(4) != thisYear) " " + key.take(4) else ""
                            stringResource(R.string.app_last_used, label)
                        }
                            ?: stringResource(R.string.app_last_used_never),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionCard(title = stringResource(R.string.app_usage_title)) {
            KeyValueRow(
                stringResource(R.string.app_today),
                if (state.todayMeasured) Size.format(state.todayBytes).asString() else "—",
            )
            // A span with no rows is a measurement never made, not zero bytes: the
            // parent's twin screen says "—" and this one said 0 بايت.
            KeyValueRow(
                stringResource(R.string.app_7),
                if (state.weekMeasured) Size.format(state.weekBytes).asString() else "—",
            )
            KeyValueRow(
                stringResource(R.string.app_30),
                if (state.monthMeasured) Size.format(state.monthBytes).asString() else "—",
            )
            if (state.todayMeasured && state.todayBytes <= 0L) {
                Text(
                    text = stringResource(R.string.child_bytes_unknown_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // The same chart as the main device's page: week, month or year, from days the
        // phone already stored. Nothing here runs while this screen is closed.
        SectionCard(title = stringResource(R.string.app_chart_title)) {
            AppUsageChartCard(
                range = state.range,
                onRangeChange = viewModel::selectRange,
                total = state.chartTotal,
                points = state.chart,
            )
            com.tarek.tekanet.ui.components.ChartStats(state.chart)
        }

        SectionCard(title = stringResource(R.string.child_app_cut_title)) {
            Text(
                text = stringResource(
                    if (state.lockedByParent) R.string.child_app_cut_parent else R.string.child_app_cut_hint,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BlockNetChips(
                packageName = viewModel.packageName,
                blocked = state.blocked,
                enabled = !state.lockedByParent,
                onBlock = { viewModel.setBlocked(it) },
            )
            state.reason?.let { reason ->
                NoticeCard(
                    text = stringResource(R.string.child_top_app_blocked, reason.asString()),
                    tone = NoticeTone.Warning,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
