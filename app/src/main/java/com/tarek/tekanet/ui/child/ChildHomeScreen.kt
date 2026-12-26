package com.tarek.tekanet.ui.child

import androidx.compose.ui.graphics.Color
import com.tarek.tekanet.ui.theme.Space
import com.tarek.tekanet.ui.theme.Radius
import androidx.compose.foundation.background
import android.content.Intent
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.material.icons.filled.Home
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
import com.tarek.tekanet.ui.components.BottomBar
import com.tarek.tekanet.ui.components.BarItem
import androidx.compose.material.icons.filled.Apps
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
    /** The child's own settings page, from the middle bar. */
    onOpenSettings: () -> Unit = {},
    /** The usage panel: the ranges and the charts live there, not on this screen. */
    onOpenUsage: () -> Unit = {},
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
    // Not in the preview: the parent's phone never gave the tunnel its consent, so the gate
    // stopped the preview on the permissions screen and its only button asked for a child
    // tunnel consent on the parent's own phone.
    if (!state.previewChild && (!state.hasUsageAccess || !state.vpnPrepared)) {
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
        if (com.tarek.tekanet.domain.FilterRule.shouldStart(
                vpnActive = state.vpnActive,
                hasBlocks = state.hasBlocks,
                onWifi = state.onWifi,
            )
        ) {
            viewModel.startProtection()
        }
        onPauseOrDispose { }
    }

    ChildHomeContent(
        state = state,
        speedTest = speedTest,
        actions = ChildHomeActions(
            onJoinFamily = onJoinFamily,
            onOpenApps = onOpenApps,
            onOpenPermissions = onOpenPermissions,
            onResetPairing = viewModel::resetPairing,
            onRetryMembers = viewModel::retryMembersWrite,
            onRefresh = viewModel::refresh,
            onStartProtection = viewModel::startProtection,
            onRetryUpdate = viewModel::retryUpdate,
            onRunSpeedTest = viewModel::runSpeedTest,
            onSetDataNotices = viewModel::setDataNotices,
            onOpenUsage = onOpenUsage,
            onOpenSettings = onOpenSettings,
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
    val onOpenSettings: () -> Unit = {},
    val onOpenPermissions: () -> Unit = {},
    val onResetPairing: () -> Unit = {},
    val onRetryMembers: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onStartProtection: () -> Unit = {},
    val onRetryUpdate: () -> Unit = {},
    val onRunSpeedTest: () -> Unit = {},
    val onSetDataNotices: (Boolean) -> Unit = {},
    /** The usage panel: the ranges and the charts live there, not on this screen. */
    val onOpenUsage: () -> Unit = {},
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
        // The chosen design has two destinations on the child's side, home and apps,
        // with the same bar the parent's screens use.
        bottomBar = {
            ChildBar(
                selected = 0,
                onHome = {},
                onApps = actions.onOpenApps,
                onSettings = actions.onOpenSettings,
            )
        },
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
        // Not in the preview: the parent's own phone is nobody's orphan, and the card's
        // button wipes the parent's pairing.
        if (!state.previewChild && state.orphaned) {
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
            // The chosen design: one full ring in the middle of the card, and every
            // number inside it. Nothing sits beside the ring.
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The ring answers the selector: the run's own total over the share of the
                // quota those days carry. For الشهر that is exactly month/quota, and for
                // the shorter runs it is the same pressure measured over the days shown.
                val rangeQuota = rangeQuotaBytes(state)
                // Colour is the month against the month's quota, whatever the selector
                // shows: a quiet day inside a month that is nearly gone is still a warning.
                val ringColor = warningColor(state.monthBytes, state.quotaBytes)
                RingGauge(
                    progress = if (rangeQuota > 0L) {
                        state.rangeBytes.toFloat() / rangeQuota.toFloat()
                    } else {
                        0f
                    },
                    centerValue = "",
                    centerCaption = "",
                    modifier = Modifier.size(196.dp),
                    progressColor = ringColor,
                    center = {
                        Text(
                            text = stringResource(R.string.child_hero_used),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        // No measured day in the window at all: a fresh install, a cleared
                        // database, a phone that was off. A zero there reads as "used
                        // nothing", which is a different statement.
                        // The ring is today, so today's row is the whole question: no row
                        // at all, or a row that is not current, both draw a dash.
                        val todayUnmeasured = state.bars.none { it.measured }
                        if (todayUnmeasured) {
                            Text(
                                text = "—",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(
                                text = stringResource(R.string.report_not_measured),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        } else {
                            // The number is the run's usage, and it shows whether or not a
                            // quota is switched on: with the quota off the screen used to
                            // replace the figure with a sentence and never showed how much
                            // the phone had used at all.
                            val parts = (Size.format(state.rangeBytes).asString()).split(" ", limit = 2)
                            Text(
                                text = parts[0],
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                            )
                            if (parts.size > 1) {
                                Text(
                                    text = parts[1],
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Text(
                                // The quota is a caption under the figure, not a stand-in
                                // for it: off, it says so in one short line.
                                text = if (rangeQuota > 0L) {
                                    stringResource(
                                        R.string.child_hero_of_quota,
                                        gigabytes(rangeQuota),
                                    )
                                } else {
                                    stringResource(
                                        if (state.quotaEnabled) R.string.child_no_quota
                                        else R.string.child_quota_off,
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                    },
                )

            }
            }
        }

        // The chosen design fits twice as much on one screen: two half-width cards, then
        // a short list of the apps that used the most, then one quiet line.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.x3),
        ) {
            MiniStat(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.child_hero_left),
                // No quota is not zero gigabytes, and an unread month is not a measured one.
                value = when {
                    !state.quotaEnabled || state.quotaBytes <= 0L -> "—"
                    !state.monthMeasured -> "—"
                    else -> Size.format(state.remainingBytes).asString()
                },
            )
            MiniStat(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.child_top_consumer),
                value = state.topApps.firstOrNull()?.label ?: "—",
            )
        }

        // One card, one line, one button: the ranges and the charts moved to their own
        // panel, so nothing on this screen changes meaning with a chip.
        SectionCard {
            Text(
                text = stringResource(R.string.child_home_usage_card),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.child_home_usage_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SecondaryButton(
                text = stringResource(R.string.child_home_usage_open),
                onClick = actions.onOpenUsage,
            )
        }

        SectionCard {
            Text(
                text = stringResource(R.string.child_top_apps),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.topApps.isEmpty()) {
                Text(
                    text = stringResource(R.string.child_top_apps_empty),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.topApps.forEach { app ->
                    TopAppRow(app = app)
                }
            }
        }

        if (state.lastSyncAt > 0L) {
            Text(
                text = stringResource(
                    R.string.child_last_update,
                    com.tarek.tekanet.core.Formatters.relative(state.lastSyncAt).asString(),
                ),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                    KeyValueRow(stringResource(R.string.accuracy_app), Size.format(report.appBytes).asString())
                    KeyValueRow(stringResource(R.string.accuracy_android), Size.format(report.androidBytes).asString())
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
                                    Size.format(kotlin.math.abs(report.diffBytes)).asString(),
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
internal fun ChildSpeedTestCard(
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
internal fun mbps(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)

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


/** A half-width card: one word on top, one value under it. */
@Composable
private fun MiniStat(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
) {
    SectionCard(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One app in the top-apps card: icon, name, size and a bar against the biggest. */
@Composable
private fun TopAppRow(app: ChildHomeViewModel.TopApp) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        AppAvatar(packageName = app.packageName, label = app.label, png = app.icon, size = 24.dp)
        Text(
            text = app.label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = com.tarek.tekanet.domain.Size.format(app.bytes).asString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        Box(
            modifier = Modifier
                .width(64.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(Radius.pill))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(app.share.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * The share of the monthly quota today carries.
 *
 * The ring is today, so this is the month's quota spread over the month's days: the ring
 * keeps meaning "how much of what today is allowed" rather than a sliver of a month.
 */
private fun rangeQuotaBytes(state: ChildHomeViewModel.UiState): Long {
    if (state.quotaBytes <= 0L) return 0L
    // The day the ring was built from, not the wall clock: the two disagreed across
    // midnight and around a moved phone date.
    val today = com.tarek.tekanet.domain.Dates.dateOf(state.rangeStart) ?: return 0L
    return com.tarek.tekanet.domain.RangeMath.quotaShare(
        state.quotaBytes,
        state.rangeDays,
        today,
        today,
    )
}

/** The ring's colour: the accent until the quota is three quarters gone, then warning. */
private fun warningColor(used: Long, quota: Long): Color =
    when (com.tarek.tekanet.domain.RangeMath.warning(used, quota)) {
        com.tarek.tekanet.domain.RangeMath.Warning.CRITICAL -> Color(0xFFC0563A)
        com.tarek.tekanet.domain.RangeMath.Warning.HIGH -> Color(0xFFE0913A)
        com.tarek.tekanet.domain.RangeMath.Warning.NONE -> Color(0xFF0FA98F)
    }
