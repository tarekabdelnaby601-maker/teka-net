package com.tarek.tekanet.ui.parent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.ActionTile
import com.tarek.tekanet.ui.components.AskForNotificationPermission
import com.tarek.tekanet.ui.components.BarItem
import com.tarek.tekanet.ui.components.BottomBar
import com.tarek.tekanet.ui.components.ChildCard
import com.tarek.tekanet.ui.components.DashSection
import com.tarek.tekanet.ui.components.ListRow
import com.tarek.tekanet.ui.components.LiveStatusCard
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PillTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ProgressBar
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.theme.EmptyPanel
import com.tarek.tekanet.ui.theme.LoadingPanel
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.Radius
import com.tarek.tekanet.ui.theme.Space
import com.tarek.tekanet.ui.theme.Surface
import com.tarek.tekanet.ui.theme.TekText

/**
 * Everything the dashboard can do, as plain lambdas.
 *
 * The screen takes these instead of a view model so the layout can be rendered, previewed
 * and looked at without a phone, a Hilt graph or a family behind it.
 */
data class ParentHomeActions(
    val onAddDevice: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onLock: () -> Unit = {},
    val onOpenDevice: (String) -> Unit = {},
    val onOpenFeatures: (String) -> Unit = {},
    val onOpenReport: () -> Unit = {},
    val onOpenSpeedPanel: () -> Unit = {},
    val onOpenSummary: () -> Unit = {},
    val onOpenPackage: () -> Unit = {},
    val onRange: (Int) -> Unit = {},
    val onPinDraft: (String) -> Unit = {},
    val onSavePin: () -> Unit = {},
    val onForceUpdate: (Boolean) -> Unit = {},
    val onPublish: () -> Unit = {},
    val onDownload: () -> Unit = {},
    val onInstall: () -> Unit = {},
    val onOpenInstallSettings: () -> Unit = {},
    val onUsageAccess: () -> Unit = {},
    val onOpenControlCode: () -> Unit = {},
    val onOpenUpdate: () -> Unit = {},
    val onOpenSelfTest: () -> Unit = {},
)

/** The three panels the bar switches between. Settings is a screen of its own. */
private const val TAB_FAMILY = 0
private const val TAB_ALERTS = 1
private const val TAB_INDEX = 2

/**
 * The one screen that turns on the parent phone's own usage access.
 *
 * The same intent the child's permissions page uses: the honest prompt is the system's
 * own page, not a paragraph in this app asking to be trusted.
 */
private fun openUsageAccess(context: android.content.Context) {
    runCatching {
        context.startActivity(
            com.tarek.tekanet.data.usage.DevicePermissions(context).usageAccessIntent(),
        )
    }
}

@Composable
fun ParentHomeScreen(
    onAddDevice: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenFeatures: (String) -> Unit,
    onOpenReport: () -> Unit,
    onOpenSpeedPanel: () -> Unit,
    onOpenSummary: () -> Unit,
    onOpenPackage: () -> Unit,
    onOpenControlCode: () -> Unit,
    onOpenUpdate: () -> Unit,
    viewModel: ParentHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ownUpdate by viewModel.updateState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    AskForNotificationPermission(onOpen = viewModel::beginPick, onClose = viewModel::endPick)
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // The picker is closed: the next pause may lock again.
        viewModel.endPick()
        if (uri != null) viewModel.publishUpdate(uri)
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.refreshOwnUpdatePermission()
        onPauseOrDispose { }
    }

    ParentHomeContent(
        state = state,
        ownUpdate = ownUpdate,
        actions = ParentHomeActions(
            onAddDevice = onAddDevice,
            onOpenSettings = onOpenSettings,
            onLock = { viewModel.lock(); onLock() },
            onOpenDevice = onOpenDevice,
            onOpenFeatures = onOpenFeatures,
            onOpenReport = onOpenReport,
            onOpenSpeedPanel = onOpenSpeedPanel,
            onOpenSummary = onOpenSummary,
            onOpenPackage = onOpenPackage,
            onRange = viewModel::setRange,
            onPinDraft = viewModel::setPinDraft,
            onSavePin = viewModel::savePin,
            onForceUpdate = viewModel::setForceUpdate,
            onPublish = {
                viewModel.beginPick()
                apkPicker.launch(arrayOf("application/vnd.android.package-archive"))
            },
            onDownload = viewModel::downloadOwnUpdate,
            onInstall = { viewModel.installOwnUpdate() },
            onOpenInstallSettings = viewModel::openOwnUpdateSettings,
            onUsageAccess = { openUsageAccess(context) },
            onOpenControlCode = onOpenControlCode,
            onOpenUpdate = onOpenUpdate,
        ),
    )
}

