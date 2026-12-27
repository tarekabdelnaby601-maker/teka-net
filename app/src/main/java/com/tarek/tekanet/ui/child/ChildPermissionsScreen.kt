package com.tarek.tekanet.ui.child

import com.tarek.tekanet.ui.components.heroSurface
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.RoleChip
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StatusDot

/**
 * The child phone before it can do its job: four numbered steps, one button each.
 *
 * The first two are required and block the home, because the app cannot measure data or
 * hold a block without them. The last two are offered, not demanded.
 */
@Composable
fun ChildPermissionsScreen(
    usageGranted: Boolean,
    vpnPrepared: Boolean,
    notificationsOk: Boolean,
    batteryOk: Boolean,
    onOpenUsage: () -> Unit,
    onRequestVpn: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenBattery: () -> Unit,
    onRecheck: () -> Unit,
) {
    ScreenScaffold(title = stringResource(R.string.child_permissions_title)) {
        val ready = listOf(usageGranted, vpnPrepared, notificationsOk, batteryOk).count { it }
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxWidth().heroSurface(if (usageGranted && vpnPrepared) 0L else 80L, 100L).padding(16.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            com.tarek.tekanet.ui.parent.HomeRing(ready / 4f, true)
        }
        PermissionCard(
            number = 1,
            required = true,
            title = stringResource(R.string.intro_usage_title),
            reason = stringResource(R.string.intro_usage_reason),
            granted = usageGranted,
            actionLabel = stringResource(R.string.child_open_settings),
            onAction = onOpenUsage,
        )
        PermissionCard(
            number = 2,
            required = true,
            title = stringResource(R.string.intro_vpn_title),
            reason = stringResource(R.string.intro_vpn_reason),
            granted = vpnPrepared,
            actionLabel = stringResource(R.string.child_protection_enable),
            onAction = onRequestVpn,
        )
        PermissionCard(
            number = 3,
            required = false,
            title = stringResource(R.string.intro_notifications_title),
            reason = stringResource(R.string.intro_notifications_reason),
            granted = notificationsOk,
            actionLabel = stringResource(R.string.child_open_settings),
            onAction = onOpenNotifications,
        )
        PermissionCard(
            number = 4,
            required = false,
            title = stringResource(R.string.intro_battery_title),
            reason = stringResource(R.string.intro_battery_reason),
            granted = batteryOk,
            actionLabel = stringResource(R.string.child_open_settings),
            onAction = onOpenBattery,
        )
        PrimaryButton(
            text = stringResource(R.string.permissions_recheck),
            onClick = onRecheck,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PermissionCard(
    number: Int,
    required: Boolean,
    title: String,
    reason: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The step number, so the order is visible at a glance.
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            RoleChip(
                label = if (required) {
                    stringResource(R.string.permissions_required)
                } else {
                    stringResource(R.string.permissions_optional)
                },
                highlighted = required,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusDot(online = granted)
            // The text takes the remaining width, so the dot stays beside it instead of
            // being pushed to the far edge by a long sentence.
            Text(
                text = reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (!granted) {
            SecondaryButton(text = actionLabel, onClick = onAction)
        }
    }
}
