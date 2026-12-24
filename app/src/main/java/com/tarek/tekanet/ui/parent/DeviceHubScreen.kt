package com.tarek.tekanet.ui.parent

import androidx.compose.foundation.layout.Arrangement
import com.tarek.tekanet.data.model.isCurrentToday
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ProgressBar
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StatusDot
import com.tarek.tekanet.ui.components.StuckNotice
import com.tarek.tekanet.ui.components.SwitchRow

/**
 * One device, as a hub rather than one long scroll: who it is, how today looks, and a
 * row for every area behind its own button. Nothing is expanded here, so the page stays
 * short however many features exist.
 */
@Composable
fun DeviceHubScreen(
    onBack: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSection: (DeviceSection) -> Unit,
    onOpenApps: () -> Unit,
    viewModel: DeviceHubViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val device = state.device
    val settings = state.settings

    ScreenScaffold(
        title = device?.displayName ?: stringResource(R.string.detail_title),
        subtitle = device?.deviceModel?.takeIf { it.isNotBlank() },
        onBack = onBack,
    ) {
        // Removed first: after a successful removal the device document is gone, so the
        // missing branch told the parent it had been removed from another phone.
        if (state.removed) {
            NoticeCard(stringResource(R.string.hub_device_removed), NoticeTone.Info)
            SecondaryButton(text = stringResource(R.string.detail_back), onClick = onBack)
            return@ScreenScaffold
        }
        if (state.missing) {
            NoticeCard(stringResource(R.string.hub_device_missing), NoticeTone.Warning)
            SecondaryButton(text = stringResource(R.string.detail_back), onClick = onBack)
            return@ScreenScaffold
        }
        if (state.offline) {
            NoticeCard(stringResource(R.string.detail_offline), NoticeTone.Warning)
        }
        // What this phone cut off itself, which the parent could not see anywhere.
        if (state.childOwnBlocks.isNotEmpty() || !state.childOwnBlocksRead) {
            SectionCard(title = stringResource(R.string.hub_child_blocks_title)) {
                if (!state.childOwnBlocksRead) {
                    Text(
                        text = stringResource(R.string.hub_child_blocks_unread),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.childOwnBlocks.take(12).forEach { packageName ->
                        Text(
                            // The package id: this list is written by the child's own path
                            // and carries no labels.
                            text = packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        var confirmRemove by remember { mutableStateOf(false) }
        // A phone whose checks stopped is the failure nobody sees. Many phones kill a
        // background app quietly; this is where that shows up, in the same words on every
        // make of phone.
        val lastCheck = device?.lastCheckAt ?: 0L
        if (lastCheck > 0L && System.currentTimeMillis() - lastCheck > STALE_CHECK_MILLIS) {
            NoticeCard(
                text = stringResource(
                    R.string.hub_check_stale,
                    Formatters.relative(lastCheck).asString(),
                ),
                tone = NoticeTone.Warning,
            )
        }
        StuckNotice(loading = !state.settingsLoaded && state.error == null, onRetry = viewModel::retry)
        // A failed cut switch, mode chip, rename or remove used to leave the control in its
        // new position with no message at all.
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(online = device?.online == true)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (device?.online == true) {
                        stringResource(R.string.parent_online)
                    } else {
                        stringResource(R.string.parent_offline)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (device != null) {
                    Text(
                        text = if (device.lastSeenAt > 0L) {
                            stringResource(
                                R.string.detail_last_seen,
                                Formatters.relative(device.lastSeenAt).asString(),
                            )
                        } else {
                            stringResource(R.string.detail_last_seen_never)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                // A blank version is not "version 0": it is a phone that has not reported
                // since this build was installed.
                text = if (device?.appVersion.isNullOrBlank()) {
                    stringResource(R.string.hub_no_version_yet)
                } else {
                    stringResource(R.string.detail_app_version, device?.appVersion.orEmpty())
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // The headline number stays here; the rest of the dashboard is one tap away.
        SectionCard(title = stringResource(R.string.detail_stats)) {
            Text(
                text = if (state.today == null) {
                    stringResource(R.string.detail_no_day)
                } else {
                    // A document from 09:00 yesterday is not today's number.
                    if (state.today.isCurrentToday()) {
                        Size.format(state.today?.totalBytes ?: 0L)
                    } else {
                        "—"
                    }
                },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (settings.wifiQuotaEnabled && settings.wifiQuotaMb > 0) {
                // The month so far, as the phone counted it: the same number the tunnel
                // cuts on, so this card cannot promise data the phone has already spent.
                // A number from an earlier month is not this month's use.
                // One rule for every screen: no rows at all is unknown, a month short of
                // days is shown with the days it covers.
                val freshMonth = com.tarek.tekanet.domain.MonthCoverage.isShowable(
                    device?.monthKey,
                    com.tarek.tekanet.core.TrustedClock.monthKey(),
                    device?.monthDays ?: 0,
                )
                // Unknown is not zero: an empty bar and "the whole quota is left" was the
                // not-measured rule missed for the month here.
                if (!freshMonth) {
                    Text(
                        text = stringResource(R.string.stats_month_missing),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val usedMb = (device?.monthBytes ?: 0L) / 1_000_000.0
                    if (!com.tarek.tekanet.domain.MonthCoverage.isComplete(
                            device?.monthDays ?: 0,
                            com.tarek.tekanet.core.TrustedClock.dayKey(),
                        )
                    ) {
                        // Shown with what it covers: the number is real, the month is not
                        // complete, and both have to be visible at once.
                        Text(
                            text = stringResource(
                                R.string.month_partial_coverage,
                                device?.monthDays ?: 0,
                                com.tarek.tekanet.domain.MonthCoverage.daysElapsed(
                                    com.tarek.tekanet.core.TrustedClock.dayKey(),
                                ),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ProgressBar(fraction = (usedMb / settings.wifiQuotaMb).toFloat())
                    Text(
                        text = stringResource(
                            R.string.detail_quota_left,
                            Size.format(((settings.wifiQuotaMb - usedMb).coerceAtLeast(0.0) * 1_000_000).toLong()),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = if ((device?.lastCheckAt ?: 0L) > 0L) {
                    stringResource(
                        if (device?.onWifi == true) R.string.hub_last_check else R.string.hub_last_check_off_wifi,
                        Formatters.relative(device?.lastCheckAt ?: 0L).asString(),
                    )
                } else {
                    stringResource(R.string.hub_last_check_never)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrimaryButton(
                text = stringResource(R.string.hub_stats_button),
                onClick = onOpenStats,
            )
        }

        // The device-wide internet control: a mode, and the switch that only that mode
        // lets act. Written the moment it changes, because it is an instruction to a
        // phone, not a setting waiting for a save button.
        SectionCard(title = stringResource(R.string.hub_internet_title)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.cutMode == CutMode.AUTO,
                    onClick = { viewModel.setCutMode(CutMode.AUTO) },
                    label = { Text(stringResource(R.string.hub_cut_auto)) },
                )
                FilterChip(
                    selected = settings.cutMode == CutMode.MANUAL,
                    onClick = { viewModel.setCutMode(CutMode.MANUAL) },
                    label = { Text(stringResource(R.string.hub_cut_manual)) },
                )
            }
            Text(
                text = if (settings.cutMode == CutMode.MANUAL) {
                    stringResource(R.string.hub_cut_manual_hint)
                } else {
                    stringResource(R.string.hub_cut_auto_hint)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SwitchRow(
                title = stringResource(R.string.hub_cut_switch),
                checked = settings.cutInternet,
                enabled = settings.cutMode == CutMode.MANUAL,
                onCheckedChange = viewModel::setCutInternet,
            )
            if (settings.cutMode == CutMode.AUTO) {
                Text(
                    text = stringResource(R.string.hub_cut_auto_disabled),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (settings.cutMode == CutMode.MANUAL && settings.cutInternet) {
                NoticeCard(stringResource(R.string.hub_cut_on), NoticeTone.Warning)
            }
            // The switch is a Wi-Fi switch. Saying which connection the device is on is
            // the difference between a cut that is working and a cut that cannot bite.
            Text(
                text = if (device?.onWifi == true) {
                    stringResource(R.string.hub_device_on_wifi)
                } else {
                    stringResource(R.string.hub_device_off_wifi)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        HubRow(
            title = stringResource(R.string.features_quota),
            subtitle = if (settings.wifiQuotaEnabled) {
                stringResource(
                    R.string.hub_quota_on,
                    Size.format(settings.wifiQuotaMb.toLong() * 1_000_000L),
                )
            } else {
                stringResource(R.string.hub_off)
            },
            onClick = { onOpenSection(DeviceSection.QUOTA) },
        )
        HubRow(
            title = stringResource(R.string.detail_blocking),
            // The row is about blocking, and it reported foreground-only: it read "off"
            // while blocked apps were still enforced.
            subtitle = if (settings.foregroundOnly ||
                settings.blockedApps.isNotEmpty() ||
                (settings.cutMode == com.tarek.tekanet.data.model.CutMode.MANUAL && settings.cutInternet)
            ) {
                stringResource(R.string.status_on)
            } else {
                stringResource(R.string.hub_off)
            },
            onClick = { onOpenSection(DeviceSection.BLOCKING) },
        )
        // The name, and the way out of the family. Both were missing entirely: a phone
        // could be added and never renamed, and never removed.
        SectionCard(title = stringResource(R.string.hub_name_title)) {
            OutlinedTextField(
                value = state.renameDraft,
                onValueChange = viewModel::setRenameDraft,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.hub_name_label)) },
            )
            SecondaryButton(
                text = stringResource(R.string.hub_name_save),
                onClick = viewModel::rename,
                enabled = state.renameDraft.isNotBlank(),
            )
            if (state.renamed) {
                NoticeCard(stringResource(R.string.detail_saved), NoticeTone.Info)
            }
        }
        SectionCard(title = stringResource(R.string.hub_remove_title)) {
            Text(
                text = stringResource(R.string.hub_remove_body),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SecondaryButton(
                text = stringResource(R.string.hub_remove_action),
                onClick = { confirmRemove = true },
                enabled = !state.removing,
            )
        }
        if (confirmRemove) {
            AlertDialog(
                onDismissRequest = { confirmRemove = false },
                title = { Text(stringResource(R.string.hub_remove_title)) },
                text = { Text(stringResource(R.string.hub_remove_confirm)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmRemove = false
                        viewModel.removeDevice()
                    }) { Text(stringResource(R.string.hub_remove_action)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmRemove = false }) {
                        Text(stringResource(R.string.hub_remove_cancel))
                    }
                },
            )
        }
        HubRow(
            title = stringResource(R.string.permissions_title),
            subtitle = permissionsSummary(
                usageAccess = device?.usageAccessGranted == true,
                vpn = device?.vpnConsent == true,
                notifications = device?.notificationsGranted == true,
                monitoring = device?.monitoringActive == true,
            ),
            onClick = { onOpenSection(DeviceSection.PERMISSIONS) },
        )
        HubRow(
            title = stringResource(R.string.hub_apps_title),
            subtitle = stringResource(R.string.hub_apps_sub),
            onClick = onOpenApps,
        )
        Spacer(Modifier.height(8.dp))
    }
}

/** Two hours: eight missed quarter-hour checks is no longer a slow phone. */
private const val STALE_CHECK_MILLIS = 2 * 60 * 60 * 1000L

@Composable
private fun HubRow(title: String, subtitle: String, onClick: () -> Unit) {
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilterChip(
                selected = false,
                onClick = onClick,
                label = { Text(stringResource(R.string.tile_open)) },
            )
        }
    }
}

@Composable
private fun permissionsSummary(
    usageAccess: Boolean,
    vpn: Boolean,
    notifications: Boolean,
    monitoring: Boolean,
): String {
    // Four, the same four the permissions page shows: counting three made the row say
    // "3 من 4" on a phone where all four were granted.
    val granted = listOf(usageAccess, vpn, notifications, monitoring).count { it }
    return if (granted == 4) {
        stringResource(R.string.hub_permissions_all)
    } else {
        stringResource(R.string.hub_permissions_some, granted.toString())
    }
}
