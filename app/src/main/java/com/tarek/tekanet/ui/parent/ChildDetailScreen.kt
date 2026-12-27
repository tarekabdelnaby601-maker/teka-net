package com.tarek.tekanet.ui.parent

import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.PrimaryButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.BarItem
import com.tarek.tekanet.ui.components.BottomBar
import com.tarek.tekanet.ui.components.DashSection
import com.tarek.tekanet.ui.components.ListRow
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PeriodSwitcher
import com.tarek.tekanet.ui.components.PillTone
import com.tarek.tekanet.ui.components.RuleCard
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.StatePill
import com.tarek.tekanet.ui.components.SwitchRow
import com.tarek.tekanet.ui.theme.EmptyPanel
import com.tarek.tekanet.ui.theme.LoadingPanel
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.Space
import com.tarek.tekanet.ui.theme.TekText

/** What the child screen can do, as plain lambdas, so it can be rendered off-device. */
data class ChildDetailActions(
    val onRefresh: () -> Unit = {},
    val onOpenStats: () -> Unit = {},
    val onOpenSection: (DeviceSection) -> Unit = {},
    val onOpenApps: () -> Unit = {},
    /**
     * Cutting this device's internet by hand.
     *
     * The whole execution path reads cutMode/cutInternet - the policy, the enforcement
     * check, the tunnel, the monitoring service - and the dashboard drew «الواي فاي مقطوع»
     * over a switch no screen could reach.
     */
    val onSetCutMode: (com.tarek.tekanet.data.model.CutMode) -> Unit = {},
    val onSetCutInternet: (Boolean) -> Unit = {},
    /** Removes this phone from the family, for good. */
    val onRemove: () -> Unit = {},
    val onBlockUpdates: (Boolean) -> Unit = {},
    val onHomeSsid: (String) -> Unit = {},
    val onParentBlock: (String, Boolean) -> Unit = { _, _ -> },
    val onRename: (String) -> Unit = {},
)

private const val TAB_OVERVIEW = 0
private const val TAB_TIMELINE = 1
private const val TAB_RULES = 2

@Composable
fun ChildDetailScreen(
    onBack: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSection: (DeviceSection) -> Unit,
    onOpenApps: () -> Unit,
    viewModel: DeviceHubViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val removed = state.removed
    androidx.compose.runtime.LaunchedEffect(removed) {
        if (removed) onBack()
    }
    ChildDetailContent(
        state = state,
        onBack = onBack,
        actions = ChildDetailActions(
            onOpenStats = onOpenStats,
            onOpenSection = onOpenSection,
            onOpenApps = onOpenApps,
            onRefresh = { viewModel.retry() },
            onSetCutMode = viewModel::setCutMode,
            onSetCutInternet = viewModel::setCutInternet,
            onRemove = viewModel::removeDevice,
            onBlockUpdates = viewModel::setBlockUpdates,
            onHomeSsid = viewModel::setHomeSsid,
            onParentBlock = viewModel::setParentBlock,
            onRename = {
                viewModel.setRenameDraft(it)
                viewModel.rename()
            },
        ),
    )
}

/**
 * One child, three tabs.
 *
 * Overview answers "how did today go" with one figure and the apps behind it; Timeline
 * shows what actually happened in order; Rules is the grid of what is configured, each
 * card one tap from the one control it owns. Nothing else lives on this screen.
 */
