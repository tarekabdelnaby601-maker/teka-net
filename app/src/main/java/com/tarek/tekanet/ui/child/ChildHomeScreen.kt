package com.tarek.tekanet.ui.child

import android.content.Intent
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import com.tarek.tekanet.ui.components.ListRow
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.data.usage.SpeedTest
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.AppAvatar
import com.tarek.tekanet.ui.components.AskForNotificationPermission
import com.tarek.tekanet.ui.components.KeyValueRow
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ProgressBar
import com.tarek.tekanet.ui.components.RingGauge
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StuckNotice
import com.tarek.tekanet.ui.components.SkeletonBlock
import com.tarek.tekanet.ui.components.StatusDot
import com.tarek.tekanet.ui.components.SwitchRow
import com.tarek.tekanet.ui.theme.MintBright
import com.tarek.tekanet.data.repository.CutReason

/**
 * The child's screen: data, and his own say over it.
 *
 * Today's data in the ring with what is left of the month beside it, the ten apps that
 * used the most, a panel where he can cut any app off himself, one switch for his own
 * limit notices, and three plain status lines. No minutes anywhere.
 */
@Composable
fun ChildHomeScreen(
    /** The way back to the code entry when this phone has no family. */
    onJoinFamily: () -> Unit = {},
    onOpenApps: () -> Unit,
    onOpenPermissions: () -> Unit,
    /** The self test. Low on the page, and reachable without a code: a child phone has none. */
    onOpenSelfTest: () -> Unit = {},
    viewModel: ChildHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val speedTest by viewModel.speedTest.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Pairing is chosen at launch, so the app restarts into it - but only for the wipe this
    // person asked for. Keyed on orphaned, a phone the parent removed recreated itself every
    // time the listener answered and the re-pair card could never be tapped.
    LaunchedEffect(state.resetWiped) {
        if (state.resetWiped) (context as? android.app.Activity)?.recreate()
    }
    AskForNotificationPermission()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val accuracy by viewModel.accuracy.collectAsStateWithLifecycle()
    val permissions = remember { com.tarek.tekanet.data.usage.DevicePermissions(context) }

    // Coming back from "install unknown apps" must clear the notice by itself.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshUpdatePermission()
        viewModel.refresh()
        onPauseOrDispose { }
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { viewModel.startProtection() }

    // The app cannot do its job without these two, so the home waits behind them - but not
    // when this phone has been removed from the family: the permissions screen hid the card
    // that says so, so a removed phone with one revoked permission never learned it was out.
    if (!state.hasUsageAccess || !state.vpnPrepared) {
        if (state.orphaned) {
            ScreenScaffold(title = stringResource(R.string.app_name)) {
                NoticeCard(stringResource(R.string.child_orphan_title), NoticeTone.Warning)
                // Two ways out, both named: pair again with a code, or wipe and start over.
                PrimaryButton(
                    text = stringResource(R.string.child_join_again),
                    onClick = onJoinFamily,
                )
                SecondaryButton(
                    text = stringResource(R.string.child_orphan_action),
                    onClick = { viewModel.resetPairing() },
                )
            }
            return
        }
        ChildPermissionsScreen(
            usageGranted = state.hasUsageAccess,
            vpnPrepared = state.vpnPrepared,
            notificationsOk = state.notificationsOk,
            batteryOk = state.batteryOk,
            onOpenUsage = { context.startActivity(permissions.usageAccessIntent()) },
            onRequestVpn = {
                val intent: Intent? = VpnService.prepare(context)
                if (intent != null) vpnLauncher.launch(intent) else viewModel.startProtection()
            },
            onOpenNotifications = { context.startActivity(permissions.notificationsIntent()) },
            onOpenBattery = { permissions.openBatterySettings(context) },
            onRecheck = { viewModel.refreshPermissions() },
        )
        return
    }

    // A filter that was killed comes back on its own: the phone is supposed to be
    // protected, so being in the app is reason enough to start it again. The service is
    // idempotent, so a filter that is already up ignores this.
    androidx.lifecycle.compose.LifecycleResumeEffect(state.vpnActive) {
        if (!state.vpnActive && state.hasBlocks && state.onWifi) viewModel.startProtection()
        onPauseOrDispose { }
    }

    ChildHomeContent(
        state = state,
        speedTest = speedTest,
        actions = ChildHomeActions(
            onJoinFamily = onJoinFamily,
            onOpenApps = onOpenApps,
            onOpenPermissions = onOpenPermissions,
            onOpenSelfTest = onOpenSelfTest,
            onResetPairing = viewModel::resetPairing,
            onRetryMembers = viewModel::retryMembersWrite,
            onRefresh = viewModel::refresh,
            onStartProtection = viewModel::startProtection,
            onRetryUpdate = viewModel::retryUpdate,
            onRunSpeedTest = viewModel::runSpeedTest,
            onSetDataNotices = viewModel::setDataNotices,
            onExitPreview = viewModel::exitPreview,
            onClearPreviewError = viewModel::clearPreviewCodeError,
            onInstallUpdate = viewModel::installUpdate,
            onDownloadUpdate = viewModel::downloadUpdate,
            onOpenInstallSettings = viewModel::openInstallSettings,
            onMeasureAccuracy = viewModel::measureAccuracy,
        ),
        update = update,
        accuracy = accuracy,
    )
}

