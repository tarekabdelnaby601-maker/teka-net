package com.tarek.tekanet.ui.parent

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton

@Composable
fun ParentLockScreen(
    onUnlocked: () -> Unit,
    viewModel: ParentLockViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmForgot by remember { mutableStateOf(false) }

    LaunchedEffect(state.unlocked) {
        if (state.unlocked) onUnlocked()
    }

    if (state.needsCode) {
        // No code on this phone yet: it is set here, before the dashboard opens.
        ScreenScaffold(
            title = stringResource(R.string.lock_set_title),
            subtitle = stringResource(R.string.lock_set_body),
        ) {
            if (state.familyName.isNotBlank()) {
                Text(
                    text = stringResource(R.string.parent_family, state.familyName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = state.pin,
                onValueChange = viewModel::onPinChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.create_pin)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    textAlign = TextAlign.Center,
                    letterSpacing = 8.sp,
                    textDirection = TextDirection.Ltr,
                ),
                shape = MaterialTheme.shapes.medium,
            )
            OutlinedTextField(
                value = state.pinConfirm,
                onValueChange = viewModel::onPinConfirmChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.create_pin_confirm)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    textAlign = TextAlign.Center,
                    letterSpacing = 8.sp,
                    textDirection = TextDirection.Ltr,
                ),
                shape = MaterialTheme.shapes.medium,
            )
            state.error?.let { error -> NoticeCard(text = error.asString(), tone = NoticeTone.Error) }
            PrimaryButton(
                text = stringResource(R.string.lock_set_save),
                onClick = viewModel::saveCode,
                enabled = state.pin.isNotBlank() && state.pinConfirm.isNotBlank(),
                loading = state.checking,
            )
        }
        return
    }

    ScreenScaffold(
        title = stringResource(R.string.lock_title),
        subtitle = stringResource(R.string.lock_subtitle),
    ) {
        if (state.familyName.isNotBlank()) {
            Text(
                text = stringResource(R.string.parent_family, state.familyName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedTextField(
            value = state.pin,
            onValueChange = viewModel::onPinChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.create_pin)) },
            singleLine = true,
            enabled = state.lockedOutSeconds == 0 && !state.checking,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            textStyle = MaterialTheme.typography.headlineSmall.copy(
                textAlign = TextAlign.Center,
                letterSpacing = 8.sp,
                textDirection = TextDirection.Ltr,
            ),
            shape = MaterialTheme.shapes.medium,
        )

        state.error?.let { error ->
            NoticeCard(text = error.asString(), tone = NoticeTone.Error)
        }

        PrimaryButton(
            text = stringResource(R.string.lock_unlock),
            onClick = viewModel::submit,
            enabled = state.lockedOutSeconds == 0 && state.pin.isNotBlank(),
            loading = state.checking,
        )

        // Recovery goes through the phone's own lock, not through this app: the code here
        // is a curtain, and the thing a child holding the phone does not have is the
        // parent's fingerprint or device PIN.
        val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
        // Built on each tap, not remembered: with the phone locked at first composition the
        // answer was cached as null, and the dialog's own "set a lock and come back" then
        // did nothing when he came back.
        fun deviceCheck(): android.content.Intent? {
            // Only when the phone really has a lock: createConfirmDeviceCredentialIntent
            // returning null was the only check, and a phone with no lock opened the
            // dashboard for whoever was holding it.
            if (keyguard?.isDeviceSecure != true) return null
            return runCatching {
                keyguard.createConfirmDeviceCredentialIntent(
                    context.getString(R.string.lock_forgot_title),
                    context.getString(R.string.lock_forgot_body),
                )
            }.getOrNull()
        }
        val deviceCheckLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                viewModel.clearPinAfterDeviceCheck()
            }
        }
        SecondaryButton(
            text = stringResource(R.string.lock_forgot),
            onClick = {
                val check = deviceCheck()
                if (check != null) {
                    deviceCheckLauncher.launch(check)
                } else {
                    confirmForgot = true
                }
            },
        )
        Spacer(Modifier.height(8.dp))
    }

    if (confirmForgot) {
        AlertDialog(
            onDismissRequest = { confirmForgot = false },
            title = { Text(stringResource(R.string.lock_forgot_title)) },
            // The button only closes this. It used to be labelled as if it cleared the
            // code and opened the app, on the one screen where that is not true.
            text = { Text(stringResource(R.string.lock_forgot_no_device_lock)) },
            // One button, and it only closes this. It used to be labelled as if it would
            // clear the code and open the app, on the one phone where that is impossible.
            confirmButton = {
                TextButton(onClick = { confirmForgot = false }) {
                    // Its own wording: the only thing this does is close the dialog.
                    Text(stringResource(R.string.lock_forgot_close))
                }
            },
        )
    }
}