@Composable
fun ChildDetailContent(
    state: DeviceHubViewModel.UiState,
    onBack: () -> Unit,
    actions: ChildDetailActions,
) {
    val palette = LocalPalette.current
    val device: DeviceDoc? = state.device
    val settings: DeviceSettings = state.settings
    val today: UsageDay? = state.today
    var tab by remember { mutableIntStateOf(TAB_OVERVIEW) }

    ScreenScaffold(
        title = device?.displayName ?: stringResource(R.string.detail_title),
        subtitle = device?.let {
            stringResource(R.string.dash_device_line, it.deviceModel, it.androidRelease, it.appVersion)
        },
        onBack = onBack,
        onRefresh = actions.onRefresh,
        bottomBar = {
            BottomBar(
                items = listOf(
                    BarItem(stringResource(R.string.child_tab_overview), Icons.Filled.DataUsage),
                    BarItem(stringResource(R.string.child_tab_timeline), Icons.Filled.Timeline),
                    BarItem(stringResource(R.string.child_tab_rules), Icons.Filled.Security),
                ),
                selected = tab,
                onSelect = { tab = it },
            )
        },
    ) {
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }
        if (state.loading && device == null) {
            LoadingPanel(palette = palette, label = stringResource(R.string.dash_loading))
        }
        if (state.offline) {
            NoticeCard(stringResource(R.string.detail_offline), NoticeTone.Warning)
        }

        when (tab) {
            TAB_OVERVIEW -> {
                val isCut = settings.cutMode == com.tarek.tekanet.data.model.CutMode.MANUAL &&
                    settings.cutInternet
                val logContext = androidx.compose.ui.platform.LocalContext.current
                PrimaryButton(
                    text = stringResource(if (isCut) R.string.ds_restore else R.string.ds_cut),
                    enabled = state.settingsLoaded,
                    onClick = {
                        CutLog.add(logContext, device?.displayName.orEmpty(), !isCut)
                        if (isCut) {
                            // Back to automatic, so the quota lock works again.
                            actions.onSetCutMode(com.tarek.tekanet.data.model.CutMode.AUTO)
                        } else {
                            actions.onSetCutMode(com.tarek.tekanet.data.model.CutMode.MANUAL)
                            actions.onSetCutInternet(true)
                        }
                    },
                )
                state.delivery?.let { delivery ->
                    NoticeCard(
                        stringResource(
                            when (delivery) {
                                0 -> R.string.cmd_waiting
                                1 -> R.string.cmd_arrived
                                else -> R.string.cmd_pending
                            },
                        ),
                        if (delivery == 2) NoticeTone.Warning else NoticeTone.Info,
                    )
                }
                SecondaryButton(
                    text = stringResource(R.string.ds_set_package),
                    onClick = { actions.onOpenSection(DeviceSection.QUOTA) },
                )
                // One number, and it is the point of the screen.
                Panel(palette = palette) {
                    Text(
                        text = stringResource(R.string.child_overview_today),
                        style = TekText.label,
                        color = palette.accent,
                    )
                    Text(
                        text = if (today != null) {
                            Size.format(today.wifiBytes).asString()
                        } else {
                            stringResource(R.string.report_not_measured)
                        },
                        style = TekText.display.copy(fontSize = 40.sp, lineHeight = 48.sp),
                        color = palette.textPrimary,
                    )
                    Text(
                        text = stringResource(R.string.dash_today_note),
                        style = TekText.micro,
                        color = palette.textSecondary,
                    )
                }

                DashSection(title = stringResource(R.string.child_top_apps), accent = palette.tileData) {
                    val apps = today?.apps.orEmpty().sortedByDescending { it.wifiBytes }.take(5)
                    if (apps.isEmpty()) {
                        EmptyPanel(
                            palette = palette,
                            icon = Icons.Filled.Apps,
                            title = stringResource(R.string.child_top_apps),
                            body = stringResource(R.string.child_top_apps_empty),
                            actionLabel = stringResource(R.string.tile_open),
                            onAction = actions.onOpenApps,
                        )
                    } else {
                        Panel(palette = palette) {
                            apps.forEach { app ->
                                ListRow(
                                    icon = Icons.Filled.Apps,
                                    title = app.label.ifBlank { app.packageName },
                                    meta = Size.format(app.wifiBytes).asString(),
                                    onClick = actions.onOpenApps,
                                    palette = palette,
                                )
                            }
                        }
                    }
                }

                SecondaryButton(text = stringResource(R.string.ds_all_apps), onClick = actions.onOpenApps)
                SecondaryButton(text = stringResource(R.string.ds_stats), onClick = actions.onOpenStats)
            }

            TAB_TIMELINE -> {
                DashSection(title = stringResource(R.string.child_tab_timeline), accent = palette.tileChart) {
                    val blocks = state.childOwnBlocks
                    if (blocks.isEmpty()) {
                        EmptyPanel(
                            palette = palette,
                            icon = Icons.Filled.Timeline,
                            title = stringResource(R.string.timeline_empty_title),
                            body = stringResource(R.string.timeline_empty_body),
                        )
                    } else {
                        Panel(palette = palette) {
                            blocks.forEach { pkg ->
                                val label = state.childOwnNames[pkg] ?: pkg
                                val mine = pkg in settings.blockedApps
                                Row(
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Space.x3),
                                ) {
                                    com.tarek.tekanet.ui.components.RemoteAppAvatar(
                                        packageName = pkg, label = label, size = 36.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(label, style = com.tarek.tekanet.ui.theme.TekText.body)
                                        Text(
                                            stringResource(R.string.timeline_blocked_meta),
                                            style = com.tarek.tekanet.ui.theme.TekText.micro,
                                        )
                                    }
                                    androidx.compose.material3.FilledTonalButton(
                                        enabled = state.settingsLoaded,
                                        onClick = { actions.onParentBlock(pkg, !mine) },
                                    ) {
                                        Text(
                                            stringResource(
                                                if (mine) R.string.parent_unblock else R.string.apps_block_button,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (!state.childOwnBlocksRead) {
                        NoticeCard(stringResource(R.string.timeline_unread), NoticeTone.Warning)
                    }
                }
            }

            TAB_RULES -> {
                Panel(palette = palette) {
                    SwitchRow(
                        title = stringResource(R.string.block_updates),
                        subtitle = stringResource(R.string.block_updates_hint),
                        checked = settings.blockedApps.any { it in UPDATE_AND_BACKUP_APPS },
                        enabled = state.settingsLoaded,
                        onCheckedChange = actions.onBlockUpdates,
                    )
                }
                Panel(palette = palette) {
                    var ssid by androidx.compose.runtime.remember(settings.homeSsid) {
                        androidx.compose.runtime.mutableStateOf(com.tarek.tekanet.service.vpn.HomeNetwork.name(settings.homeSsid))
                    }
                    var marks by androidx.compose.runtime.remember(settings.homeSsid) {
                        androidx.compose.runtime.mutableStateOf(com.tarek.tekanet.service.vpn.HomeNetwork.marks(settings.homeSsid))
                    }
                    Text(stringResource(R.string.home_net_title), style = com.tarek.tekanet.ui.theme.TekText.body)
                    Text(stringResource(R.string.home_net_parent_hint), style = com.tarek.tekanet.ui.theme.TekText.micro)
                    androidx.compose.material3.OutlinedTextField(
                        value = ssid,
                        onValueChange = {
                            // Another name is another network: its marks are not this one's.
                            if (it.trim() != ssid.trim()) marks = emptyList()
                            ssid = it
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.home_net_field)) },
                    )
                    val context = androidx.compose.ui.platform.LocalContext.current
                    var asked by androidx.compose.runtime.remember {
                        androidx.compose.runtime.mutableStateOf(0)
                    }
                    val current = androidx.compose.runtime.remember(asked) {
                        com.tarek.tekanet.service.vpn.HomeNetwork.currentSsid(context)
                    }
                    // Takes the name and router of the network this phone is on. Pressed again
                    // on another extender of the same name, its mark is added.
                    fun detect(found: String) {
                        if (found != ssid.trim()) marks = emptyList()
                        ssid = found
                        com.tarek.tekanet.service.vpn.HomeNetwork.currentBssid(context)?.let { marks = (marks + it).distinct() }
                    }
                    val askLocation = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
                    ) {
                        asked++
                        com.tarek.tekanet.service.vpn.HomeNetwork.currentSsid(context)?.let { detect(it) }
                    }
                    if (current != null && ssid.isNotBlank() && current != ssid.trim()) {
                        Text(
                            stringResource(R.string.home_net_mismatch, current),
                            style = com.tarek.tekanet.ui.theme.TekText.micro,
                        )
                    }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val now = com.tarek.tekanet.service.vpn.HomeNetwork.currentSsid(context)
                            if (now != null) {
                                detect(now)
                                asked++
                            } else {
                                askLocation.launch(
                                    arrayOf(
                                        android.Manifest.permission.ACCESS_FINE_LOCATION,
                                        android.Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            }
                        },
                    ) {
                        Text(stringResource(R.string.home_net_use_current))
                    }
                    Text(
                        stringResource(R.string.home_net_marks, marks.size),
                        style = com.tarek.tekanet.ui.theme.TekText.micro,
                    )
                    com.tarek.tekanet.ui.child.NetworkTest(settings.homeSsid)
                    androidx.compose.material3.FilledTonalButton(
                        // The router mark is required: a name alone can be copied.
                        enabled = state.settingsLoaded && (ssid.isBlank() || marks.isNotEmpty()),
                        onClick = { actions.onHomeSsid(com.tarek.tekanet.service.vpn.HomeNetwork.value(ssid, marks)) },
                    ) {
                        Text(stringResource(R.string.device_rename_save))
                    }
                }
                DashSection(title = stringResource(R.string.child_tab_rules), accent = palette.tilePackage) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                            RuleCard(
                                icon = Icons.Filled.Block,
                                title = stringResource(R.string.rules_blocking),
                                body = stringResource(R.string.rules_blocking_body),
                                configured = settings.blockedApps.isNotEmpty(),
                                onClick = { actions.onOpenSection(DeviceSection.BLOCKING) },
                                palette = palette,
                                modifier = Modifier.weight(1f),
                            )
                            RuleCard(
                                icon = Icons.Filled.DataUsage,
                                title = stringResource(R.string.rules_quota),
                                body = stringResource(R.string.rules_quota_body),
                                configured = settings.packageMb > 0 || settings.wifiQuotaMb > 0,
                                onClick = { actions.onOpenSection(DeviceSection.QUOTA) },
                                palette = palette,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                            RuleCard(
                                icon = Icons.Filled.Schedule,
                                title = stringResource(R.string.rules_sync),
                                body = stringResource(R.string.rules_sync_body),
                                configured = settings.syncEnabled,
                                onClick = { actions.onOpenSection(DeviceSection.QUOTA) },
                                palette = palette,
                                modifier = Modifier.weight(1f),
                            )
                            RuleCard(
                                icon = Icons.Filled.Notifications,
                                title = stringResource(R.string.rules_alerts),
                                body = stringResource(R.string.rules_alerts_body),
                                configured = true,
                                onClick = { actions.onOpenSection(DeviceSection.PERMISSIONS) },
                                palette = palette,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        RuleCard(
                            icon = Icons.Filled.Apps,
                            title = stringResource(R.string.rules_apps),
                            body = stringResource(R.string.rules_apps_body),
                            configured = state.childOwnBlocks.isNotEmpty(),
                            onClick = actions.onOpenApps,
                            palette = palette,
                        )
                        RuleCard(
                            icon = Icons.Filled.Security,
                            title = stringResource(R.string.rules_permissions),
                            body = stringResource(R.string.rules_permissions_body),
                            configured = device?.usageAccessGranted == true,
                            onClick = { actions.onOpenSection(DeviceSection.PERMISSIONS) },
                            palette = palette,
                        )
                    }
                }
                Panel(palette = palette) {
                    var renaming by remember { mutableStateOf(false) }
                    var newName by remember { mutableStateOf("") }
                    ListRow(
                        icon = Icons.Filled.Edit,
                        title = stringResource(R.string.child_rename),
                        meta = device?.displayName.orEmpty(),
                        onClick = {
                            newName = device?.displayName.orEmpty()
                            renaming = true
                        },
                        palette = palette,
                    )
                    if (renaming) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { renaming = false },
                            title = { Text(stringResource(R.string.child_rename)) },
                            text = {
                                androidx.compose.material3.OutlinedTextField(
                                    value = newName,
                                    onValueChange = { newName = it.take(40) },
                                    singleLine = true,
                                )
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(
                                    enabled = newName.isNotBlank(),
                                    onClick = {
                                        renaming = false
                                        actions.onRename(newName)
                                    },
                                ) { Text(stringResource(R.string.child_rename_save)) }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { renaming = false }) {
                                    Text(stringResource(R.string.hub_remove_cancel))
                                }
                            },
                        )
                    }
                }
                Panel(palette = palette) {
                    var confirmRemove by remember { mutableStateOf(false) }
                    ListRow(
                        icon = Icons.Filled.DeleteForever,
                        title = stringResource(R.string.hub_remove_action),
                        meta = stringResource(R.string.child_remove_meta),
                        iconTint = palette.danger,
                        onClick = { confirmRemove = true },
                        palette = palette,
                    )
                    if (confirmRemove) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { confirmRemove = false },
                            title = { Text(stringResource(R.string.child_remove_title)) },
                            text = {
                                Text(
                                    stringResource(
                                        R.string.child_remove_confirm,
                                        device?.displayName.orEmpty(),
                                    ),
                                )
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(
                                    onClick = {
                                        confirmRemove = false
                                        actions.onRemove()
                                    },
                                ) {
                                    Text(
                                        stringResource(R.string.hub_remove_action),
                                        color = palette.danger,
                                    )
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { confirmRemove = false }) {
                                    Text(stringResource(R.string.hub_remove_cancel))
                                }
                            },
                        )
                    }
                }
                Panel(palette = palette) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatePill(
                            text = if (device?.online == true) {
                                stringResource(R.string.parent_online)
                            } else {
                                stringResource(R.string.parent_offline)
                            },
                            tone = if (device?.online == true) PillTone.Allowed else PillTone.Neutral,
                            palette = palette,
                        )
                        Spacer(Modifier.height(Space.x2))
                    }
                    Text(
                        text = stringResource(R.string.rules_footer),
                        style = TekText.micro,
                        color = palette.textTertiary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(Space.x2))
    }
}
