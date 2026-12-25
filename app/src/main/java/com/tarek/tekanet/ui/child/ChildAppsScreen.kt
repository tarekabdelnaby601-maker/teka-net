package com.tarek.tekanet.ui.child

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
    viewModel: ChildAppsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ChildAppsContent(
        state = state,
        onBack = onBack,
        onOpenApp = onOpenApp,
        onQuery = viewModel::setQuery,
        onStartTunnel = viewModel::startTunnel,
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
@Composable
fun ChildAppsContent(
    state: ChildAppsViewModel.UiState,
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit,
    onQuery: (String) -> Unit,
    onStartTunnel: () -> Unit,
    onRetry: () -> Unit,
    onToggleBlock: (String, Boolean) -> Unit,
) {
    ScreenScaffold(
        title = stringResource(R.string.child_apps_panel_title),
        subtitle = if (state.blockedCount > 0) {
            pluralStringResource(
                R.plurals.child_apps_blocked_count,
                state.blockedCount,
                state.blockedCount.toString(),
            )
        } else {
            null
        },
        onBack = onBack,
        scrollable = false,
    ) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.child_apps_search)) },
        )

        if (!state.tunnelUp) {
            // Said before the list, not after a tap: a block cannot hold while the filter
            // is not running, and the person needs to know that before he sets one.
            NoticeCard(
                text = stringResource(R.string.child_apps_tunnel_down),
                tone = NoticeTone.Warning,
            )
            SecondaryButton(
                text = stringResource(R.string.child_apps_tunnel_start),
                onClick = onStartTunnel,
            )
        } else if (state.blockNotApplied) {
            NoticeCard(
                text = stringResource(R.string.child_apps_block_not_applied),
                tone = NoticeTone.Warning,
            )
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
                        state.query.isBlank() -> R.string.child_no_apps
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(items = state.tiles, key = { tile -> tile.packageName }) { tile ->
                    AppRow(
                        tile = tile,
                        measuredToday = state.todayMeasured,
                        onOpen = { onOpenApp(tile.packageName) },
                        onToggleBlock = { onToggleBlock(tile.packageName, !tile.blocked) },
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
    measuredToday: Boolean,
    onOpen: () -> Unit,
    onToggleBlock: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The whole row opens the app, and it dims while the app is cut, so a blocked
            // app looks like a blocked app at a glance.
            .alpha(if (tile.blocked) 0.55f else 1f)
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Right to left: the icon first, then the name, then the button at the far left.
        AppAvatar(
            packageName = tile.packageName,
            label = tile.label,
            png = tile.icon,
            size = 38.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tile.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (tile.inToday) {
                    // A row that says zero is a measured zero, and it printed "not in
                    // today's list" like an app the day never mentioned.
                    Size.format(tile.bytes)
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
        if (tile.capBlocked) {
            // Said, not silently disabled: the app is stopped because it used today's cap,
            // and the child cannot lift that from here.
            Text(
                text = stringResource(R.string.child_apps_cap_blocked),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (tile.lockedByParent) {
            // The same, for the other rule that holds an app shut from this screen: the
            // button is drawn as unavailable and the row says who set the block, so a tap
            // that does nothing is never the only answer the child gets.
            Text(
                text = stringResource(R.string.child_apps_parent_blocked),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BlockButton(
            blocked = tile.blocked,
            enabled = !tile.lockedByParent && !tile.capBlocked,
            onClick = onToggleBlock,
        )
    }
}

/**
 * The block button.
 *
 * Muted with a slash through the word while the app is open, solid blue with a glow while
 * it is cut. A block the main device set is shown, not offered: it stays lit and refuses
 * the tap.
 */
@Composable
private fun BlockButton(blocked: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    // One width for both verbs: the action column stays put down the list, so a row is
    // read once instead of hunted for.
    val width = Modifier.widthIn(min = 84.dp)
    // What the tap does, not what the app's state is: an unblock action labelled حجب
    // reads as a button that blocks.
    val label = stringResource(
        if (blocked) R.string.apps_unblock_button else R.string.apps_block_button,
    )
    if (blocked) {
        // Lifting a block is not a primary action: it wears the quiet surface, not a hue.
        // The blue here was the loudest colour on the child's list and meant nothing.
        // A block this screen cannot lift is drawn muted, not solid: it used to look exactly
        // like a live button, so the tap that was refused read as a button that does not
        // work - on the one screen where the app was also still blocked.
        Box(
            modifier = width
                .then(
                    if (enabled) {
                        Modifier.shadow(
                            elevation = 10.dp,
                            shape = shape,
                            ambientColor = MaterialTheme.colorScheme.surfaceVariant,
                            spotColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(shape)
                .background(
                    if (enabled) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    },
                )
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
                    .copy(alpha = if (enabled) 1f else 0.65f),
            )
        }
    } else {
        Box(
            modifier = width
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
