package com.tarek.tekanet.ui.parent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import com.tarek.tekanet.ui.components.DividerLine
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.NumberStepper
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.RingGauge
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StuckNotice

/**
 * The package, then every phone inside it.
 *
 * The package is a size the parent typed; the consumption under it is what the phones
 * measured on Wi-Fi. They are shown side by side and never as one number, because a
 * measurement is not a promise about the bill.
 */
@Composable
fun PackageScreen(
    onBack: () -> Unit,
    viewModel: PackageViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Written as the app leaves the screen: the lock is drawn on pause and clears this view
    // model, so an unwritten change came back as it was.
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
    val measuredMb = state.measuredBytes / (1_000_000.0)

    // The system back gesture takes the same route as the arrow, so a change is written
    // whichever way the parent leaves the page.
    BackHandler { viewModel.saveAndExit(onBack) }

    ScreenScaffold(
        title = stringResource(R.string.package_title),
        subtitle = stringResource(R.string.package_subtitle),
        // Both ways out write first: the arrow and the system back gesture.
        onBack = { viewModel.saveAndExit(onBack) },
    ) {
        StuckNotice(loading = state.loading && state.error == null, onRetry = viewModel::retry)
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }
        RouterCard(packageMb = state.packageMb, measuredBytes = state.measuredBytes)

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.package_measured),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (state.monthMeasured) {
                            Size.format(state.measuredBytes).asString()
                        } else {
                            stringResource(R.string.stats_month_missing)
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (state.packageMb > 0) {
                            stringResource(
                                R.string.package_of,
                                Size.format(state.packageMb.toLong() * 1_000_000L).asString(),
                                Size.format(
                                    ((state.packageMb - measuredMb).coerceAtLeast(0.0) * 1_000_000).toLong(),
                                ).asString(),
                            )
                        } else {
                            stringResource(R.string.package_not_set)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.packageMb > 0) {
                    Spacer(Modifier.width(14.dp))
                    RingGauge(
                        progress = (measuredMb / state.packageMb).toFloat().coerceIn(0f, 1f),
                        centerValue = kotlin.math.round((measuredMb / state.packageMb) * 100)
                            .toInt().toString(),
                        centerCaption = stringResource(R.string.dash_package_percent),
                        modifier = Modifier.size(110.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.dash_package_split),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!state.parentUsageGranted) {
                Text(
                    text = stringResource(R.string.dash_package_excludes_you),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        // The size is set here, where the split between his number and the measured one
        // is explained, and saved once: the stepper used to write on every keystroke.
        SectionCard(title = stringResource(R.string.features_package)) {
            Text(
                text = stringResource(R.string.features_package_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            NumberStepper(
                value = state.packageDraftGb,
                onValueChange = viewModel::setPackageDraft,
                step = 10,
                max = 2_000,
                label = stringResource(R.string.features_package_gb),
            )
            SecondaryButton(
                text = stringResource(R.string.package_save),
                onClick = viewModel::savePackage,
                enabled = !state.saving && state.packageDraftGb * 1000 != state.packageMb,
            )
            if (state.saved) {
                NoticeCard(stringResource(R.string.detail_saved), NoticeTone.Info)
            }
        }

        SectionCard(title = stringResource(R.string.package_devices_title)) {
            state.rows.forEachIndexed { index, row ->
                if (index > 0) DividerLine()
                DevicePackageRow(row)
            }
        }

        // The three figures above are measured, package and left: printing the same three
        // again under a "totals" heading read as two different sets of numbers.
        SectionCard(title = stringResource(R.string.package_totals_title)) {
            KeyLine(
                label = stringResource(R.string.package_total_note),
                value = stringResource(R.string.package_total_note_value),
            )
        }
    }
}

@Composable
private fun DevicePackageRow(row: PackageViewModel.Row) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(row.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(
                        R.string.package_row_used,
                        if (row.monthFresh) Size.format(row.monthBytes).asString() else "—",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = if (!row.monthFresh) {
                    // The used figure above is a dash for a stale month; a remaining figure
                    // computed from those same hidden bytes contradicts it.
                    stringResource(R.string.report_not_measured)
                } else if (row.quotaOn) {
                    stringResource(R.string.package_row_left, Size.format(row.remainingBytes).asString())
                } else {
                    stringResource(R.string.package_row_no_quota)
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (row.overQuota && row.monthFresh) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (row.quotaOn) {
            Text(
                text = stringResource(
                    R.string.package_row_quota,
                    Size.format(row.quotaMb.toLong() * 1_000_000L).asString(),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (row.isParent) {
            // The controller is measured, never limited. Saying it here is the difference
            // between a phone that is counted and a phone that looks neglected.
            Text(
                text = stringResource(R.string.package_row_parent),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!row.usageAccessGranted) {
                Text(
                    text = stringResource(R.string.package_row_parent_no_access),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else if (!row.usageAccessGranted) {
            Text(
                text = stringResource(R.string.package_row_no_access),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun KeyLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(Modifier.height(4.dp))
}
