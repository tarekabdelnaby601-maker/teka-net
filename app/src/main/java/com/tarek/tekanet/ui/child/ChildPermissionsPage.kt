package com.tarek.tekanet.ui.child

import android.content.Intent
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StatusDot

/**
 * The permissions page: every permission the app needs, with what the phone says now.
 *
 * What is missing comes first, each with the button that opens the right system screen.
 * What is already granted sits below, marked as fine and still tappable, because a
 * permission can be taken away later and this is where he would look to see that.
 */
@Composable
fun ChildPermissionsPage(
    onBack: (() -> Unit)? = null,
    /**
     * The gate, not the page: a child phone that is missing a grant cannot leave this
     * screen, so there is no back arrow and the top of it says why it is here.
     */
    blocking: Boolean = false,
    viewModel: ChildPermissionsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissions = remember { DevicePermissions(context) }

    // Consent comes back through a result, not a value: refresh and bring the tunnel up.
    val cutLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { viewModel.onCutConsentReturned() }

    // The system settings screens are a different app: the state can change while this
    // page is in the background, so every return re-reads it instead of trusting a cache.
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    fun openSystem(key: ChildPermissionsViewModel.Key) {
        when (key) {
            ChildPermissionsViewModel.Key.USAGE ->
                runCatching { context.startActivity(permissions.usageAccessIntent()) }
            ChildPermissionsViewModel.Key.CUT -> {
                val intent: Intent? = VpnService.prepare(context)
                if (intent != null) cutLauncher.launch(intent) else viewModel.onCutConsentReturned()
            }
            ChildPermissionsViewModel.Key.NOTIFICATIONS ->
                runCatching { context.startActivity(permissions.notificationsIntent()) }
            ChildPermissionsViewModel.Key.BATTERY ->
                // Same chain as the child home: the standard dialog, then Autostart, then
                // the app's own settings page.
                permissions.openBatterySettings(context)
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.permissions_title),
        onBack = onBack,
        onRefresh = { viewModel.refresh() },
    ) {
        com.tarek.tekanet.ui.components.CounterHero(
            listOf(
                androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_ready) to "${state.granted.size} / ${ChildPermissionsViewModel.Key.entries.size}",
            ),
        )
        if (blocking) {
            // The one sentence a child phone has to be able to read by itself: it is not
            // ready, this is why, and it is not going anywhere until it is.
            NoticeCard(
                text = stringResource(R.string.child_gate_blocked),
                tone = NoticeTone.Warning,
            )
        }
        if (state.allGranted) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(online = true)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.permissions_all_granted),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (!state.loading) {
            // The whole picture first: how much is ready, and the two things that are not
            // permissions but stop the cut all the same.
            SectionCard(title = stringResource(R.string.setup_progress, state.present.size, state.present.size + state.missing.size)) {
                val wifi = remember(state) { permissions.isOnWifi() }
                Text(
                    text = stringResource(if (wifi) R.string.setup_wifi_on else R.string.setup_wifi_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.setup_autostart_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SecondaryButton(
                    text = stringResource(R.string.setup_autostart),
                    onClick = { permissions.openAutostartSettings(context) },
                )
            }
        }

        if (state.missing.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.permissions_step_title, state.missing.size)) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    state.missing.forEach { key ->
                        PermissionRow(
                            key = key,
                            granted = false,
                            actionLabel = if (key == ChildPermissionsViewModel.Key.CUT) {
                                stringResource(R.string.child_protection_enable)
                            } else {
                                stringResource(R.string.child_open_settings)
                            },
                            onOpen = { openSystem(key) },
                        )
                    }
                }
            }
        }

        if (state.present.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.permissions_granted_section)) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    state.present.forEach { key ->
                        PermissionRow(
                            key = key,
                            granted = true,
                            actionLabel = stringResource(R.string.child_open_settings),
                            onOpen = { openSystem(key) },
                        )
                    }
                }
            }
        }

        val admin = remember {
            android.content.ComponentName(context, com.tarek.tekanet.service.TekaAdminReceiver::class.java)
        }
        val policy = remember {
            context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
        }
        SectionCard(title = stringResource(R.string.admin_title)) {
            Text(
                text = stringResource(
                    if (policy?.isAdminActive(admin) == true) R.string.admin_on else R.string.admin_body,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SecondaryButton(
                text = stringResource(R.string.admin_action),
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN,
                            )
                                .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                                .putExtra(
                                    android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                    context.getString(R.string.admin_body),
                                ),
                        )
                    }
                },
            )
        }

        // Not a permission: a switch in the system's own VPN screen. It is what brings
        // the cut back by itself after a reboot, without this app running at all.
        SectionCard(title = stringResource(R.string.vpn_always_on_title)) {
            // Read, not assumed: the switch lives in the system's screen, and a page that
            // only ever says "do this" leaves him guessing whether he already did.
            Text(
                text = stringResource(
                    when (state.alwaysOn) {
                        true -> R.string.vpn_always_on_state_on
                        false -> R.string.vpn_always_on_state_off
                        null -> R.string.vpn_always_on_state_unknown
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.alwaysOn == true) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = stringResource(R.string.vpn_always_on_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.vpn_always_on_trade),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.vpn_always_on_warning),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SecondaryButton(
                text = stringResource(R.string.vpn_always_on_action),
                onClick = { runCatching { context.startActivity(permissions.vpnSettingsIntent()) } },
            )
            // The same explanation has a second half on many phones: the system has to be
            // told to let this app start by itself. One button, and the resolver finds
            // wherever this device keeps that screen.
            SecondaryButton(
                text = stringResource(R.string.permissions_autostart_action),
                onClick = { permissions.openAutostartSettings(context) },
            )
        }

        SecondaryButton(
            text = stringResource(R.string.permissions_recheck),
            onClick = viewModel::refresh,
        )
    }
}

@Composable
private fun PermissionRow(
    key: ChildPermissionsViewModel.Key,
    granted: Boolean,
    actionLabel: String,
    onOpen: () -> Unit,
) {
    val title = when (key) {
        ChildPermissionsViewModel.Key.USAGE -> stringResource(R.string.intro_usage_title)
        ChildPermissionsViewModel.Key.CUT -> stringResource(R.string.intro_vpn_title)
        ChildPermissionsViewModel.Key.NOTIFICATIONS -> stringResource(R.string.intro_notifications_title)
        ChildPermissionsViewModel.Key.BATTERY -> stringResource(R.string.intro_battery_title)
    }
    val reason = when (key) {
        ChildPermissionsViewModel.Key.USAGE -> stringResource(R.string.intro_usage_reason)
        ChildPermissionsViewModel.Key.CUT -> stringResource(R.string.intro_vpn_reason)
        ChildPermissionsViewModel.Key.NOTIFICATIONS -> stringResource(R.string.intro_notifications_reason)
        ChildPermissionsViewModel.Key.BATTERY -> stringResource(R.string.intro_battery_reason)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // A granted row is still a way in: tapping it opens the same system screen.
            .clickable(enabled = granted, onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(online = granted)
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (granted) {
                    stringResource(R.string.permissions_state_granted)
                } else {
                    stringResource(R.string.permissions_state_missing)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!granted) {
            Spacer(Modifier.height(10.dp))
            PrimaryButton(text = actionLabel, onClick = onOpen)
        }
    }
}
