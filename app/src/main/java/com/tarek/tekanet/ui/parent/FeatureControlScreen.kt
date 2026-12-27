package com.tarek.tekanet.ui.parent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.NumberStepper
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StatusDot
import com.tarek.tekanet.ui.components.StuckNotice
import com.tarek.tekanet.ui.components.SwitchRow

@Composable
fun FeatureControlScreen(
    onBack: () -> Unit,
    viewModel: FeatureControlViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Written as the app leaves the screen: the lock is drawn on pause and clears this view
    // model, so an unwritten change came back as it was.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP
            ) {
                viewModel.saveFromBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val settings = state.settings

    // The device this page writes, by name: it edits one phone and can copy to all of
    // them, and it used to say neither.
    val deviceName = state.devices.firstOrNull { it.deviceId == viewModel.deviceId }
        ?.displayName?.takeIf { it.isNotBlank() }
        ?: viewModel.deviceId
    // The system back gesture takes the same route as the arrow, so a change is written
    // whichever way the parent leaves the page.
    BackHandler { viewModel.saveAndExit(onBack) }

    ScreenScaffold(
        title = stringResource(R.string.features_title),
        subtitle = stringResource(R.string.features_subtitle_device, deviceName),
        // Both ways out write first: the arrow and the system back gesture.
        onBack = { viewModel.saveAndExit(onBack) },
    ) {
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }

        // What this phone has and has not been given. The parent cannot grant these from
        // here; the section says what each one is and where it is granted.
        state.devices.firstOrNull { it.deviceId == viewModel.deviceId }?.let { device ->
            SectionCard(title = stringResource(R.string.permissions_title)) {
                PermissionLine(
                    label = stringResource(R.string.detail_usage_access),
                    granted = device.usageAccessGranted,
                    hint = stringResource(R.string.permissions_usage_hint),
                )
                PermissionLine(
                    label = stringResource(R.string.detail_vpn),
                    granted = device.vpnConsent,
                    hint = stringResource(R.string.permissions_vpn_hint),
                )
                PermissionLine(
                    label = stringResource(R.string.detail_monitoring),
                    granted = device.monitoringActive,
                    hint = stringResource(R.string.permissions_monitoring_hint),
                )
                // The hub counts four and this card listed three.
                PermissionLine(
                    label = stringResource(R.string.permissions_notifications),
                    granted = device.notificationsGranted,
                    hint = stringResource(R.string.permissions_notifications_hint),
                )
            }
        }

        SectionCard(title = stringResource(R.string.features_monitoring)) {
            SwitchRow(
                title = stringResource(R.string.features_monitoring_enabled),
                subtitle = stringResource(R.string.features_monitoring_hint),
                checked = settings.monitoringEnabled,
                onCheckedChange = { on -> viewModel.edit { it.copy(monitoringEnabled = on) } },
            )
            SwitchRow(
                title = stringResource(R.string.features_sync),
                subtitle = stringResource(R.string.features_sync_hint),
                checked = settings.syncEnabled,
                onCheckedChange = { on -> viewModel.edit { it.copy(syncEnabled = on) } },
            )
        }

        SectionCard(title = stringResource(R.string.features_blocking)) {
            SwitchRow(
                title = stringResource(R.string.features_foreground_only),
                checked = settings.foregroundOnly,
                onCheckedChange = { on -> viewModel.edit { it.copy(foregroundOnly = on) } },
            )
        }

        SectionCard(title = stringResource(R.string.features_quota)) {
            SwitchRow(
                title = stringResource(R.string.features_quota_enabled),
                checked = settings.wifiQuotaEnabled,
                onCheckedChange = { on -> viewModel.edit { it.copy(wifiQuotaEnabled = on) } },
            )
            if (settings.wifiQuotaEnabled) {
                NumberStepper(
                    value = settings.wifiQuotaMb,
                    // Zero means "no quota", not a quota of zero.
                    // Zero stays a value; the switch is what turns the quota off.
                    onValueChange = { mb -> viewModel.edit { it.copy(wifiQuotaMb = mb) } },
                    step = 1000,
                    max = 500_000,
                    label = stringResource(R.string.features_quota_mb),
                )
                if (settings.wifiQuotaMb <= 0) {
                    Text(
                        text = stringResource(R.string.quota_zero_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.features_quota_action),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuotaAction.entries.forEach { action ->
                        FilterChip(
                            selected = settings.wifiQuotaAction == action,
                            onClick = { viewModel.setQuotaAction(action) },
                            label = { Text(quotaActionLabel(action)) },
                        )
                    }
                }
            }
        }

        // The package size lives on the package screen, next to the numbers it is
        // compared with: two controls for one number is how they disagree.
        SectionCard(title = stringResource(R.string.features_apply)) {
            SwitchRow(
                title = stringResource(R.string.features_apply_all),
                subtitle = stringResource(R.string.features_apply_all_hint),
                checked = state.applyToAll,
                onCheckedChange = viewModel::setApplyToAll,
            )
        }

        if (!state.settingsLoaded) {
            StuckNotice(loading = state.loading, onRetry = viewModel::retry)
            NoticeCard(stringResource(R.string.detail_settings_loading), NoticeTone.Info)
        }
        if (state.saved) {
            NoticeCard(stringResource(R.string.detail_saved), NoticeTone.Info)
        }
        if (state.applySkipped.isNotEmpty()) {
            NoticeCard(
                stringResource(
                    R.string.features_apply_skipped,
                    state.applySkipped.distinct().joinToString("، "),
                ),
                NoticeTone.Warning,
            )
        }
        PrimaryButton(
            text = stringResource(R.string.detail_save),
            onClick = viewModel::save,
            enabled = state.settingsLoaded,
            loading = state.saving,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun quotaActionLabel(action: QuotaAction): String = when (action) {
    QuotaAction.ALERT -> stringResource(R.string.quota_alert)
    QuotaAction.BLOCK_ALL -> stringResource(R.string.quota_block_all)
}

@Composable
private fun PermissionLine(label: String, granted: Boolean, hint: String) {
    androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            StatusDot(online = granted)
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
