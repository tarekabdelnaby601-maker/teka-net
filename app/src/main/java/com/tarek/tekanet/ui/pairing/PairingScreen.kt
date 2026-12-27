package com.tarek.tekanet.ui.pairing

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tarek.tekanet.R
import com.tarek.tekanet.core.Bidi
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.core.QrEncoder
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.ui.components.CodeDisplay
import com.tarek.tekanet.ui.components.DeviceRowItem
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.model.toRow
import kotlinx.coroutines.delay

@Composable
fun PairingScreen(
    onDone: () -> Unit,
    onStartFamily: () -> Unit = {},
    viewModel: PairingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Isolated so the Latin name cannot reorder the Arabic sentence it lands in.
    val appName = stringResource(R.string.app_name)
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    val code = state.code
    // The trusted clock, not the phone's: the server decides when the code dies, and a
    // moved phone showed a live code as expired or the reverse.
    var now by remember(code?.code) {
        mutableLongStateOf(com.tarek.tekanet.core.TrustedClock.now())
    }
    LaunchedEffect(code?.code) {
        while (true) {
            now = com.tarek.tekanet.core.TrustedClock.now()
            delay(1_000)
        }
    }
    val remaining = if (code != null) (code.expiresAtMillis - now).coerceAtLeast(0L) else 0L
    val isExpired = code != null && remaining <= 0L

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.pairing_title),
        subtitle = stringResource(R.string.pairing_subtitle),
    ) {
        com.tarek.tekanet.ui.components.HeroHeader(stringResource(R.string.pairing_title))
        if (state.loading && code == null) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.pairing_generating),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (code != null && !isExpired) {
            CodeDisplay(code = code.code)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.pairing_remaining, Formatters.countdown(remaining)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                // Encoded off the main thread: building the matrix is real work, and
                // doing it during composition dropped frames on the pairing screen.
                val qr by produceState<android.graphics.Bitmap?>(initialValue = null, code.code) {
                    value = withContext(Dispatchers.Default) {
                        QrEncoder.encode(QrEncoder.pairingUri(code.code))
                    }
                }
                val bitmap = qr
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(230.dp)
                            .background(Color.White, MaterialTheme.shapes.medium)
                            .padding(10.dp),
                    )
                } else {
                    // The shape of the code that is coming, not a spinner.
                    Box(
                        modifier = Modifier
                            .size(230.dp)
                            .background(Color.White, MaterialTheme.shapes.medium)
                            .padding(10.dp),
                    )
                }
            }

            Text(
                text = stringResource(R.string.pairing_qr_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SecondaryButton(
                    text = if (copied) {
                        stringResource(R.string.pairing_copied)
                    } else {
                        stringResource(R.string.pairing_copy)
                    },
                    onClick = {
                        clipboard.setText(AnnotatedString(code.code))
                        copied = true
                    },
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(
                    text = stringResource(R.string.pairing_share),
                    onClick = {
                        val text = context.getString(
                            R.string.pairing_share_text,
                            Bidi.isolate(state.familyName),
                            Bidi.isolate(appName),
                            code.code,
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(
                            Intent.createChooser(intent, context.getString(R.string.pairing_share_chooser)),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (isExpired) {
            NoticeCard(
                text = stringResource(R.string.pairing_expired) + "\n" + stringResource(R.string.pairing_expired_hint),
                tone = NoticeTone.Warning,
            )
        }

        if (state.noBackend) {
            // The honest sentence: this is the build, not the phone, and nothing on this
            // screen can change it.
            NoticeCard(
                text = stringResource(R.string.pairing_no_backend),
                tone = NoticeTone.Error,
            )
        }
        state.error?.let { error ->
            NoticeCard(text = error.asString(), tone = NoticeTone.Error)
        }

        SectionCard(title = stringResource(R.string.pairing_devices_title)) {
            if (state.devices.isEmpty()) {
                Text(
                    text = stringResource(R.string.pairing_devices_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.devices.forEachIndexed { index, device ->
                    DeviceRowItem(
                        row = device.toRow(),
                        showDivider = index != state.devices.lastIndex,
                    )
                }
            }
        }

        SecondaryButton(
            text = stringResource(R.string.pairing_new_code),
            onClick = viewModel::generateCode,
            enabled = !state.loading,
        )

        Text(
            text = stringResource(R.string.pairing_single_use_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(4.dp))

        // A phone with no parent session can never produce a code from here, so the error
        // card above is not the only thing it sees.
        if (state.notParent) {
            SecondaryButton(
                text = stringResource(R.string.pairing_start_family),
                onClick = onStartFamily,
            )
        }

        PrimaryButton(
            text = stringResource(R.string.pairing_done),
            onClick = onDone,
        )

        Spacer(Modifier.height(8.dp))
    }
}
