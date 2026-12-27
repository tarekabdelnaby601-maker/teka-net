package com.tarek.tekanet.ui.child

import com.tarek.tekanet.ui.components.SectionCard
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.domain.UsageRange
import com.tarek.tekanet.ui.components.Bar
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.UsageBarChart
import com.tarek.tekanet.ui.components.UsageRangeChips
import com.tarek.tekanet.ui.theme.MintBright
import com.tarek.tekanet.ui.theme.Radius
import com.tarek.tekanet.ui.theme.Space

/**
 * The usage panel: the days, weeks, months and the year, away from the home screen.
 *
 * The home is a ring, three cards and today's biggest apps. Everything about a range - the
 * chips, the bars, the split by app - is here, behind one button, so no number on the home
 * means two different things depending on a chip.
 */
@Composable
fun UsagePanelScreen(
    onBack: () -> Unit,
    viewModel: UsagePanelViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    UsagePanelContent(
        state = state,
        onBack = onBack,
        onPick = viewModel::setRange,
        onPickDate = viewModel::setFromDate,
    )
}

@Composable
fun UsagePanelContent(
    state: UsagePanelViewModel.UiState,
    onBack: () -> Unit,
    onPick: (UsageRange) -> Unit,
    onPickDate: (String?) -> Unit,
) {
    ScreenScaffold(
        title = stringResource(R.string.usage_panel_title),
        onBack = onBack,
    ) {
        UsageRangeChips(
            range = state.range,
            fromDate = state.fromDate,
            onPick = onPick,
            onPickDate = onPickDate,
        )

        // Said out loud while the range is being added up: the chips change at once and the
        // numbers arrive a moment later, and silence read as "this range is empty".
        if (state.loading) {
            Text(
                text = stringResource(R.string.usage_panel_loading),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = Size.format(state.total).asString(),
                style = MaterialTheme.typography.headlineSmall,
            )
            // Said out loud, because an unmeasured day is not a zero: the range's total is
            // only over the days this phone really wrote down.
            Text(
                text = pluralStringResource(
                    R.plurals.usage_panel_measured,
                    state.measuredDays,
                    state.measuredDays.toString(),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.nothingStored) {
            NoticeCard(
                text = stringResource(R.string.usage_panel_nothing),
                tone = NoticeTone.Warning,
            )
        }

        if (state.bars.size > 7) {
            SectionCard(title = stringResource(R.string.grid_title)) {
                com.tarek.tekanet.ui.components.DayGrid(
                    state.bars.map { Bar(label = it.label, wifi = it.bytes, measured = it.measured) },
                ) { Size.format(it).asString() }
            }
        }

        val counted = state.bars.filter { it.measured }
        if (counted.isNotEmpty()) {
            Text(
                stringResource(R.string.chart_average, Size.format(counted.sumOf { it.bytes } / counted.size).asString()),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (state.bars.isNotEmpty()) {
            UsageBarChart(
                bars = state.bars.map { bar ->
                    Bar(label = bar.label, wifi = bar.bytes, measured = bar.measured)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(208.dp),
                wifiColor = MintBright,
            )
        }

        if (state.chartTrimmed) {
            // The chart is shorter than the range on purpose: the numbers above are for the
            // whole range, and a silently short chart would read as the whole story.
            Text(
                text = stringResource(R.string.usage_panel_chart_trimmed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.apps.isNotEmpty()) {
            Text(
                text = stringResource(
                    if (state.range == UsageRange.DAY) {
                        R.string.usage_panel_apps_today
                    } else {
                        R.string.usage_panel_apps_range
                    },
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Space.x3),
            ) {
                state.apps.forEach { row -> AppUsageRow(row) }
            }
        }

        if (state.futureRejected) {
            Text(
                text = stringResource(R.string.child_range_future),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Box(Modifier.padding(bottom = Space.x4))
    }
}

/**
 * One app's line: name, its size, and a bar against the biggest app in the range.
 *
 * The bar is the same length for the same share whatever the range is, so today's list and
 * a year's list read the same way.
 */
@Composable
private fun AppUsageRow(row: UsagePanelViewModel.AppRow) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = Size.format(row.bytes).asString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(Radius.pill))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    // A bar too thin to see is a bar that reads as zero: two percent is the
                    // floor for an app that used anything at all.
                    .fillMaxWidth(row.share.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(accent()),
            )
        }
    }
}

@Composable
private fun accent(): Color = MintBright
