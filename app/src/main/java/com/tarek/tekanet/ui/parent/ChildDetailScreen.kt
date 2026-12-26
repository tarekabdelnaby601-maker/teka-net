package com.tarek.tekanet.ui.parent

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
            onSetCutMode = viewModel::setCutMode,
            onSetCutInternet = viewModel::setCutInternet,
            onRemove = viewModel::removeDevice,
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

                // The period switcher is real: today is drawn here, the longer windows are
                // the stats screen, which already reads them.
                PeriodSwitcher(
                    options = listOf(
                        stringResource(R.string.range_today),
                        stringResource(R.string.range_7),
                        stringResource(R.string.range_30),
                    ),
                    selected = 0,
                    onSelect = { index -> if (index > 0) actions.onOpenStats() },
                )
                // Said on the control, not implied: two of these three open the stats
                // screen, where those ranges are actually read.
                Text(
                    text = stringResource(R.string.child_range_note),
                    style = TekText.micro,
                    color = palette.textTertiary,
                )

                DashSection(title = stringResource(R.string.child_top_apps), accent = palette.tileData) {
                    val apps = today?.apps.orEmpty().sortedByDescending { it.wifiBytes }.take(3)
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

                DashSection(title = stringResource(R.string.child_more), accent = palette.tileTools) {
                    ListRow(
                        icon = Icons.Filled.DataUsage,
                        title = stringResource(R.string.detail_stats_title),
                        meta = stringResource(R.string.child_more_stats_hint),
                        onClick = actions.onOpenStats,
                        palette = palette,
                    )
                    ListRow(
                        icon = Icons.Filled.Apps,
                        title = stringResource(R.string.child_apps_panel_title),
                        meta = stringResource(R.string.child_apps_hint),
                        onClick = actions.onOpenApps,
                        palette = palette,
                    )
                }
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
                                ListRow(
                                    icon = Icons.Filled.Block,
                                    title = pkg,
                                    meta = stringResource(R.string.timeline_blocked_meta),
                                    pill = stringResource(R.string.child_state_cut) to PillTone.Blocked,
                                    iconTint = palette.danger,
                                    onClick = actions.onOpenApps,
                                    palette = palette,
                                )
                            }
                        }
                    }
                    if (!state.childOwnBlocksRead) {
                        NoticeCard(stringResource(R.string.timeline_unread), NoticeTone.Warning)
                    }
                }
            }

            TAB_RULES -> {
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
                    // The cut, where it belongs: a rule the parent can act on, written the
                    // moment it is touched because it is an instruction to a phone.
                    val manualCut = settings.cutMode == com.tarek.tekanet.data.model.CutMode.MANUAL
                    SwitchRow(
                        title = stringResource(R.string.hub_cut_manual),
                        subtitle = stringResource(
                            if (manualCut) R.string.hub_cut_manual_hint else R.string.hub_cut_auto_hint,
                        ),
                        checked = manualCut,
                        enabled = state.settingsLoaded,
                        onCheckedChange = { on ->
                            actions.onSetCutMode(
                                if (on) {
                                    com.tarek.tekanet.data.model.CutMode.MANUAL
                                } else {
                                    com.tarek.tekanet.data.model.CutMode.AUTO
                                },
                            )
                        },
                    )
                    SwitchRow(
                        title = stringResource(R.string.hub_cut_switch),
                        subtitle = stringResource(
                            when {
                                // Automatic first: every execution path cuts only on
                                // MANUAL && cutInternet, so a document left with the switch
                                // on by another build is not a cut, and the screen must not
                                // say it is.
                                !manualCut -> R.string.hub_cut_auto_disabled
                                settings.cutInternet -> R.string.hub_cut_on
                                else -> R.string.hub_cut_internet_on
                            },
                        ),
                        // What the tunnel really does, not what the document stores: every
                        // path cuts on MANUAL && cutInternet, so a leftover switch with the
                        // mode on automatic is not a cut and must not look like one.
                        checked = manualCut && settings.cutInternet,
                        enabled = state.settingsLoaded && manualCut,
                        onCheckedChange = { on -> actions.onSetCutInternet(on) },
                    )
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
