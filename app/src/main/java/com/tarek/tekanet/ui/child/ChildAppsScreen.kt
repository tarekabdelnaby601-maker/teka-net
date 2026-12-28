package com.tarek.tekanet.ui.child

import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Switch
import com.tarek.tekanet.core.asString
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import com.tarek.tekanet.ui.components.BarItem
import com.tarek.tekanet.ui.components.BottomBar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.AppAvatar
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.theme.Azure

/**
 * The apps panel: every app on the phone in one list, heaviest first.
 *
 * A row is the app's icon, its name, what it used today, and the block button. The row
 * opens the app's own page; the button cuts it. One list, not a grid and a ranking: the
 * apps that used nothing sit at the bottom, and the search matches any part of a name.
 */
@Composable
fun ChildAppsScreen(
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onHome: () -> Unit = onBack,
    viewModel: ChildAppsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    // The consent dialog is the only way a tunnel can start on a phone that never gave it,
    // and this button promised to start the filter without ever asking. The home screen
    // asked; this one only re-derived, so the tap did nothing visible and the warning stayed.
    val vpnLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // A cancelled consent is not a start: the derive ran anyway and the screen was left
        // claiming a filter that was never given permission.
        if (result.resultCode == android.app.Activity.RESULT_OK) viewModel.startTunnel()
    }
    // A filter killed by the system comes back by itself, on the same rule the home screen
    // uses: being on this screen is reason enough when there is something to enforce.
    // Keyed on what the rule reads, not only on the tunnel: on the first frame the app list
    // has not been read yet, so the rule was judged over an empty phone and never ran again.
    androidx.lifecycle.compose.LifecycleResumeEffect(state.tunnelUp, state.blockedCount, state.enforcing) {
        viewModel.startFilterIfNeeded()
        onPauseOrDispose { }
    }
    ChildAppsContent(
        state = state,
        onBack = onBack,
        onOpenSettings = onOpenSettings,
        onOpenApp = onOpenApp,
        onQuery = viewModel::setQuery,
        onFilter = viewModel::setFilter,
        onShowSystem = viewModel::setShowSystem,
        onUnblockAll = viewModel::unblockAll,
        onHome = onHome,
        onStartTunnel = {
            // A preview of the child's screen on the parent's phone must never ask for a
            // child tunnel: the home screen has the same guard, and without it this button
            // raised a VPN consent dialog on the parent's own device.
            if (!state.preview) {
                val consent = runCatching { android.net.VpnService.prepare(context) }.getOrNull()
                if (consent != null) vpnLauncher.launch(consent) else viewModel.startTunnel()
            }
        },
        onRetry = viewModel::retryApps,
        onToggleBlock = { packageName, blocked -> viewModel.setBlocked(packageName, blocked) },
    )
}

