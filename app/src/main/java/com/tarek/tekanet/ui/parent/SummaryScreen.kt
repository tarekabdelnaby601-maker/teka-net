package com.tarek.tekanet.ui.parent

import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.NoticeCard
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.domain.SummaryPeriod
import com.tarek.tekanet.ui.components.KeyValueRow
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StuckNotice

/**
 * The summary: pick a period, read the numbers. Nothing here enforces anything.
 *
 * A missing day is named as missing. Showing it as zero would make an unmeasured month look
 * like a quiet one, which is the first thing anyone checking these numbers would catch.
 */
@Composable
fun SummaryScreen(
    onBack: () -> Unit,
    viewModel: SummaryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ScreenScaffold(
        title = stringResource(R.string.summary_title),
        subtitle = stringResource(R.string.summary_subtitle),
        onBack = onBack,
        onRefresh = viewModel::retry,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PeriodChip(
                label = stringResource(R.string.summary_period_today),
                selected = state.kind == SummaryViewModel.Kind.TODAY,
                onClick = { viewModel.select(SummaryViewModel.Kind.TODAY) },
            )
            PeriodChip(
                label = stringResource(R.string.summary_period_week),
                selected = state.kind == SummaryViewModel.Kind.WEEK,
                onClick = { viewModel.select(SummaryViewModel.Kind.WEEK) },
            )
            PeriodChip(
                label = stringResource(R.string.summary_period_month),
                selected = state.kind == SummaryViewModel.Kind.MONTH,
                onClick = { viewModel.select(SummaryViewModel.Kind.MONTH) },
            )
            PeriodChip(
                label = stringResource(R.string.summary_period_day),
                selected = state.kind == SummaryViewModel.Kind.ONE_DAY,
                onClick = { viewModel.select(SummaryViewModel.Kind.ONE_DAY) },
            )
            PeriodChip(
                label = stringResource(R.string.summary_period_month_pick),
                selected = state.kind == SummaryViewModel.Kind.ONE_MONTH,
                onClick = { viewModel.select(SummaryViewModel.Kind.ONE_MONTH) },
            )
        }

        // A list to choose from, never a field to type a date into.
        if (state.kind == SummaryViewModel.Kind.ONE_DAY) {
            DayPicker(
                chosen = (state.period as? SummaryPeriod.OneDay)?.date
                    ?: state.dayChoices.firstOrNull(),
                choices = state.dayChoices,
                onPick = viewModel::pickDay,
            )
        }
        if (state.kind == SummaryViewModel.Kind.ONE_MONTH) {
            MonthPicker(
                choices = state.monthChoices,
                chosen = (state.period as? SummaryPeriod.OneMonth)?.month
                    ?: state.monthChoices.firstOrNull(),
                onPick = viewModel::pickMonth,
            )
        }

        StuckNotice(loading = state.loading, onRetry = viewModel::retry)

        state.error?.let { error ->
            SectionCard {
                Text(
                    text = error.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (state.readFailed && state.devices.isEmpty()) {
            NoticeCard(stringResource(R.string.summary_read_failed), NoticeTone.Warning)
        }

        if (state.noDevices) {
            SectionCard {
                Text(
                    text = stringResource(R.string.summary_no_devices),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }

        if (!state.loading && state.nothingMeasured) {
            SectionCard {
                Text(
                    text = stringResource(R.string.summary_nothing),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }

        // Not while loading: nothingMeasured is false until a read lands, so the first
        // frame drew "إجمالي الفترة: 0 بايت" before any number existed.
        if (!state.loading && !state.noDevices && !state.nothingMeasured) {
            SectionCard(title = stringResource(R.string.summary_total)) {
                Text(
                    text = if (state.readFailed && state.devices.isEmpty()) {
                        "—"
                    } else {
                        Size.format(state.totalBytes).asString()
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (state.periodLabel.isNotBlank()) {
                    Text(
                        text = state.periodLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.missingDays > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.summary_missing_days,
                            state.missingDays,
                            state.missingDays,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = stringResource(R.string.summary_missing_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionCard(title = stringResource(R.string.summary_devices)) {
                state.devices.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!row.measured) {
                                Text(
                                    text = stringResource(R.string.summary_device_none),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else if (row.missingDays > 0) {
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.summary_missing_days,
                                        row.missingDays,
                                        row.missingDays,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = if (row.measured) {
                                stringResource(
                                    R.string.summary_device_row,
                                    Size.format(row.bytes).asString(),
                                    row.sharePercent.toString(),
                                )
                            } else {
                                stringResource(R.string.summary_device_missing)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.topApps.isNotEmpty()) {
                SectionCard(title = stringResource(R.string.summary_apps)) {
                    state.topApps.forEach { app ->
                        com.tarek.tekanet.ui.components.AppUsageLine(app.packageName, app.label, app.totalBytes)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun DayPicker(chosen: String?, choices: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.summary_pick_day),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { open = true }) {
                Text(
                    text = chosen?.let { "${Dates.shortLabel(it)} ${Dates.monthLabel(it)}" }
                        ?: stringResource(R.string.summary_pick_day),
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                choices.forEach { date ->
                    DropdownMenuItem(
                        text = { Text("${Dates.shortLabel(date)} ${Dates.monthLabel(date)}") },
                        onClick = {
                            open = false
                            onPick(date)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthPicker(choices: List<String>, chosen: String?, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label: (String) -> String = { key ->
        val index = key.split("-").getOrNull(1)?.toIntOrNull()
        val name = index?.let { Dates.ARABIC_MONTHS.getOrNull(it - 1) } ?: key
        "$name ${key.take(4)}"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.summary_pick_month),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { open = true }) {
                Text(text = chosen?.let(label) ?: stringResource(R.string.summary_pick_month))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                choices.forEach { month ->
                    DropdownMenuItem(
                        text = { Text(label(month)) },
                        onClick = {
                            open = false
                            onPick(month)
                        },
                    )
                }
            }
        }
    }
}
