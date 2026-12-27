package com.tarek.tekanet.ui.update

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.R
import com.tarek.tekanet.domain.AppUpdater
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ProgressBar
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton

/**
 * The forced update gate: a screen with no way past it but the update itself.
 *
 * It locks the UI only. The monitoring service, the VPN, the limits and the alert workers
 * are separate processes of the app and keep running while this is up, so a phone that
 * cannot update yet is still limited exactly as before. Back is swallowed here, and the
 * screen is drawn above the navigation graph, so a notification deep link cannot skip it.
 */
@Composable
fun ForcedUpdateScreen(
    state: AppUpdater.State,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenSettings: () -> Unit,
    onEscape: () -> Unit,
) {
    BackHandler(enabled = true) { }

    // The escape hatch for a stuck device: long-press the version line to see the two
    // numbers, so he can tell us what the phone reports.
    var revealed by remember { mutableStateOf(false) }
    // And a way out for a download that hangs. It is not a timer that opens the gate: a
    // plain sixty-second delay drew the escape on every gated phone even when nothing had
    // gone wrong, which made a forced publish a sixty-second wait. The escape needs the
    // download to have stopped moving for a minute.
    // Reset when a download begins, not only at composition: initialised once, sitting on
    // the gate for two minutes then tapping download made a stall out of nothing.
    var lastMovedAt by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(state.downloading, state.downloadedBytes) {
        lastMovedAt = android.os.SystemClock.elapsedRealtime()
    }
    var tick by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(state.downloading, state.waitingForWifi) {
        val running = state.downloading || state.waitingForWifi
        while (running) {
            delay(5_000)
            tick = android.os.SystemClock.elapsedRealtime()
        }
    }

    ScreenScaffold(title = stringResource(R.string.gate_update_title)) {
        com.tarek.tekanet.ui.components.HeroHeader(stringResource(R.string.gate_update_title))
        Text(
            text = stringResource(R.string.gate_update_body),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (revealed) {
                stringResource(R.string.gate_update_codes, BuildConfig.VERSION_CODE, state.minVersionCode)
            } else {
                stringResource(
                    R.string.gate_update_version,
                    state.available?.versionName.orEmpty(),
                )
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.pointerInput(Unit) {
                detectTapGestures(onLongPress = { revealed = true })
            },
        )

        Spacer(Modifier.height(16.dp))
        when {
            state.ready -> PrimaryButton(
                text = stringResource(R.string.update_install),
                onClick = onInstall,
            )
            state.downloading -> ProgressBar(fraction = state.progress)
            else -> PrimaryButton(
                text = stringResource(R.string.update_download),
                onClick = onDownload,
            )
        }

        if (state.needsPermission) {
            NoticeCard(stringResource(R.string.update_permission), NoticeTone.Warning)
            SecondaryButton(
                text = stringResource(R.string.update_open_settings),
                onClick = onOpenSettings,
            )
        }
        if (state.failed) {
            NoticeCard(stringResource(R.string.update_failed), NoticeTone.Error)
        }
        if (state.waitingForWifi) {
            NoticeCard(stringResource(R.string.update_waiting_wifi), NoticeTone.Info)
        }
        if (state.installFailed) {
            NoticeCard(stringResource(R.string.update_install_failed), NoticeTone.Warning)
        }
        // Only after a real attempt failed: a phone that cannot get the build, or whose
        // installer never completed, must not be stuck outside its own app. The gate is
        // back on the next launch. A minute of waiting alone is not a failure: a gate that
        // opened itself after 60 seconds was not a gate at all.
        // A refusal to spend mobile data is not a failure, and the escape on that tap let a
        // forced update be skipped in two taps.
        // A download in progress is not a failure: with state.downloading in this
        // condition, waiting a minute and then tapping Download put the escape beside the
        // progress bar.
        // Elapsed time, not state.available: that field is non-null in every state this
        // comment covers, so a stalled download (there is no timeout in the download at all)
        // left a bar that never moved and no way out. The escape appears after a real
        // attempt has had time to fail, and never while a download is simply running.
        // A stall is a download that has run a minute without a byte more. Nothing else
        // opens this button: not elapsed time alone, not a download that is simply slow.
        val stalled = state.downloading && tick - lastMovedAt > STALL_AFTER_MILLIS
        val stuck = state.failed || state.installFailed
        // A phone whose only connection is metered can never download this build: waiting
        // for Wi-Fi for ever left it outside its own app.
        val meteredTooLong = state.waitingForWifi && tick - lastMovedAt > STALL_AFTER_MILLIS
        if (stuck || stalled || meteredTooLong) {
            SecondaryButton(
                text = stringResource(R.string.gate_update_escape),
                onClick = onEscape,
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.gate_update_keeps_running),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A download that moves nothing for this long is a hang, and the way out opens. */
private const val STALL_AFTER_MILLIS = 60_000L
