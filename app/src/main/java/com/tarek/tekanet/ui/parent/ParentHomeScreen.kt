package com.tarek.tekanet.ui.parent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.data.model.AlertKind
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.AnimatedNumber
import com.tarek.tekanet.ui.components.AskForNotificationPermission
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.NumberStepper
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ProgressBar
import com.tarek.tekanet.ui.components.RingGauge
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SkeletonBlock
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StatusDot
import com.tarek.tekanet.ui.components.SwitchRow
import com.tarek.tekanet.ui.components.UsageBarChart
import com.tarek.tekanet.ui.theme.Azure
import com.tarek.tekanet.ui.theme.Hairline
import com.tarek.tekanet.ui.theme.InkCardSmallBottom
import com.tarek.tekanet.ui.theme.InkCardSmallTop
import com.tarek.tekanet.ui.theme.MintBright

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
    onOpenAccount: () -> Unit,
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
    val forecastDate = state.forecastDate

    ScreenScaffold(
        title = stringResource(R.string.parent_title),
        subtitle = if (state.familyName.isNotBlank()) {
            stringResource(R.string.parent_family, state.familyName)
        } else {
            null
        },
    ) {
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }
        if (state.readFailed) {
            NoticeCard(stringResource(R.string.dash_read_failed), NoticeTone.Warning)
        }
        // D4: the first second of every launch used to show the empty "pair a phone" card,
        // which reads as "you have no devices".
        if (state.loading && state.devices.isEmpty()) {
            SectionCard {
                SkeletonBlock(height = 148.dp)
            }
        }

        // ---- hero: data against the quota
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dash_data_hero),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (state.todayMeasured) {
                            Size.format(state.todayWifi)
                        } else {
                            stringResource(R.string.report_not_measured)
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.dash_today_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(14.dp))
                // No ring and no second number here: the hero already prints today with
                // its unit, and a lone "جيجا" beside it was a stray word.
            }
        }

        // ---- the package, as a number to read and never a rule to obey
        SectionCard(modifier = Modifier.clickable(onClick = onOpenPackage)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dash_package_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = when {
                            state.packageMb <= 0 -> stringResource(R.string.dash_not_set)
                            // The rows under this number already say "not measured" for a
                            // month nobody reported: the biggest figure on the page must not
                            // say 0 for the same month.
                            !state.monthMeasured -> stringResource(R.string.stats_month_missing)
                            else -> Size.format(state.measuredBytes)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (state.packageMb > 0) {
                            stringResource(
                                R.string.dash_package_of,
                                Size.format(state.packageMb.toLong() * 1_000_000L),
                                Size.format(
                                    (state.packageMb * 1_000_000L - state.measuredBytes).coerceAtLeast(0L),
                                ),
                            )
                        } else {
                            stringResource(R.string.dash_package_hint)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.packageMb > 0) {
                    RingGauge(
                        progress = (state.measuredMb / state.packageMb).toFloat().coerceIn(0f, 1f),
                        centerValue = kotlin.math.round((state.measuredMb / state.packageMb) * 100)
                            .toInt().toString(),
                        centerCaption = stringResource(R.string.dash_package_percent),
                        modifier = Modifier.size(96.dp),
                    )
                }
            }
            // Two numbers, never one: the size is what the parent says the line is, the
            // consumption is what the phones counted on Wi-Fi.
            Text(
                text = stringResource(R.string.dash_package_split),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // The one place the app and the phone's own data screen can disagree without
            // either being wrong: they count different windows. Said here, once, so the
            // number is never read as a broken measurement.
            if (state.packageMb > 0) {
                Text(
                    text = stringResource(R.string.dash_package_window),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.packageMb > 0 && !state.parentMeasured) {
                Text(
                    text = stringResource(R.string.dash_package_excludes_you),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (!state.parentUsageGranted) {
                NoticeCard(stringResource(R.string.dash_usage_access_needed), NoticeTone.Warning)
                SecondaryButton(
                    text = stringResource(R.string.dash_usage_access_open),
                    onClick = { openUsageAccess(context) },
                )
            }
        }

        // ---- last update + devices
        // One card, full width: it sat in a two-card row whose second card was removed,
        // leaving half the page empty beside it.
        Column {
            SectionCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.dash_devices_online),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = state.devices.count { it.device.online }.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.devices_total_plural,
                        state.devices.size,
                        state.devices.size,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (forecastDate != null) {
            NoticeCard(
                text = stringResource(R.string.dash_forecast, forecastDate),
                tone = NoticeTone.Warning,
            )
        }

        // ---- chart
        SectionCard(title = stringResource(R.string.dash_chart_title)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.rangeDays == 7,
                    onClick = { viewModel.setRange(7) },
                    label = { Text(stringResource(R.string.range_7)) },
                )
                FilterChip(
                    selected = state.rangeDays == 30,
                    onClick = { viewModel.setRange(30) },
                    label = { Text(stringResource(R.string.range_30)) },
                )
            }
            UsageBarChart(bars = state.bars)
        }

        // ---- devices
        SectionCard(title = stringResource(R.string.parent_devices_title)) {
            // Not while loading: the skeleton above already says the list is coming, and
            // "no phones yet" beside it read as the answer.
            if (state.devices.isEmpty() && !state.loading) {
                Text(
                    text = stringResource(R.string.parent_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.devices.forEach { card ->
                DeviceTile(
                    card = card,
                    onClick = { onOpenDevice(card.device.deviceId) },
                    onFeatures = { onOpenFeatures(card.device.deviceId) },
                )
            }
        }

        // ---- alerts
        if (state.alerts.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.dash_alerts)) {
                state.alerts.take(4).forEach { alert ->
                    Text(
                        // One wording for both surfaces: the dashboard kept its own copy,
                        // so the Bidi isolation and the newer kinds reached only the
                        // notification.
                        text = com.tarek.tekanet.notifications.AlertText.describe(context, alert),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ---- top apps
        if (state.topApps.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.dash_top_apps)) {
                state.topApps.forEach { app ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(app.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = Size.format(app.totalBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // ---- the parent code: also the way back after clearing a forgotten one
        SectionCard(title = stringResource(R.string.pin_card_title)) {
            Text(
                text = stringResource(R.string.pin_card_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = state.pinDraft,
                onValueChange = viewModel::setPinDraft,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.create_pin)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
            state.pinError?.let { NoticeCard(it.asString(), NoticeTone.Error) }
            if (state.pinSaved) {
                NoticeCard(stringResource(R.string.pin_card_saved), NoticeTone.Info)
            }
            PrimaryButton(
                text = stringResource(R.string.pin_card_save),
                onClick = viewModel::savePin,
                enabled = state.pinDraft.isNotBlank(),
            )
        }

        // ---- publish a new build for the family's devices
        SectionCard(title = stringResource(R.string.update_publish_title)) {
            Text(
                text = stringResource(R.string.update_publish_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = !state.forceUpdate,
                    onClick = { viewModel.setForceUpdate(false) },
                    label = { Text(stringResource(R.string.update_optional)) },
                )
                FilterChip(
                    selected = state.forceUpdate,
                    onClick = { viewModel.setForceUpdate(true) },
                    label = { Text(stringResource(R.string.update_forced)) },
                )
            }
            PrimaryButton(
                text = stringResource(R.string.update_publish_pick),
                onClick = {
                    // The lock waits while the picker is open: the picker pauses the
                    // activity, and a lock here would pop the graph and take this screen,
                    // with the result callback on it, out of composition. The picked file
                    // then came back to nobody.
                    viewModel.beginPick()
                    apkPicker.launch(arrayOf("application/vnd.android.package-archive"))
                },
                loading = state.publishingUpdate,
            )
            state.updateError?.let { NoticeCard(it.asString(), NoticeTone.Error) }
            if (state.updatePublished) {
                NoticeCard(stringResource(R.string.update_publish_done), NoticeTone.Info)
            }
        }

        // ---- the parent's own phone: a build published from this phone still has to be
        // installed on it, and this is the only place that can happen.
        ownUpdate.available?.let { build ->
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                // Coming back from the installer or from the settings page has to re-read
                // the installed version and the permission, or the button stays dead.
                viewModel.refreshOwnUpdatePermission()
                onPauseOrDispose { }
            }
            SectionCard(title = stringResource(R.string.update_self_title)) {
                Text(
                    text = stringResource(
                        R.string.update_available,
                        build.versionName.ifBlank { build.versionCode.toString() },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    ownUpdate.ready -> PrimaryButton(
                        text = stringResource(R.string.update_install),
                        onClick = viewModel::installOwnUpdate,
                    )
                    ownUpdate.downloading -> ProgressBar(fraction = ownUpdate.progress)
                    else -> PrimaryButton(
                        text = stringResource(R.string.update_download),
                        onClick = viewModel::downloadOwnUpdate,
                    )
                }
                if (ownUpdate.needsPermission) {
                    NoticeCard(stringResource(R.string.update_permission), NoticeTone.Warning)
                    SecondaryButton(
                        text = stringResource(R.string.update_open_settings),
                        onClick = viewModel::openOwnUpdateSettings,
                    )
                }
                if (ownUpdate.failed) {
                    NoticeCard(stringResource(R.string.update_failed), NoticeTone.Error)
                }
                if (ownUpdate.waitingForWifi) {
                    NoticeCard(stringResource(R.string.update_waiting_wifi), NoticeTone.Info)
                }
                if (ownUpdate.installFailed) {
                    NoticeCard(stringResource(R.string.update_install_failed), NoticeTone.Warning)
                }
                if (ownUpdate.readFailed) {
                    NoticeCard(stringResource(R.string.update_read_failed), NoticeTone.Warning)
                }
            }
        }

        PrimaryButton(text = stringResource(R.string.parent_add_device), onClick = onAddDevice)
        SecondaryButton(text = stringResource(R.string.dash_speed_panel), onClick = onOpenSpeedPanel)
        SecondaryButton(text = stringResource(R.string.dash_report), onClick = onOpenReport)
        SecondaryButton(text = stringResource(R.string.dash_summary), onClick = onOpenSummary)
        SecondaryButton(text = stringResource(R.string.settings_title), onClick = onOpenSettings)
        SecondaryButton(text = stringResource(R.string.account_title), onClick = onOpenAccount)
        SecondaryButton(text = stringResource(R.string.parent_lock), onClick = { viewModel.lock(); onLock() })
        Spacer(Modifier.height(8.dp))
    }
}


@Composable
private fun DeviceTile(
    card: ParentHomeViewModel.DeviceCard,
    onClick: () -> Unit,
    onFeatures: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(Brush.linearGradient(listOf(InkCardSmallTop, InkCardSmallBottom)))
            .border(1.dp, Hairline, MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(card.device.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(
                        R.string.dash_device_line,
                        card.device.deviceModel,
                        // "أندرويد 34" was the API level, which nobody recognises.
                        card.device.androidRelease.ifBlank {
                            card.device.androidVersion.toString()
                        },
                        if (card.todayMeasured) {
                            Size.format(card.todayBytes)
                        } else {
                            stringResource(R.string.report_not_measured)
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // A monitor that stopped checking is the failure nobody sees, so the
                // moment of the last check sits on the tile itself.
                Text(
                    text = if (card.device.lastCheckAt > 0L) {
                        stringResource(
                            if (card.device.onWifi) R.string.hub_last_check else R.string.hub_last_check_off_wifi,
                            Formatters.relative(card.device.lastCheckAt).asString(),
                        )
                    } else {
                        stringResource(R.string.hub_last_check_never)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(online = card.device.online)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (card.device.online) {
                        stringResource(R.string.parent_online)
                    } else if (card.device.lastSeenAt > 0L) {
                        stringResource(
                            R.string.parent_offline_since,
                            Formatters.relative(card.device.lastSeenAt).asString(),
                        )
                    } else {
                        // A phone that has never reported has no "since": relative(0) read
                        // as "آخر ظهور من 20700 يوم".
                        stringResource(R.string.detail_last_seen_never)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // A device the parent cut on purpose must never read as a device that is just
        // offline, so the cut gets its own mark, in red, above the buttons.
        if (card.cut) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(
                    text = stringResource(R.string.tile_cut),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        // Two labelled buttons: the row is still tappable, but nothing depends on
        // someone guessing that it is.
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = false,
                onClick = onClick,
                label = { Text(stringResource(R.string.tile_open)) },
            )
            FilterChip(
                selected = false,
                onClick = onFeatures,
                label = { Text(stringResource(R.string.tile_settings)) },
            )
        }
    }
}

