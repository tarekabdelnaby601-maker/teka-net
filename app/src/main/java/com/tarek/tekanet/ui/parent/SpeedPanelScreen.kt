package com.tarek.tekanet.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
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
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StatusDot
import com.tarek.tekanet.ui.components.StuckNotice
import com.tarek.tekanet.ui.components.heroSurface
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Color

/**
 * Average speed, per device and per app.
 *
 * One number, said once, in the line under the title: bytes over the period divided by the
 * time the phone was actually on Wi-Fi. It is not a speed test and the panel says so.
 */
/** Seconds under a minute are shown as seconds: "0 دقيقة" next to a speed is nonsense. */
@Composable
private fun connectedTime(seconds: Long): String = if (seconds < 60L) {
    stringResource(R.string.speed_panel_seconds, seconds.toString())
} else {
    stringResource(R.string.speed_panel_minutes, (seconds / 60L).toString())
}

@Composable
fun SpeedPanelScreen(
    onBack: () -> Unit,
    viewModel: SpeedPanelViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ScreenScaffold(
        title = stringResource(R.string.speed_panel_title),
        onBack = onBack,
        onRefresh = viewModel::retry,
    ) {
        Text(
            text = stringResource(R.string.speed_panel_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                SpeedPanelViewModel.Period.TODAY to R.string.period_today,
                SpeedPanelViewModel.Period.WEEK to R.string.period_week,
                SpeedPanelViewModel.Period.MONTH to R.string.speed_last_30,
            ).forEach { (period, label) ->
                FilterChip(
                    selected = state.period == period,
                    onClick = { viewModel.setPeriod(period) },
                    label = { Text(stringResource(label)) },
                )
            }
        }

        StuckNotice(loading = state.loading && state.devices.isEmpty(), onRetry = viewModel::retry)
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }

        if (!state.loading && state.devices.isEmpty()) {
            Text(
                text = stringResource(R.string.speed_panel_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // The speed card: the fastest average of the period, and whose it is.
        state.devices.filter { it.mbps != null }.maxByOrNull { it.mbps ?: 0.0 }?.let { fastest ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heroSurface(0L, 0L)
                    .padding(20.dp),
            ) {
                Text(
                    stringResource(R.string.speed_fastest),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
                Text(
                    stringResource(R.string.speed_panel_device_avg, viewModel.format(fastest.mbps!!)),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
                Text(fastest.name, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            }
        }

        state.devices.forEach { device ->
            SectionCard(title = device.name) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(online = device.online)
                    Spacer(Modifier.width(8.dp))
                    if (device.mbps != null) {
                        Text(
                            text = stringResource(
                                R.string.speed_panel_device_avg,
                                viewModel.format(device.mbps),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        // No connected time means no average. A zero would be a lie and an
                        // infinity would be nonsense, so it says "—" and explains.
                        Text(
                            text = "—",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = when {
                        device.mbps != null -> stringResource(
                            R.string.speed_panel_connected,
                            connectedTime(device.connectedSeconds),
                            Size.format(device.bytes).asString(),
                        )
                        // A failed read is not a fact about the child's phone.
                        device.readFailed -> stringResource(R.string.speed_panel_read_failed)
                        // Connected and simply moved nothing is not the same fact as never
                        // connected, and the two must not share a sentence.
                        device.idleOnly -> stringResource(R.string.speed_panel_idle)
                        // Data moved but the connected time was never recorded.
                        device.partialHistory -> stringResource(R.string.speed_panel_time_missing)
                        else -> stringResource(R.string.speed_panel_no_time)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (device.partialHistory && state.period != SpeedPanelViewModel.Period.TODAY) {
                    Text(
                        text = stringResource(R.string.speed_panel_partial),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (device.shortTime && device.mbps != null) {
                    // The denominator needs the service alive; the numerator does not. A
                    // phone that sat dead for hours would otherwise show a confident wrong
                    // number, so the panel says which way the doubt goes.
                    Text(
                        text = stringResource(R.string.speed_panel_short_time),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (device.apps.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.speed_panel_apps),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    device.apps.forEach { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(
                                    R.string.speed_panel_app_avg,
                                    viewModel.format(app.mbps),
                                    app.sharePercent.toString(),
                                ),
                                style = MaterialTheme.typography.labelSmall,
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
