package com.tarek.tekanet.ui.parent

import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.Canvas
import com.tarek.tekanet.ui.components.heroSurface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.material.icons.filled.Favorite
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
    val onRefresh: () -> Unit = {},
    val onAddDevice: () -> Unit = {},
    /** Opens the control-code dialog that flips this phone to the child's side. */
    val onTogglePreview: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onLock: () -> Unit = {},
    val onOpenDevice: (String) -> Unit = {},
    val onOpenFeatures: (String) -> Unit = {},
    val onOpenReport: () -> Unit = {},
    val onCutAll: (Boolean) -> Unit = {},
    val onCutOne: (String, Boolean) -> Unit = { _, _ -> },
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
private const val TAB_HEALTH = 1
private const val TAB_ALERTS = 2
private const val TAB_INDEX = 3
private const val TAB_HOME = 4

/** Left to right in code order; the middle one is the round home button. */
private val BAR_ORDER = listOf(TAB_FAMILY, TAB_HEALTH, TAB_HOME, TAB_ALERTS, TAB_INDEX)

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
    onSwitchSide: () -> Unit = {},
    onAddDevice: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenFeatures: (String) -> Unit,
    onOpenReport: () -> Unit,
    onOpenSpeedPanel: () -> Unit,
    onOpenSummary: () -> Unit,
    onOpenPackage: () -> Unit,
    onOpenSelfTest: () -> Unit,
    onOpenControlCode: () -> Unit,
    onOpenUpdate: () -> Unit,
    viewModel: ParentHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ownUpdate by viewModel.updateState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    // No onClose: the hold is cleared on resume, after the result has been delivered. A
    // callback that cleared it left the resume with nothing to lock on, so the code was
    // never asked for again.
    AskForNotificationPermission(onOpen = viewModel::beginDialog)
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // No endPick here: this callback runs before onResume, and clearing the hold here
        // left onResume with nothing to lock on.
        if (uri != null) viewModel.publishUpdate(uri)
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.refreshOwnUpdatePermission()
        onPauseOrDispose { }
    }

    // The control code is asked for here, in both directions: going into the child's side
    // and coming back out of it are both parent actions.
    var previewDialog by remember { mutableStateOf(false) }
    if (previewDialog) {
        PreviewChildDialog(
            on = !state.previewChild,
            rejected = state.previewCodeRejected,
            onDismiss = {
                previewDialog = false
                viewModel.clearPreviewCodeError()
            },
            onConfirm = { code -> viewModel.setPreviewChild(!state.previewChild, code) },
        )
    }
    androidx.compose.runtime.LaunchedEffect(state.previewChild) {
        if (previewDialog && !state.previewCodeRejected) previewDialog = false
    }

    // The side is chosen at the gate, so a switch has to go back through it.
    androidx.compose.runtime.LaunchedEffect(state.previewChild) {
        if (state.previewChild) onSwitchSide()
    }

    ParentHomeContent(
        state = state,
        ownUpdate = ownUpdate,
        actions = ParentHomeActions(
            onRefresh = { viewModel.refresh() },
            onAddDevice = onAddDevice,
            onOpenSettings = onOpenSettings,
            onLock = { viewModel.lock(); onLock() },
            onOpenDevice = onOpenDevice,
            onOpenFeatures = onOpenFeatures,
            onOpenReport = onOpenReport,
            onCutAll = { viewModel.setAllCut(it) },
            onCutOne = { id, cut -> viewModel.setAllCut(cut, id) },
            onOpenSpeedPanel = onOpenSpeedPanel,
            onOpenSummary = onOpenSummary,
            onOpenPackage = onOpenPackage,
            onOpenSelfTest = onOpenSelfTest,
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
            onTogglePreview = { previewDialog = true },
        ),
    )
}

/**
 * The control code, asked for before this phone changes sides.
 *
 * A dialog, not a screen: one question with one answer, and the page behind it stays where
 * it was. A refused code says so and stays open, so a typo is not read as a refusal.
 */