/**
 * The parent's home: the family, not a wall of settings.
 *
 * Top to bottom it answers the three questions a parent opens the app with - is protection
 * running, how did today go for each child, and is anything wrong - and everything else
 * moved behind the bar, where it is one tap away and never in the way.
 */
@Composable
fun ParentHomeContent(
    state: ParentHomeViewModel.UiState,
    ownUpdate: com.tarek.tekanet.domain.AppUpdater.State,
    actions: ParentHomeActions,
) {
    val palette = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var tab by remember { mutableIntStateOf(TAB_FAMILY) }

    val onlineCount = state.devices.count { it.device.online }
    val running = state.devices.any { it.device.monitoringActive || it.device.vpnActive }
    val missing = state.devices.mapNotNull { card ->
        when {
            !card.device.usageAccessGranted ->
                context.getString(R.string.status_missing_usage, card.device.displayName)
            !card.device.onWifi ->
                context.getString(R.string.status_missing_off_wifi, card.device.displayName)
            card.cut -> context.getString(R.string.status_missing_cut, card.device.displayName)
            else -> null
        }
    }
    val newest = state.devices.maxOfOrNull { it.device.lastSeenAt } ?: 0L

    ScreenScaffold(
        title = stringResource(R.string.parent_title),
        subtitle = if (state.familyName.isNotBlank()) {
            stringResource(R.string.parent_family, state.familyName)
        } else {
            null
        },
        bottomBar = {
            BottomBar(
                items = listOf(
                    BarItem(stringResource(R.string.tab_family), Icons.Filled.Home),
                    BarItem(stringResource(R.string.tab_alerts), Icons.Filled.Notifications),
                    BarItem(stringResource(R.string.tab_settings), Icons.Filled.Settings),
                ),
                selected = tab,
                onSelect = { tab = it },
            )
        },
    ) {
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }
        if (state.readFailed) {
            NoticeCard(stringResource(R.string.dash_read_failed), NoticeTone.Warning)
        }

        when (tab) {
            TAB_FAMILY -> {
                LiveStatusCard(
                    title = stringResource(
                        if (running) R.string.status_title_running else R.string.status_title_stopped,
                    ),
                    body = stringResource(
                        if (running) R.string.status_body_running else R.string.status_body_stopped,
                    ),
                    missing = missing,
                    lastSeen = if (newest > 0L) {
                        stringResource(
                            R.string.status_last_seen,
                            Formatters.relative(newest).asString(),
                        )
                    } else {
                        null
                    },
                    running = running,
                )

                if (state.loading && state.devices.isEmpty()) {
                    LoadingPanel(palette = palette, label = stringResource(R.string.dash_loading))
                }

                // One card per child: who, today, and whether they are protected.
                state.devices.forEach { card ->
                    ChildCard(
                        // The child's own initial: "تليفون يوسف" gives ي, not ت.
                        initial = card.device.displayName.trim().split(" ").lastOrNull()
                            ?.take(1)?.ifBlank { "؟" } ?: "؟",
                        name = card.device.displayName,
                        today = if (card.todayMeasured) {
                            stringResource(R.string.child_today, Size.format(card.todayBytes))
                        } else {
                            stringResource(R.string.child_today_unmeasured)
                        },
                        state = when {
                            card.cut -> stringResource(R.string.child_state_cut)
                            card.device.monitoringActive || card.device.vpnActive ->
                                stringResource(R.string.child_state_protected)
                            else -> stringResource(R.string.child_state_off)
                        },
                        stateTone = when {
                            card.cut -> PillTone.Blocked
                            card.device.monitoringActive || card.device.vpnActive -> PillTone.Allowed
                            else -> PillTone.Warning
                        },
                        online = card.device.online,
                        accent = palette.accent,
                        onClick = { actions.onOpenDevice(card.device.deviceId) },
                    )
                }

                if (state.devices.isEmpty() && !state.loading) {
                    EmptyPanel(
                        palette = palette,
                        icon = Icons.Filled.Devices,
                        title = stringResource(R.string.parent_devices_title),
                        body = stringResource(R.string.parent_empty_body),
                        actionLabel = stringResource(R.string.parent_add_device),
                        onAction = actions.onAddDevice,
                    )
                } else {
                    ActionTile(
                        label = stringResource(R.string.parent_add_device),
                        icon = Icons.Filled.Add,
                        onClick = actions.onAddDevice,
                        accent = palette.tileDevices,
                    )
                }

                // The alerts entry is part of the essentials, so it is drawn whether or
                // not there is an alert: an empty slot at the foot of the page was the dead
                // zone on a family with two phones.
                DashSection(
                    title = stringResource(R.string.dash_alerts),
                    // Amber means "something is wrong": an empty section is neutral.
                    accent = if (state.alerts.isEmpty()) palette.tileTools else palette.tileAlerts,
                ) {
                    Panel(palette = palette, onClick = { tab = TAB_ALERTS }) {
                        if (state.alerts.isEmpty()) {
                            ListRow(
                                icon = Icons.Filled.Notifications,
                                title = stringResource(R.string.alerts_empty_title),
                                meta = stringResource(R.string.alerts_empty_body),
                                iconTint = palette.textSecondary,
                                palette = palette,
                            )
                        } else {
                            ListRow(
                                icon = Icons.Filled.Notifications,
                                title = com.tarek.tekanet.notifications.AlertText.describe(
                                    context,
                                    state.alerts.first(),
                                ),
                                meta = stringResource(R.string.alerts_more, state.alerts.size),
                                iconTint = palette.warning,
                                palette = palette,
                            )
                        }
                    }
                }

                // The last essentials-adjacent row: the whole index is one tap from the
                // page itself, not only from the bar.
                Panel(palette = palette, onClick = { tab = TAB_INDEX }) {
                    ListRow(
                        icon = Icons.Filled.Settings,
                        title = stringResource(R.string.index_title),
                        meta = stringResource(R.string.index_meta),
                        palette = palette,
                    )
                }

                if (state.forecastDate != null) {
                    NoticeCard(
                        text = stringResource(R.string.dash_forecast, state.forecastDate),
                        tone = NoticeTone.Warning,
                    )
                }
            }

            TAB_ALERTS -> {
                DashSection(
                    title = stringResource(R.string.dash_alerts),
                    // Amber means "something is wrong": an empty section is neutral.
                    accent = if (state.alerts.isEmpty()) palette.tileTools else palette.tileAlerts,
                ) {
                    if (state.alerts.isEmpty()) {
                        EmptyPanel(
                            palette = palette,
                            icon = Icons.Filled.Notifications,
                            title = stringResource(R.string.alerts_empty_title),
                            body = stringResource(R.string.alerts_empty_body),
                        )
                    } else {
                        Panel(palette = palette) {
                            state.alerts.take(30).forEach { alert ->
                                Text(
                                    text = com.tarek.tekanet.notifications.AlertText.describe(context, alert),
                                    style = TekText.body,
                                    color = palette.textSecondary,
                                )
                            }
                        }
                    }
                }
            }

            TAB_INDEX -> {
                SettingsIndexContent(
                    actions = SettingsIndexActions(
                        onOpenSettings = actions.onOpenSettings,
                        onOpenReport = actions.onOpenReport,
                        onOpenSummary = actions.onOpenSummary,
                        onOpenSpeedPanel = actions.onOpenSpeedPanel,
                        onOpenControlCode = actions.onOpenControlCode,
                        onOpenUpdate = actions.onOpenUpdate,
                        onOpenFeatures = actions.onOpenSettings,
                        onOpenSelfTest = actions.onOpenSelfTest,
                    ),
                    updateMeta = ownUpdate.available?.let { build ->
                        stringResource(
                            R.string.update_available,
                            build.versionName.ifBlank { build.versionCode.toString() },
                        )
                    },
                )
            }
        }

        Spacer(Modifier.height(Space.x2))
    }
}