/**
 * The list itself, without a view model.
 *
 * Split out so it can be drawn off-device with a state that has apps in it: the screen was
 * only ever reachable on a phone with apps installed, so its layout was never looked at.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChildAppsContent(
    state: ChildAppsViewModel.UiState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenApp: (String) -> Unit,
    onQuery: (String) -> Unit,
    onFilter: (ChildAppsViewModel.Filter) -> Unit = {},
    onHome: () -> Unit = onBack,
    onStartTunnel: () -> Unit,
    onRetry: () -> Unit,
    onToggleBlock: (String, Boolean) -> Unit,
    onShowSystem: (Boolean) -> Unit = {},
    onUnblockAll: () -> Unit = {},
) {
    var searching by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(false)
    }
    var askAll by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (askAll) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askAll = false },
            text = { Text(stringResource(R.string.child_unblock_all_ask)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { askAll = false; onUnblockAll() }) {
                    Text(stringResource(R.string.child_unblock_all))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { askAll = false }) {
                    Text(stringResource(R.string.child_cancel))
                }
            },
        )
    }
    ScreenScaffold(
        bottomBar = {
            ChildBar(
                selected = 1,
                onHome = onHome,
                onApps = {},
                onSettings = onOpenSettings,
            )
        },
        title = stringResource(R.string.child_apps_panel_title),
        onBack = onBack,
        scrollable = false,
        onRefresh = onRetry,
    ) {
        if (searching) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.child_apps_search)) },
                trailingIcon = {
                    androidx.compose.material3.IconButton(onClick = { onQuery(""); searching = false }) {
                        androidx.compose.material3.Icon(Icons.Filled.Clear, null)
                    }
                },
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    ChildAppsViewModel.Filter.ALL to R.string.apps_filter_all,
                    ChildAppsViewModel.Filter.BLOCKED to R.string.apps_filter_blocked,
                    ChildAppsViewModel.Filter.OPEN to R.string.apps_filter_open,
                ).forEach { (filter, title) ->
                    val on = state.filter == filter
                    val colors = MaterialTheme.colorScheme
                    androidx.compose.material3.Surface(
                        selected = on,
                        onClick = { onFilter(filter) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (on) colors.primary else colors.surface,
                        contentColor = if (on) colors.onPrimary else colors.onSurfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, if (on) colors.primary else colors.outline,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = (if (on) "✓ " else "") + stringResource(title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else null,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
                androidx.compose.material3.IconButton(onClick = { searching = true }) {
                    androidx.compose.material3.Icon(
                        Icons.Filled.Search, stringResource(R.string.child_apps_search),
                    )
                }
            }
        }

        val somethingBlocked = state.blockedCount > 0 || state.capStopped > 0
        if (somethingBlocked && state.enforcing && !state.tunnelUp) {
            // Said before the list, not after a tap: a block cannot hold while the filter
            // is not running, and the person needs to know that before he sets one.
            // Only when there is something to enforce: with nothing blocked the tunnel is
            // down by design, and the warning asked him to start a filter he did not need.
            // Two sentences, because the two cases are different: a block that is not
            // enforced, and an app stopped by its own daily cap.
            NoticeCard(
                text = stringResource(
                    when {
                        state.blockedCount > 0 -> R.string.child_apps_tunnel_down
                        // The cap is what stopped the app, not a block: said in its own
                        // words, because the block sentence would be wrong here.
                        state.capStopped > 0 -> R.string.child_apps_tunnel_down_cap
                        else -> R.string.child_apps_tunnel_down
                    },
                ),
                tone = NoticeTone.Warning,
            )
            // A preview of a child's phone cannot start anything, so it does not offer a
            // button that is skipped when tapped.
            if (!state.preview) {
                SecondaryButton(
                    text = stringResource(R.string.child_apps_tunnel_start),
                    onClick = onStartTunnel,
                )
            }
        }

        if (!state.loading) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.child_apps_summary,
                        Size.format(state.totalBytes).asString(),
                        state.blockedCount.toString(),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                if (state.ownBlocks > 0) {
                    androidx.compose.material3.TextButton(onClick = { askAll = true }) {
                        Text(stringResource(R.string.child_unblock_all))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(
                    checked = state.showSystem,
                    onCheckedChange = onShowSystem,
                )
                Text(
                    text = stringResource(R.string.child_apps_show_system),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        if (state.loading) {
            // The list is a PackageManager read over every installed app: while it runs,
            // "لسه مفيش تطبيقات على الجهاز" was a claim about the phone, not about a read
            // that had not finished.
            Text(
                text = stringResource(R.string.child_apps_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (state.tiles.isEmpty()) {
            Text(
                // A search that matched nothing is not a phone with no apps.
                text = stringResource(
                    when {
                        state.appsReadFailed -> R.string.child_apps_read_failed
                        state.query.isBlank() && state.filter == ChildAppsViewModel.Filter.ALL -> R.string.child_no_apps
                        else -> R.string.child_apps_no_match
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.appsRetryFailed) {
                Text(
                    text = stringResource(R.string.child_apps_retry_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (state.appsReadFailed) {
                // A failed read left the screen with a sentence and nothing to do about it.
                SecondaryButton(
                    text = stringResource(R.string.gate_stuck_retry),
                    onClick = onRetry,
                )
            }
        } else {
            // One list, composed as it scrolls: a phone with 150 apps composes the eight
            // rows on screen, not all 150 at once.
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            com.tarek.tekanet.ui.components.KeepAtTop(
                listState,
                state.tiles.firstOrNull()?.packageName,
                state.query + "|" + state.filter.name,
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val biggest = state.tiles.maxOfOrNull { it.bytes }?.coerceAtLeast(1L) ?: 1L
                items(items = state.tiles, key = { tile -> tile.packageName }) { tile ->
                    AppRow(
                        tile = tile,
                        share = (tile.bytes.toFloat() / biggest).coerceIn(0f, 1f),
                        measuredToday = state.todayMeasured,
                        onOpen = { onOpenApp(tile.packageName) },
                        onToggleBlock = { blocked -> onToggleBlock(tile.packageName, blocked) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AppRow(
    tile: ChildAppsViewModel.Tile,
    share: Float,
    measuredToday: Boolean,
    onOpen: () -> Unit,
    onToggleBlock: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The whole row opens the app, and it dims while the app is cut, so a blocked
            // app looks like a blocked app at a glance.
            .clickable(onClick = onOpen)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Right to left: the icon first, then the name, then the button at the far left.
        AppAvatar(
            packageName = tile.packageName,
            label = tile.label,
            png = tile.icon,
            size = 32.dp,
            modifier = Modifier.alpha(if (tile.blocked) 0.55f else 1f),
        )
        Column(modifier = Modifier.weight(1f).alpha(if (tile.blocked) 0.55f else 1f)) {
            Text(
                text = tile.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (tile.lockedByParent) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 3.dp).height(12.dp),
                    )
                    Text(
                        text = stringResource(R.string.child_apps_from_parent),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            } else {
                Text(
                text = if (tile.inToday) {
                    // A row that says zero is a measured zero, and it printed "not in
                    // today's list" like an app the day never mentioned.
                    Size.format(tile.bytes).asString()
                } else if (measuredToday) {
                    // The day was measured and this app is not in its list: not the same
                    // fact as a day nobody measured.
                    stringResource(R.string.child_apps_not_listed)
                } else {
                    stringResource(R.string.child_bytes_unknown)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            }
            if (tile.inToday && share > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(share.coerceAtLeast(0.02f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            // Under the name, so the boxes keep their room.
            if (tile.capBlocked) {
                // The app used today's cap, and the child cannot lift that from here.
                Text(
                    text = stringResource(R.string.child_apps_cap_blocked),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        BlockNetChips(
            packageName = tile.packageName,
            blocked = tile.blocked,
            enabled = !tile.lockedByParent && !tile.capBlocked,
            onBlock = onToggleBlock,
        )
    }
}