@Composable
private fun PreviewChildDialog(
    on: Boolean,
    rejected: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (on) R.string.preview_child_title else R.string.preview_child_exit_title,
                ),
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(
                        if (on) R.string.preview_child_body else R.string.preview_child_exit_body,
                    ),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onConfirm("") },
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
    // Saveable: coming back from a screen opened here lands on the same tab.
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(TAB_HOME) }
    androidx.activity.compose.BackHandler(enabled = tab != TAB_HOME) { tab = TAB_HOME }
    var logged by remember { mutableIntStateOf(0) }
    val everyone = stringResource(R.string.log_everyone)

    ScreenScaffold(
        onRefresh = actions.onRefresh,
        title = stringResource(R.string.parent_title),
        subtitle = if (tab == TAB_INDEX && state.familyName.isNotBlank()) {
            stringResource(R.string.parent_family, state.familyName)
        } else {
            null
        },
        bottomBar = {
            BottomBar(
                items = listOf(
                    BarItem(stringResource(R.string.tab_family), Icons.Filled.Devices),
                    BarItem(stringResource(R.string.tab_health), Icons.Filled.Favorite),
                    BarItem(stringResource(R.string.tab_home), Icons.Filled.Home),
                    BarItem(stringResource(R.string.tab_alerts), Icons.Filled.Notifications),
                    BarItem(stringResource(R.string.tab_settings), Icons.Filled.Settings),
                ),
                selected = BAR_ORDER.indexOf(tab),
                onSelect = { tab = BAR_ORDER[it] },
                center = BAR_ORDER.indexOf(TAB_HOME),
            )
        },
    ) {
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }
        // What the last publish did. The code lock clears the screen it was started from,
        // so this is the only place the parent ever sees the outcome.
        if (state.updatePublished) {
            NoticeCard(stringResource(R.string.update_publish_done), NoticeTone.Info)
        }
        state.updateError?.let { NoticeCard(it.asString(), NoticeTone.Error) }
        if (state.readFailed) {
            NoticeCard(stringResource(R.string.dash_read_failed), NoticeTone.Warning)
        }

        when (tab) {
            TAB_HOME -> {
                if (state.loading && state.devices.isEmpty()) {
                    LoadingPanel(palette = palette, label = stringResource(R.string.dash_loading))
                }
                val total = state.packageMb * 1_000_000L
                var appeared by remember { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(Unit) { appeared = true }
                val grow by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (appeared) 1f else 0f,
                    animationSpec = androidx.compose.animation.core.tween(800),
                    label = "heroGrow",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heroSurface(state.measuredBytes, total)
                        .clickable(onClick = actions.onOpenPackage)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    Text(stringResource(R.string.home_used), style = TekText.label, color = Color.White)
                    Text(
                        text = if (state.monthMeasured) Size.format((state.measuredBytes * grow.toDouble()).toLong()).asString() else "—",
                        style = TekText.display,
                        color = Color.White,
                    )
                    if (total > 0L) {
                        HomeRing(((state.measuredBytes.toFloat() / total) * grow).coerceIn(0f, 1f), state.monthMeasured)
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.home_package, Size.format(total).asString()),
                                modifier = Modifier.weight(1f),
                                style = TekText.label,
                                color = Color.White,
                            )
                            if (state.monthMeasured) {
                                Text(
                                    text = stringResource(
                                        R.string.ds_left,
                                        Size.format((total - state.measuredBytes).coerceAtLeast(0L)).asString(),
                                    ),
                                    style = TekText.label,
                                    color = Color.White,
                                )
                            }
                        }
                    } else {
                        Text(stringResource(R.string.ds_set_package), style = TekText.label, color = Color.White)
                    }
                    com.tarek.tekanet.ui.components.SparkBars(state.bars) { Size.format(it).asString() }
                    state.forecastDate?.let {
                        Text(stringResource(R.string.dash_forecast, it), style = TekText.micro, color = Color.White)
                    }
                    if (total > 0L) {
                        Text(stringResource(R.string.home_renews, daysToRenew()), style = TekText.micro, color = Color.White)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    listOf(
                        R.string.short_report to actions.onOpenReport,
                        R.string.short_package to actions.onOpenPackage,
                        R.string.short_link to actions.onAddDevice,
                        R.string.short_preview to actions.onTogglePreview,
                    ).forEachIndexed { index, (name, open) ->
                        Panel(palette = palette, modifier = Modifier.weight(1f), onClick = open) {
                            val icon = listOf(
                                Icons.Filled.Assessment,
                                Icons.Filled.DataUsage,
                                Icons.Filled.AddLink,
                                Icons.Filled.Visibility,
                            )[index]
                            androidx.compose.material3.Icon(icon, contentDescription = null, tint = palette.accent)
                            Text(stringResource(name), style = TekText.micro, color = palette.accent, maxLines = 1)
                        }
                    }
                }
                val most = state.devices.maxOfOrNull { it.todayBytes }?.coerceAtLeast(1L) ?: 1L
                state.devices.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                        pair.forEach { card ->
                            Panel(
                                palette = palette,
                                modifier = Modifier.weight(1f),
                                onClick = { actions.onOpenDevice(card.device.deviceId) },
                            ) {
                                Text(card.device.displayName, style = TekText.label, color = palette.textPrimary, maxLines = 1)
                                Text(
                                    stringResource(if (card.device.online) R.string.tile_online else R.string.tile_away),
                                    style = TekText.micro,
                                    color = if (card.device.online) palette.positive else palette.textTertiary,
                                )
                                Text(
                                    if (card.todayMeasured) Size.format(card.todayBytes).asString() else "—",
                                    style = TekText.title,
                                    color = palette.textPrimary,
                                )
                                if (card.todayMeasured) ProgressBar(fraction = card.todayBytes.toFloat() / most)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (state.categories.isNotEmpty()) CategoryCard(listOf(state.categories))
                if (state.homeApps.isNotEmpty()) {
                    Panel(palette = palette) {
                        Text(stringResource(R.string.home_top_apps), style = TekText.title, color = palette.textPrimary)
                        state.homeApps.forEachIndexed { rank, (app, deviceName) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Space.x3),
                            ) {
                                Text("${rank + 1}", style = TekText.label, color = palette.textTertiary)
                                com.tarek.tekanet.ui.components.RemoteAppAvatar(
                                    packageName = app.packageName,
                                    label = app.label,
                                    size = 36.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = TekText.body, color = palette.textPrimary, maxLines = 1)
                                    Text(deviceName, style = TekText.micro, color = palette.textTertiary, maxLines = 1)
                                    val top = state.homeApps.first().first.totalBytes.coerceAtLeast(1L)
                                    ProgressBar(fraction = app.totalBytes.toFloat() / top)
                                }
                                Text(
                                    Size.format(app.totalBytes).asString(),
                                    style = TekText.label,
                                    color = palette.textSecondary,
                                )
                            }
                        }
                    }
                }
            }

            TAB_FAMILY -> {
                if (state.loading && state.devices.isEmpty()) {
                    LoadingPanel(palette = palette, label = stringResource(R.string.dash_loading))
                }
                if (state.forecastDate != null) {
                    NoticeCard(
                        text = stringResource(R.string.dash_forecast, state.forecastDate),
                        tone = NoticeTone.Warning,
                    )
                }
                if (state.devices.isEmpty() && !state.loading) {
                    EmptyPanel(
                        palette = palette,
                        icon = Icons.Filled.Devices,
                        title = stringResource(R.string.parent_devices_title),
                        body = stringResource(R.string.parent_empty_body),
                    )
                } else if (state.devices.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.parent_devices_title),
                            modifier = Modifier.weight(1f),
                            style = TekText.label,
                            color = palette.textSecondary,
                        )
                        androidx.compose.material3.TextButton(onClick = actions.onAddDevice) {
                            Text(stringResource(R.string.parent_add_device))
                        }
                    }
                    state.devices.firstOrNull { com.tarek.tekanet.service.vpn.HomeNetwork.marks(it.device.settings.homeSsid).isEmpty() }?.let { missing ->
                        Panel(palette = palette) {
                            Text(
                                stringResource(R.string.home_net_required),
                                style = com.tarek.tekanet.ui.theme.TekText.body,
                            )
                            androidx.compose.material3.TextButton(
                                onClick = { actions.onOpenDevice(missing.device.deviceId) },
                            ) { Text(stringResource(R.string.home_net_set_now)) }
                        }
                    }
                    val accents = listOf(palette.accent, palette.accentAlt, palette.tileData, palette.tileDevices)
                    state.devices.forEachIndexed { index, card ->
                        val today = if (card.todayMeasured) {
                            stringResource(R.string.child_today, Size.format(card.todayBytes).asString())
                        } else {
                            stringResource(R.string.child_today_unmeasured)
                        }
                        val protectedNow = card.device.monitoringActive || card.device.vpnActive
                        Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                            var menu by remember { mutableStateOf(false) }
                            ChildCard(
                                onLongClick = { menu = true },
                                initial = card.device.displayName.take(1),
                                name = card.device.displayName,
                                today = today,
                                state = when {
                                    card.cut -> stringResource(R.string.child_state_cut)
                                    protectedNow -> stringResource(R.string.child_state_protected)
                                    else -> stringResource(R.string.child_state_off)
                                },
                                stateTone = when {
                                    card.cut -> PillTone.Blocked
                                    protectedNow -> PillTone.Allowed
                                    else -> PillTone.Warning
                                },
                                online = card.device.online,
                                accent = accents[index % accents.size],
                                onClick = { actions.onOpenDevice(card.device.deviceId) },
                                detail = deviceDetail(card.device),
                                palette = palette,
                                cut = card.cut,
                                onToggleCut = {
                                    CutLog.add(context, card.device.displayName, !card.cut)
                                    logged++
                                    actions.onCutOne(card.device.deviceId, !card.cut)
                                },
                            )
                            androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(stringResource(if (card.cut) R.string.ds_restore else R.string.ds_cut)) },
                                    onClick = {
                                        menu = false
                                        CutLog.add(context, card.device.displayName, !card.cut)
                                        logged++
                                        actions.onCutOne(card.device.deviceId, !card.cut)
                                    },
                                )
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_rename)) },
                                    onClick = { menu = false; actions.onOpenDevice(card.device.deviceId) },
                                )
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(stringResource(R.string.reports_hub)) },
                                    onClick = { menu = false; actions.onOpenReport() },
                                )
                            }
                            val quota = com.tarek.tekanet.domain.DailyQuota.monthLimitMb(card.device.settings) * 1_000_000L
                            val used = card.monthBytes
                            if (quota > 0L && used != null) {
                                val fraction = used.toFloat() / quota.toFloat()
                                Text(
                                    text = stringResource(
                                        R.string.card_quota_left,
                                        Size.format((quota - used).coerceAtLeast(0L)).asString(),
                                        Size.format(quota).asString(),
                                    ),
                                    style = TekText.label,
                                    color = palette.textSecondary,
                                )
                                ProgressBar(
                                    fraction = fraction,
                                    extraFraction = com.tarek.tekanet.domain.DailyQuota
                                        .monthExtraMb(card.device.settings) * 1_000_000f / quota,
                                    color = when {
                                        fraction >= 0.9f -> palette.danger
                                        fraction >= 0.7f -> palette.warning
                                        else -> palette.positive
                                    },
                                )
                            }
                        }
                    }
                }
                // Today against the family's own recent days, so "unusual" means unusual here.
                val today = state.bars.lastOrNull()?.takeIf { it.measured }?.wifi ?: 0L
                val before = state.bars.dropLast(1).filter { it.measured }
                if (before.size >= 3) {
                    val usual = before.sumOf { it.wifi } / before.size
                    if (today > 500_000_000L && today > usual * 2) {
                        NoticeCard(
                            stringResource(R.string.usage_spike, Size.format(today).asString()),
                            NoticeTone.Warning,
                        )
                    }
                }
                if (state.devices.isNotEmpty()) {
                    var confirmCut by remember { mutableStateOf(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                        PrimaryButton(
                            text = stringResource(R.string.all_cut),
                            onClick = { confirmCut = true },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = stringResource(R.string.all_restore),
                            onClick = {
                                CutLog.add(context, everyone, false)
                                logged++
                                actions.onCutAll(false)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    state.allCutResult?.let { (done, total) ->
                        NoticeCard(
                            stringResource(R.string.all_cut_result, done, total),
                            if (done == total) NoticeTone.Info else NoticeTone.Warning,
                        )
                        state.allCutArrived?.let { arrived ->
                            NoticeCard(
                                stringResource(R.string.all_cut_arrived, arrived, done),
                                if (arrived == done) NoticeTone.Info else NoticeTone.Warning,
                            )
                        }
                    }
                    if (confirmCut) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { confirmCut = false },
                            title = { Text(stringResource(R.string.all_cut)) },
                            text = { Text(stringResource(R.string.all_cut_confirm)) },
                            confirmButton = {
                                androidx.compose.material3.TextButton(
                                    onClick = {
                                        confirmCut = false
                                        CutLog.add(context, everyone, true)
                                        logged++
                                        actions.onCutAll(true)
                                    },
                                ) { Text(stringResource(R.string.all_cut)) }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { confirmCut = false }) {
                                    Text(stringResource(R.string.hub_remove_cancel))
                                }
                            },
                        )
                    }
                }
                CutLogCard(logged)
                // With no phones yet, pairing is the one thing to do here.
                if (state.devices.isEmpty()) {
                    PrimaryButton(
                        text = stringResource(R.string.parent_add_device),
                        onClick = actions.onAddDevice,
                    )
                }
            }

            TAB_HEALTH -> {
                if (state.devices.isEmpty()) {
                    EmptyPanel(
                        palette = palette,
                        icon = Icons.Filled.Favorite,
                        title = stringResource(R.string.health_title),
                        body = stringResource(R.string.parent_empty_body),
                    )
                } else {
                    // 2 = protection is down, 1 = something to watch, 0 = fine.
                    val checked = state.devices.map { card ->
                        val d = card.device
                        val issues = listOfNotNull(
                            context.getString(R.string.health_usage).takeIf { !d.usageAccessGranted },
                            context.getString(R.string.health_vpn).takeIf { !d.vpnConsent },
                            context.getString(R.string.health_notifications).takeIf { !d.notificationsGranted },
                        )
                        val level = when {
                            !d.usageAccessGranted || !d.vpnConsent -> 2
                            issues.isNotEmpty() || !d.online -> 1
                            else -> 0
                        }
                        Triple(d, level, issues.joinToString("، "))
                    }.sortedByDescending { it.second }
                    val need = checked.count { it.second > 0 }
                    val measured = state.devices.filter { it.todayMeasured }
                    val todayText = if (measured.isEmpty()) "—" else
                        Size.format(measured.sumOf { it.todayBytes }).asString()
                    val worst = checked.maxOf { it.second }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heroSurface(if (worst == 2) 100L else if (worst == 1) 80L else 0L, 100L)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        HomeRing((checked.size - need).toFloat() / checked.size, true)
                        Text(stringResource(R.string.health_title), style = TekText.title, color = Color.White)
                    }
                    Text(stringResource(R.string.health_day), style = TekText.label, color = palette.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                        listOf(
                            stringResource(R.string.home_online) to
                                "${state.devices.count { it.device.online }} / ${state.devices.size}",
                            stringResource(R.string.hero_self_paused) to (state.selfPaused?.toString() ?: "—"),
                            stringResource(R.string.sum_today) to todayText,
                        ).forEach { (name, value) ->
                            Panel(palette = palette, modifier = Modifier.weight(1f)) {
                                Text(name, style = TekText.micro, color = palette.textSecondary)
                                Text(value, style = TekText.label, color = palette.textPrimary)
                            }
                        }
                    }
                    if (need > 0) {
                        Text(
                            text = stringResource(R.string.ds_need, need),
                            style = TekText.label,
                            color = palette.textSecondary,
                        )
                    }
                    Panel(palette = palette) {
                        checked.forEach { (d, level, issues) ->
                            ListRow(
                                icon = Icons.Filled.Devices,
                                title = d.displayName,
                                meta = if (issues.isNotBlank()) issues
                                else if (level == 0) stringResource(R.string.ds_all_ok)
                                else deviceDetail(d),
                                pill = when (level) {
                                    2 -> stringResource(R.string.ds_down) to PillTone.Blocked
                                    1 -> stringResource(R.string.ds_warn) to PillTone.Warning
                                    else -> stringResource(R.string.ds_ok) to PillTone.Allowed
                                },
                                onClick = { actions.onOpenDevice(d.deviceId) },
                                palette = palette,
                            )
                        }
                    }
                    checked.firstOrNull { it.second > 0 }?.let { (d, _, _) ->
                        PrimaryButton(
                            text = stringResource(R.string.ds_fix, d.displayName),
                            onClick = { actions.onOpenDevice(d.deviceId) },
                        )
                    }
                }
            }
            TAB_ALERTS -> {
                if (state.alerts.isEmpty()) {
                    EmptyPanel(
                        palette = palette,
                        icon = Icons.Filled.Notifications,
                        title = stringResource(R.string.alerts_empty_title),
                        body = stringResource(R.string.alerts_empty_body),
                    )
                } else {
                    var filter by remember { mutableStateOf(0) }
                    ChoiceRow(
                        listOf(
                            stringResource(R.string.filter_all_alerts),
                            stringResource(R.string.filter_urgent),
                            stringResource(R.string.filter_quota),
                        ),
                        filter,
                    ) { filter = it }
                    val urgent = listOf(
                        com.tarek.tekanet.data.model.AlertKind.QUOTA_EXHAUSTED,
                        com.tarek.tekanet.data.model.AlertKind.VPN_STOPPED,
                        com.tarek.tekanet.data.model.AlertKind.USAGE_ACCESS_REVOKED,
                        com.tarek.tekanet.data.model.AlertKind.CHILD_BLOCKS_LOST,
                        com.tarek.tekanet.data.model.AlertKind.MONITORING_REFUSED,
                    )
                    state.alerts.filter {
                        when (filter) {
                            1 -> it.kind in urgent
                            2 -> it.kind.name.contains("QUOTA")
                            else -> true
                        }
                    }.take(30).forEach { alert ->
                        val tint = when (alert.kind) {
                            com.tarek.tekanet.data.model.AlertKind.QUOTA_EXHAUSTED,
                            com.tarek.tekanet.data.model.AlertKind.VPN_STOPPED,
                            com.tarek.tekanet.data.model.AlertKind.USAGE_ACCESS_REVOKED,
                            com.tarek.tekanet.data.model.AlertKind.CHILD_BLOCKS_LOST,
                            com.tarek.tekanet.data.model.AlertKind.MONITORING_REFUSED,
                            -> palette.danger
                            else -> palette.warning
                        }
                        Panel(palette = palette) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Notifications, contentDescription = null, tint = tint)
                                Spacer(Modifier.width(Space.x3))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = com.tarek.tekanet.notifications.AlertText.describe(context, alert),
                                        style = TekText.body,
                                        color = palette.textPrimary,
                                    )
                                    Text(
                                        text = com.tarek.tekanet.core.Formatters.relative(alert.createdAt).asString(),
                                        style = TekText.micro,
                                        color = palette.textTertiary,
                                    )
                                }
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
                        // The per-feature switches belong to a device; the index opens the
                        // first watched phone's page rather than the settings panel again.
                        onOpenFeatures = {
                            state.devices.firstOrNull()?.let { first ->
                                actions.onOpenFeatures(first.device.deviceId)
                            }
                        },
                        onOpenSelfTest = actions.onOpenSelfTest,
                        onOpenPackage = actions.onOpenPackage,
                        onUsageAccess = actions.onUsageAccess,
                        onTogglePreview = actions.onTogglePreview,
                    ),
                    previewChild = state.previewChild,
                    featuresAvailable = state.devices.isNotEmpty(),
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

