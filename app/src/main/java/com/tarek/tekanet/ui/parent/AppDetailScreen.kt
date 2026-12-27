package com.tarek.tekanet.ui.parent

import com.tarek.tekanet.ui.components.SecondaryButton
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import com.tarek.tekanet.data.model.isCurrentToday
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.AppAvatar
import com.tarek.tekanet.ui.components.KeyValueRow
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.NumberStepper
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StuckNotice
import com.tarek.tekanet.ui.components.AppUsageChartCard
import com.tarek.tekanet.ui.components.SwitchRow

/**
 * One app on one device. Everything here is a rule the app already enforces for a single
 * package, so the parent sets it where the app is, not in a list of package names.
 */
@Composable
fun AppDetailScreen(
    onBack: () -> Unit,
    viewModel: AppDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Written as the app leaves the screen, not only from the save button: the app lock is
    // drawn on pause and clears this view model, so an unwritten switch came back as it was
    // while the parent had already seen it flipped.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP
            ) {
                viewModel.saveFromBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val settings = state.settings
    val packageName = viewModel.packageName
    val label = state.info?.label ?: packageName
    val todayApp = state.today?.apps?.firstOrNull { it.packageName == packageName }

    // The system back gesture takes the same route as the arrow, so a change is written
    // whichever way the parent leaves the page.
    BackHandler { viewModel.saveAndExit(onBack) }

    ScreenScaffold(
        title = label,
        subtitle = packageName,
        // Both ways out write first: the arrow and the system back gesture.
        onBack = { viewModel.saveAndExit(onBack) },
    ) {
        com.tarek.tekanet.ui.components.AppHero(label, packageName, state.png)
        StuckNotice(loading = !state.settingsLoaded && state.error == null, onRetry = viewModel::retry)
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppAvatar(packageName = packageName, label = label, png = state.png, size = 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        // Dashed when the history could not be read: "never used" is a claim
                        // about the child's phone, and a network error cannot make it.
                        text = when {
                            !state.historyMeasured -> "—"
                            state.lastUsedDate != null -> stringResource(
                                R.string.app_last_used,
                                com.tarek.tekanet.domain.Dates.dayMonthLabel(state.lastUsedDate!!),
                            )
                            else -> stringResource(R.string.app_last_used_never)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionCard(title = stringResource(R.string.app_usage_title)) {
            // No row for today is a day the phone did not report, not a measured zero.
            KeyValueRow(
                stringResource(R.string.app_today),
                // The day carries the date; the app row carries the bytes.
                todayApp?.takeIf { state.today.isCurrentToday() }?.let { Size.format(it.totalBytes).asString() } ?: "—",
            )
            KeyValueRow(
                stringResource(R.string.app_7),
                if (state.historyMeasured && state.weekHasRow) Size.format(state.bytes7).asString() else "—",
            )
            KeyValueRow(
                stringResource(R.string.app_30),
                if (state.historyMeasured && state.monthHasRow) Size.format(state.bytes30).asString() else "—",
            )
        }

        // The chart: the app's own numbers, week, month or year, from days already stored.
        SectionCard(title = stringResource(R.string.app_chart_title)) {
            AppUsageChartCard(
                range = state.range,
                onRangeChange = viewModel::selectRange,
                total = state.chartTotal,
                points = state.chart,
            )
            com.tarek.tekanet.ui.components.ChartStats(state.chart)
        }

        val blockedNow = packageName in settings.blockedApps
        SectionCard(title = stringResource(R.string.app_rules)) {
            SwitchRow(
                title = stringResource(R.string.app_block),
                // "منع الإنترنت" was the same label in both states, so a father could not
                // tell whether he was blocking the app or giving it back.
                subtitle = if (blockedNow) {
                    stringResource(R.string.app_block_on)
                } else {
                    stringResource(R.string.app_block_off)
                },
                checked = blockedNow,
                onCheckedChange = viewModel::setBlocked,
            )
            if (state.capBlocked) {
                // Said, and the switch above refuses: the app is stopped by today's own cap,
                // which is the phone's decision and lifts itself at midnight.
                Text(
                    text = stringResource(R.string.app_cap_blocked_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SwitchRow(
                title = stringResource(R.string.bg_block),
                subtitle = stringResource(R.string.bg_block_hint),
                checked = packageName in settings.backgroundBlocked,
                onCheckedChange = { on ->
                    viewModel.edit {
                        it.copy(
                            backgroundBlocked = if (on) {
                                (it.backgroundBlocked + packageName).distinct()
                            } else {
                                it.backgroundBlocked - packageName
                            },
                        )
                    }
                },
            )
            SwitchRow(
                title = stringResource(R.string.app_always),
                // Both on at once reads as a promise the app does not keep: blocking wins.
                subtitle = if (blockedNow) {
                    stringResource(R.string.app_always_blocked_note)
                } else {
                    stringResource(R.string.app_always_hint)
                },
                checked = packageName in settings.whitelist,
                onCheckedChange = viewModel::setAlwaysAllowed,
            )
        }

        SectionCard(title = stringResource(R.string.app_limits)) {
            NumberStepper(
                value = settings.perAppDataLimitsMb[packageName] ?: 0,
                onValueChange = viewModel::setDataLimit,
                label = stringResource(R.string.app_data_limit),
                step = 250,
                max = 50_000,
            )
            val applied by viewModel.appliedToAll.collectAsStateWithLifecycle()
            if ((settings.perAppDataLimitsMb[packageName] ?: 0) > 0) {
                SecondaryButton(
                    text = stringResource(R.string.limit_all),
                    onClick = viewModel::applyLimitToAll,
                    enabled = state.settingsLoaded,
                )
                applied?.let {
                    Text(
                        text = stringResource(R.string.limit_all_done, it),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = stringResource(R.string.app_data_limit_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.saved) {
            NoticeCard(stringResource(R.string.detail_saved), NoticeTone.Info)
        }
        PrimaryButton(
            text = stringResource(R.string.detail_save),
            onClick = viewModel::save,
            enabled = state.settingsLoaded,
            loading = state.saving,
        )
        Spacer(Modifier.height(8.dp))
    }
}
