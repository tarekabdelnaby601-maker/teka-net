package com.tarek.tekanet.ui.parent

import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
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

/**
 * One area of one device's controls, on its own page.
 *
 * Every section reads the same settings document and writes back only the keys the
 * parent changed, so opening a section, changing nothing and saving costs no write.
 */
@Composable
fun DeviceSectionScreen(
    onBack: () -> Unit,
    viewModel: DeviceSectionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Written as the app leaves the screen, not only from the save button: the app lock is
    // drawn on pause and clears this view model, so an unwritten switch came back as it was
    // while the parent had already seen it flipped.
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
    val section = viewModel.section

    // The system back gesture takes the same route as the arrow, so a change is written
    // whichever way the parent leaves the page.
    BackHandler { viewModel.saveAndExit(onBack) }

    ScreenScaffold(
        title = sectionTitle(section),
        subtitle = state.device?.displayName,
        // Both ways out write first: the arrow and the system back gesture.
        onBack = { viewModel.saveAndExit(onBack) },
    ) {
        StuckNotice(loading = !state.settingsLoaded && state.error == null, onRetry = viewModel::retry)
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }

        when (section) {
            DeviceSection.QUOTA -> SectionCard(title = stringResource(R.string.features_quota)) {
                CheckEveryPicker(settings.checkEveryMinutes) { minutes ->
                    viewModel.edit { it.copy(checkEveryMinutes = minutes) }
                }
                SwitchRow(
                    title = stringResource(R.string.features_quota_enabled),
                    checked = settings.wifiQuotaEnabled,
                    onCheckedChange = { on -> viewModel.edit { it.copy(wifiQuotaEnabled = on) } },
                )
                if (settings.wifiQuotaEnabled) {
                    NumberStepper(
                        value = settings.wifiQuotaMb,
                        // Zero is not a quota of zero megabytes, it is "no quota": leaving
                        // the switch on with 0 used to be a silent no-op.
                        // Zero stays a value inside the card, with the hint under it.
                        // Only the switch turns the quota off: collapsing the card the
                        // moment the number hit zero took the control out from under the
                        // person using it.
                        onValueChange = { mb -> viewModel.edit { it.copy(wifiQuotaMb = mb) } },
                        step = 1000,
                        max = 500_000,
                        label = stringResource(R.string.features_quota_mb),
                    )
                    if (settings.wifiQuotaMb > 0) {
                        val quota = com.tarek.tekanet.domain.DailyQuota
                        TemporaryExtra(
                            title = stringResource(R.string.extra_month_title),
                            current = quota.monthExtraMb(settings),
                            onAdd = { mb ->
                                viewModel.edit {
                                    it.copy(
                                        quotaExtraMb = quota.monthExtraMb(it) + mb,
                                        quotaExtraMonth = com.tarek.tekanet.core.TrustedClock.monthKey(),
                                    )
                                }
                            },
                            onClear = { viewModel.edit { it.copy(quotaExtraMb = 0) } },
                        )
                    }
                    if (settings.wifiQuotaMb <= 0) {
                        Text(
                            text = stringResource(R.string.quota_zero_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    NumberStepper(
                        value = settings.wifiDailyQuotaMb,
                        onValueChange = { mb -> viewModel.edit { it.copy(wifiDailyQuotaMb = mb) } },
                        step = 100,
                        max = 50_000,
                        label = stringResource(R.string.quota_daily_mb),
                    )
                    if (settings.wifiDailyQuotaMb > 0) {
                        val quota = com.tarek.tekanet.domain.DailyQuota
                        TemporaryExtra(
                            title = stringResource(R.string.extra_day_title),
                            current = quota.dayExtraMb(settings),
                            onAdd = { mb ->
                                viewModel.edit {
                                    it.copy(
                                        dailyExtraMb = quota.dayExtraMb(it) + mb,
                                        dailyExtraDay = com.tarek.tekanet.core.TrustedClock.dayKey(),
                                    )
                                }
                            },
                            onClear = { viewModel.edit { it.copy(dailyExtraMb = 0) } },
                        )
                        SwitchRow(
                            title = stringResource(R.string.quota_carry),
                            checked = settings.wifiCarryOver,
                            onCheckedChange = { on -> viewModel.edit { it.copy(wifiCarryOver = on) } },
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
                                onClick = { viewModel.edit { it.copy(wifiQuotaAction = action) } },
                                label = { Text(quotaActionLabel(action)) },
                            )
                        }
                    }
                }
            }

            DeviceSection.BLOCKING -> SectionCard(title = stringResource(R.string.detail_blocking)) {
                SwitchRow(
                    title = stringResource(R.string.features_foreground_only),
                    checked = settings.foregroundOnly,
                    onCheckedChange = { on -> viewModel.edit { it.copy(foregroundOnly = on) } },
                )
                Text(
                    text = stringResource(R.string.detail_blocking_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            DeviceSection.PERMISSIONS -> SectionCard(title = stringResource(R.string.permissions_title)) {
                val device = state.device
                PermissionLine(
                    label = stringResource(R.string.detail_usage_access),
                    granted = device?.usageAccessGranted == true,
                    hint = stringResource(R.string.permissions_usage_hint),
                )
                // Consent, not the live tunnel: a phone with nothing to block runs no
                // tunnel and is perfectly healthy.
                PermissionLine(
                    label = stringResource(R.string.detail_vpn),
                    granted = device?.vpnConsent == true,
                    hint = stringResource(R.string.permissions_vpn_hint),
                )
                PermissionLine(
                    label = stringResource(R.string.detail_notifications),
                    granted = device?.notificationsGranted == true,
                    hint = stringResource(R.string.permissions_notifications_hint),
                )
                PermissionLine(
                    label = stringResource(R.string.detail_monitoring),
                    granted = device?.monitoringActive == true,
                    hint = stringResource(R.string.permissions_monitoring_hint),
                )
            }
        }

        if (state.saved) {
            NoticeCard(stringResource(R.string.detail_saved), NoticeTone.Info)
        }
        // The quota and blocking sections both carry switches that are written on save.
        // The blocking switch used to move and stay moved with nothing written, no reload
        // sent to the phone, and the hub row still reading the old value.
        if (section == DeviceSection.QUOTA || section == DeviceSection.BLOCKING) {
            PrimaryButton(
                text = stringResource(R.string.detail_save),
                onClick = viewModel::save,
                enabled = state.settingsLoaded,
                loading = state.saving,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun sectionTitle(section: DeviceSection): String = when (section) {
    DeviceSection.QUOTA -> stringResource(R.string.features_quota)
    DeviceSection.BLOCKING -> stringResource(R.string.detail_blocking)
    DeviceSection.PERMISSIONS -> stringResource(R.string.permissions_title)
}

@Composable
private fun PermissionLine(label: String, granted: Boolean, hint: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            StatusDot(online = granted)
            Spacer(Modifier.width(8.dp))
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

@Composable
private fun quotaActionLabel(action: QuotaAction): String = when (action) {
    QuotaAction.ALERT -> stringResource(R.string.quota_alert)
    QuotaAction.BLOCK_ALL -> stringResource(R.string.quota_block_all)
}

/** A top-up for the current day or month only; any number of megabytes. */
@androidx.compose.runtime.Composable
private fun TemporaryExtra(title: String, current: Int, onAdd: (Int) -> Unit, onClear: () -> Unit) {
    val (text, setText) = androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf("500")
    }
    androidx.compose.material3.OutlinedTextField(
        value = text,
        onValueChange = { typed -> setText(typed.filter { it.isDigit() }.take(6)) },
        singleLine = true,
        label = { Text(title) },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
        ),
    )
    androidx.compose.material3.FilledTonalButton(
        enabled = (text.toIntOrNull() ?: 0) > 0,
        onClick = { onAdd(text.toIntOrNull() ?: 0) },
    ) {
        Text(stringResource(R.string.extra_add, text))
    }
    if (current > 0) {
        androidx.compose.material3.TextButton(onClick = onClear) {
            Text(stringResource(R.string.extra_clear, current.toString()))
        }
    }
}

/** How often the child's phone checks the quota and the app limits. */
@Composable
private fun CheckEveryPicker(minutes: Int, onChange: (Int) -> Unit) {
    val interval = com.tarek.tekanet.domain.CheckInterval
    var chosenCustom by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var chosenUnit by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
    val continuous = minutes == interval.CONTINUOUS
    val custom = !continuous && (chosenCustom || minutes != interval.DEFAULT_MINUTES)
    val unit = when {
        chosenUnit > 0 -> chosenUnit
        minutes >= 1440 && minutes % 1440 == 0 -> 1440
        minutes >= 60 && minutes % 60 == 0 -> 60
        else -> 1
    }
    val count = (minutes / unit).coerceAtLeast(1)
    fun set(number: Int, size: Int) = onChange((number.coerceAtLeast(1) * size).coerceAtMost(interval.MAX_MINUTES))

    Text(text = stringResource(R.string.check_every_title), style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = !continuous && !custom,
            onClick = {
                chosenCustom = false
                chosenUnit = 0
                onChange(interval.DEFAULT_MINUTES)
            },
            label = { Text(stringResource(R.string.check_every_default)) },
        )
        FilterChip(
            selected = continuous,
            onClick = {
                chosenCustom = false
                onChange(interval.CONTINUOUS)
            },
            label = { Text(stringResource(R.string.check_every_continuous)) },
        )
        FilterChip(
            selected = custom,
            onClick = {
                chosenCustom = true
                if (continuous) onChange(interval.DEFAULT_MINUTES)
            },
            label = { Text(stringResource(R.string.check_every_custom)) },
        )
    }
    if (custom) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                1 to R.string.check_unit_minutes,
                60 to R.string.check_unit_hours,
                1440 to R.string.check_unit_days,
            ).forEach { (size, name) ->
                FilterChip(
                    selected = unit == size,
                    onClick = {
                        chosenCustom = true
                        chosenUnit = size
                        set(count, size)
                    },
                    label = { Text(stringResource(name)) },
                )
            }
        }
        NumberStepper(
            value = count,
            onValueChange = { number ->
                chosenCustom = true
                chosenUnit = unit
                set(number, unit)
            },
            step = 1,
            max = interval.MAX_MINUTES / unit,
            label = stringResource(R.string.check_every_number),
        )
    }
    Text(
        text = stringResource(R.string.check_every_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