/**
 * What is wrong with one child phone, in one line.
 *
 * "مش بيتصل" alone told the parent nothing he could act on: the phone he was looking at was
 * offline and missing every grant, and the only next step was to walk someone through it.
 * This names the grants the phone last reported, and when it was last heard from.
 */
@Composable
private fun deviceDetail(device: com.tarek.tekanet.data.model.DeviceDoc): String? {
    val missing = buildList {
        if (!device.usageAccessGranted) add(stringResource(R.string.device_missing_usage))
        if (!device.vpnConsent) add(stringResource(R.string.device_missing_vpn))
        if (!device.notificationsGranted) add(stringResource(R.string.device_missing_notifications))
    }
    val network = when (device.netState) {
        "home" -> stringResource(R.string.net_state_home)
        "unsure" -> stringResource(R.string.net_state_unsure)
        "other" -> stringResource(R.string.net_state_other)
        "off" -> stringResource(R.string.net_state_off)
        else -> null
    }
    if (missing.isEmpty() && device.online) return network
    val seen = if (device.lastSeenAt > 0L) {
        stringResource(R.string.device_last_seen, Formatters.relative(device.lastSeenAt).asString())
    } else {
        stringResource(R.string.device_never_seen)
    }
    return (listOfNotNull(network) + missing + seen).joinToString(" · ")
}

/** The share of the package already used, as a ring on the hero card. */
@Composable
internal fun HomeRing(fraction: Float, measured: Boolean) {
    Box(modifier = Modifier.size(110.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(100.dp)) {
            val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(Color.White.copy(alpha = 0.22f), -90f, 360f, false, style = stroke)
            if (measured) drawArc(Color.White, -90f, 360f * fraction, false, style = stroke)
        }
        Text(if (measured) "${(fraction * 100).toInt()}%" else "—", style = TekText.title, color = Color.White)
    }
}

/** Days until the monthly package starts over, today included. */
internal fun daysToRenew(): Int {
    val now = java.util.Calendar.getInstance()
    return now.getActualMaximum(java.util.Calendar.DAY_OF_MONTH) - now.get(java.util.Calendar.DAY_OF_MONTH) + 1
}