/**
 * Everything a person can act on from this phone, without the view model.
 *
 * Split out for the same reason as the apps list: the screen could only be seen on a phone
 * that had joined a family, so its layout was never looked at while it was being designed.
 */
data class ChildHomeActions(
    val onJoinFamily: () -> Unit = {},
    val onOpenApps: () -> Unit = {},
    val onOpenPermissions: () -> Unit = {},
    val onOpenSelfTest: () -> Unit = {},
    val onResetPairing: () -> Unit = {},
    val onRetryMembers: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onStartProtection: () -> Unit = {},
    val onRetryUpdate: () -> Unit = {},
    val onRunSpeedTest: () -> Unit = {},
    val onSetDataNotices: (Boolean) -> Unit = {},
    /** Back to the parent's side from a preview, after the control code. */
    val onExitPreview: (String) -> Unit = {},
    val onClearPreviewError: () -> Unit = {},
    val onInstallUpdate: () -> Unit = {},
    val onDownloadUpdate: () -> Unit = {},
    val onOpenInstallSettings: () -> Unit = {},
    val onMeasureAccuracy: () -> Unit = {},
)

@Composable
fun ChildHomeContent(
    state: ChildHomeViewModel.UiState,
    speedTest: ChildHomeViewModel.SpeedTestState,
    actions: ChildHomeActions = ChildHomeActions(),
    update: com.tarek.tekanet.domain.AppUpdater.State = com.tarek.tekanet.domain.AppUpdater.State(),
    accuracy: ChildHomeViewModel.Accuracy = ChildHomeViewModel.Accuracy(),
) {
    val context = LocalContext.current
    val permissions = remember { com.tarek.tekanet.data.usage.DevicePermissions(context) }
    // The way back. The switch lives on the parent's settings page, which this preview
    // cannot reach, so without this row the phone would be stuck in the child's side.
    var exitDialog by remember { mutableStateOf(false) }
    ScreenScaffold(
        title = stringResource(R.string.child_home_title),
        subtitle = state.familyName.takeIf { it.isNotBlank() },
    ) {
        if (state.previewChild) {
            NoticeCard(
                text = stringResource(R.string.preview_child_banner),
                tone = NoticeTone.Info,
            )
            SecondaryButton(
                text = stringResource(R.string.preview_child_exit_title),
                onClick = { exitDialog = true },
            )
            if (exitDialog) {
                ExitPreviewDialog(
                    rejected = state.previewCodeRejected,
                    onDismiss = {
                        exitDialog = false
                        actions.onClearPreviewError()
                    },
                    onConfirm = actions.onExitPreview,
                )
            }
        }
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }
        if (state.orphaned) {
            NoticeCard(stringResource(R.string.child_orphan_title), NoticeTone.Warning)
            Text(
                text = stringResource(R.string.child_orphan_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrimaryButton(
                text = stringResource(R.string.child_join_again),
                onClick = actions.onJoinFamily,
            )
            SecondaryButton(
                text = stringResource(R.string.child_orphan_action),
                onClick = { actions.onResetPairing() },
            )
        }

        if (state.membersWriteFailed) {
            // Nothing on screen said the join's member write had failed, and a phone that
            // is not in the member list never sees the family's update document.
            NoticeCard(stringResource(R.string.child_members_failed), NoticeTone.Warning)
            SecondaryButton(
                text = stringResource(R.string.child_members_retry),
                onClick = actions.onRetryMembers,
            )
        }

        // The parent's screens all have this: a failed read left the child on a skeleton
        // with no way to ask again.
        StuckNotice(loading = state.loading, onRetry = actions.onRefresh)

        SectionCard {
            if (state.loading) {
                // The shape of the numbers that are coming, so nothing jumps when they
                // land. No spinner: a spinner is a thing that keeps redrawing itself.
                SkeletonBlock(height = 148.dp)
                Spacer(Modifier.height(10.dp))
                SkeletonBlock(height = 14.dp, widthFraction = 0.6f, small = true)
            } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RingGauge(
                    progress = if (state.quotaBytes > 0L) {
                        state.monthBytes.toFloat() / state.quotaBytes.toFloat()
                    } else {
                        0f
                    },
                    // The arc is the month, so the middle of the ring is the month too.
                    // It used to put today's bytes in the middle of a month's arc.
                    // A month that could not be read is not zero: dash it rather than show
                    // the whole quota as still available.
                    centerValue = if (state.monthMeasured) {
                        Size.format(state.monthBytes)
                    } else {
                        "—"
                    },
                    centerCaption = stringResource(
                        R.string.child_ring_caption,
                        if (state.todayMeasured) {
                            Size.format(state.todayBytes)
                        } else {
                            stringResource(R.string.report_not_measured)
                        },
                    ),
                    modifier = Modifier.size(148.dp),
                )
                Spacer(Modifier.width(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.child_hero_remaining),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.quotaBytes > 0L) {
                        Text(
                            text = if (state.monthMeasured) {
                                Size.format(state.remainingBytes)
                            } else {
                                "—"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                R.string.child_hero_of_quota,
                                gigabytes(state.quotaBytes),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            // A quota that is switched off is the parent's choice, not a
                            // number nobody set: both used to read "no quota".
                            text = stringResource(
                                if (state.quotaEnabled) R.string.child_no_quota
                                else R.string.child_quota_off,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            }
        }

        // Low on the page and quiet: a child phone has no parent code, so this has to be
        // reachable without one, but it must not become something a child taps by accident.
        // A row like every other entry, not bare text: floating between two cards it read
        // as something that had fallen out of the layout.
        Panel(palette = LocalPalette.current, onClick = actions.onOpenSelfTest) {
            ListRow(
                icon = Icons.Filled.BugReport,
                title = stringResource(R.string.self_test_entry),
                meta = stringResource(R.string.self_test_subtitle),
            )
        }

        // The apps live on their own page now: the grid is one tap away, not a wall of
        // tiles in the middle of this screen.
        SectionCard(modifier = Modifier.clickable(onClick = actions.onOpenApps)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.child_apps_panel_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.child_apps_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.tile_open),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Speed is measured when he asks, never on its own.
        SpeedTestCard(state = speedTest, onWifi = state.onWifi, onRun = actions.onRunSpeedTest)

        SectionCard {
            SwitchRow(
                title = stringResource(R.string.child_alerts_title),
                subtitle = stringResource(R.string.child_alerts_hint),
                checked = state.dataNoticesEnabled,
                onCheckedChange = actions.onSetDataNotices,
            )
        }

        // Plain lines, no cards: three facts a child can read at a glance.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // The one line a child reads first: is the internet on, and if not, why.
            // A tunnel that is up for one app is not a cut, so this follows the reason
            // the tunnel was built for, not the tunnel itself.
            StatusLine(
                // Not merely "no cut reason": with the tunnel down and something to
                // enforce, the line reads الحماية متوقفة and the dot has to agree with it.
                ok = state.cutReason == CutReason.NONE && !(!state.vpnActive && state.hasBlocks),
                text = when (state.cutReason) {
                    CutReason.PARENT -> stringResource(
                        R.string.child_status_cut_reason,
                        stringResource(R.string.cut_reason_parent),
                    )
                    CutReason.QUOTA -> stringResource(
                        R.string.child_status_cut_reason,
                        stringResource(R.string.cut_reason_quota),
                    )
                    CutReason.RULES -> stringResource(
                        R.string.child_status_cut_reason,
                        stringResource(R.string.cut_reason_rules),
                    )
                    // Three states, not two: no cut reason with the tunnel down is not
                    // "النت شغال". Another VPN taking over, a force-stop or a withdrawn
                    // consent all leave the blocked apps working while the first line on
                    // this screen read green.
                    CutReason.NONE -> when {
                        !state.onWifi -> stringResource(R.string.child_status_off_wifi)
                        !state.vpnActive && state.hasBlocks ->
                            stringResource(R.string.child_status_vpn_down)
                        else -> stringResource(R.string.child_status_protection_off)
                    }
                },
            )
            // The tunnel-down line says what to do about it, not only that it is down, and
            // the tap that does it is right here: a phone whose filter died (a battery
            // saver, a system kill) had a sentence and no way out of it.
            if (state.onWifi && !state.vpnActive && state.hasBlocks && state.cutReason == CutReason.NONE) {
                Text(
                    text = stringResource(R.string.child_status_vpn_down_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PrimaryButton(
                    text = stringResource(R.string.child_apps_tunnel_start),
                    onClick = actions.onStartProtection,
                )
            }
            // A phone that is not exempt from battery optimisation can have its filter
            // killed at any moment, and it is the reason the recovery path exists at all.
            // Said here, not only on the permissions page: a phone that loses the exemption
            // while the app is open used to say nothing until the next launch.
            if (!state.batteryOk) {
                Text(
                    text = stringResource(R.string.child_status_battery_missing),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SecondaryButton(
                    text = stringResource(R.string.child_open_settings),
                    onClick = { permissions.openBatterySettings(context) },
                )
            }
            // Tapping it opens the permissions page: what is missing, and the button
            // that goes straight to the right system screen for each one.
            StatusLine(
                ok = state.permissionsOk,
                text = if (state.permissionsOk) {
                    stringResource(R.string.child_status_permissions_ok)
                } else {
                    stringResource(R.string.child_status_permissions_missing)
                },
                onClick = actions.onOpenPermissions,
            )
            StatusLine(
                ok = state.lastSyncAt > 0L,
                text = if (state.lastSyncAt > 0L) {
                    stringResource(
                        R.string.child_status_sync,
                        Formatters.relative(state.lastSyncAt).asString(),
                    )
                } else {
                    stringResource(R.string.child_status_sync_never)
                },
            )
        }

        // A newer build is published for the family. Nothing installs by itself: this
        // card downloads it, checks it, and opens the system installer.
        update.available?.let { info ->
            SectionCard(title = stringResource(R.string.update_title)) {
                Text(
                    text = stringResource(
                        R.string.update_available,
                        info.versionName.ifBlank { info.versionCode.toString() },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                when {
                    update.ready -> PrimaryButton(
                        text = stringResource(R.string.update_install),
                        onClick = { actions.onInstallUpdate() },
                    )
                    update.downloading -> ProgressBar(fraction = update.progress)
                    else -> PrimaryButton(
                        text = stringResource(R.string.update_download),
                        onClick = { actions.onDownloadUpdate() },
                    )
                }
                // Both states rendered: without them the button read as dead.
                if (update.waitingForWifi) {
                    Text(
                        text = stringResource(R.string.update_waiting_wifi),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (update.installFailed) {
                    NoticeCard(stringResource(R.string.update_install_failed), NoticeTone.Error)
                }
                if (update.readFailed) {
                    // A child whose update listen is denied looked perfectly normal and
                    // would never see a forced build.
                    NoticeCard(stringResource(R.string.update_read_failed), NoticeTone.Warning)
                    SecondaryButton(
                        text = stringResource(R.string.gate_stuck_retry),
                        onClick = actions.onRetryUpdate,
                    )
                }
                if (update.needsPermission) {
                    NoticeCard(stringResource(R.string.update_permission), NoticeTone.Warning)
                    SecondaryButton(
                        text = stringResource(R.string.update_open_settings),
                        onClick = { actions.onOpenInstallSettings() },
                    )
                }
                if (update.failed) {
                    NoticeCard(stringResource(R.string.update_failed), NoticeTone.Error)
                }
            }
        }

        // A diagnostic, not something a child opens the app for: it sits at the bottom.
        SectionCard(title = stringResource(R.string.accuracy_title)) {
            if (!accuracy.measured) {
                Text(
                    text = stringResource(
                        // The condition, not the sentences: a measured day of zero bytes
                        // also has a report, so keying off report != null claimed use and a
                        // failed read every morning before any traffic. A report whose
                        // device total is zero means there is nothing to compare; no report
                        // at all is the read that failed.
                        if (accuracy.report != null && accuracy.report!!.androidBytes > 0L) {
                            R.string.accuracy_hint
                        } else {
                            R.string.accuracy_hint_unknown
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PrimaryButton(
                    text = stringResource(R.string.accuracy_measure),
                    onClick = { actions.onMeasureAccuracy() },
                )
            } else {
                accuracy.report?.let { report ->
                    KeyValueRow(stringResource(R.string.accuracy_app), Size.format(report.appBytes))
                    KeyValueRow(stringResource(R.string.accuracy_android), Size.format(report.androidBytes))
                    when {
                        report.androidBytes <= 0L -> Text(
                            text = stringResource(R.string.accuracy_unavailable_android),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        report.appBytes <= 0L -> Text(
                            text = stringResource(R.string.accuracy_no_split),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        else -> {
                            Text(
                                text = stringResource(
                                    R.string.accuracy_diff,
                                    Size.format(kotlin.math.abs(report.diffBytes)),
                                    report.diffPercent.toString(),
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (report.worthChecking) {
                                    stringResource(R.string.accuracy_check, report.gapPercentRounded.toString())
                                } else {
                                    stringResource(R.string.accuracy_ok, report.gapPercentRounded.toString())
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (report.worthChecking) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                text = stringResource(R.string.accuracy_note),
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

/**
 * The speed test: a button, the measurement while it runs, and the result after it.
 *
 * Nothing ticks here. The card holds still until it is tapped, and what it shows after is
 * the number that was measured, or an honest failure.
 */
/** The control code, asked for on the way back out of a preview. */
@Composable
private fun ExitPreviewDialog(
    rejected: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.preview_child_exit_title)) },
        text = {
            Column {
                Text(stringResource(R.string.preview_child_exit_body))
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    singleLine = true,
                    isError = rejected,
                    label = { Text(stringResource(R.string.preview_child_code_label)) },
                )
                if (rejected) {
                    Text(
                        text = stringResource(R.string.preview_child_code_wrong),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onConfirm(code) },
                enabled = code.isNotBlank(),
            ) {
                Text(stringResource(R.string.preview_child_confirm))
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.preview_child_cancel))
            }
        },
    )
}

@Composable
private fun SpeedTestCard(
    state: ChildHomeViewModel.SpeedTestState,
    onWifi: Boolean,
    onRun: () -> Unit,
) {
    SectionCard(title = stringResource(R.string.speed_test_title)) {
        when (val current = state) {
            ChildHomeViewModel.SpeedTestState.Running -> {
                SkeletonBlock(height = 44.dp, widthFraction = 0.7f)
                Text(
                    text = stringResource(R.string.speed_test_running),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is ChildHomeViewModel.SpeedTestState.Done -> {
                Text(
                    text = stringResource(R.string.speed_test_down, mbps(current.downMbps)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.speed_test_up, mbps(current.upMbps)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            is ChildHomeViewModel.SpeedTestState.Failed -> Text(
                // Each failure says which failure it was, because "جرب تاني" told a phone
                // with no internet and a phone the site refused the same useless thing.
                text = stringResource(
                    when (current.failure) {
                        SpeedTest.Failure.TIMEOUT -> R.string.speed_test_failed_timeout
                        SpeedTest.Failure.HTTP -> R.string.speed_test_failed_http
                        SpeedTest.Failure.NETWORK -> R.string.speed_test_failed_network
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            ChildHomeViewModel.SpeedTestState.OffWifi -> Text(
                // Its own sentence: the line under the button already says the test will not
                // run on the allowance, and printing it twice said nothing new.
                text = stringResource(R.string.speed_test_stopped_off_wifi),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ChildHomeViewModel.SpeedTestState.Idle -> Unit
        }
        PrimaryButton(
            // The card already says what the measurement is; the button says what the tap does.
            text = stringResource(R.string.speed_test_start),
            onClick = onRun,
            // The one deliberate download in an app that otherwise never touches mobile
            // data must not run on mobile data.
            enabled = state != ChildHomeViewModel.SpeedTestState.Running && onWifi,
        )
        if (!onWifi) {
            Text(
                text = stringResource(R.string.speed_test_off_wifi),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.speed_test_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One decimal place, Latin digits, no unit: the unit is in the sentence. */
private fun mbps(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)

@Composable
private fun StatusLine(ok: Boolean, text: String, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (onClick != null) {
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp)
        } else {
            Modifier
        },
    ) {
        StatusDot(online = ok)
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "12" for 12 GB, "2.5" for 2.5 GB: one decimal at most, Latin digits. */
private fun gigabytes(bytes: Long): String {
    val gb = bytes.toDouble() / (1_000_000_000.0)
    // Whole numbers only when the value really is whole: at or above ten it truncated, so
    // a 10.5 GB quota read as 10.
    return if (gb == gb.toLong().toDouble()) {
        gb.toLong().toString()
    } else {
        String.format(java.util.Locale.US, "%.1f", gb)
    }
}

