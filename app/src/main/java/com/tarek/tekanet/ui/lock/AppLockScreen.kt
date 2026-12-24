package com.tarek.tekanet.ui.lock

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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

/**
 * The app's own lock: the first and only thing on screen until it is opened.
 *
 * Drawn before the graph, the update gate and the gate screen, so nothing behind it can be
 * seen, tapped or read from the recents thumbnail before the password is in.
 */
@Composable
fun AppLockScreen(
    onUnlocked: () -> Unit,
    viewModel: AppLockViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.unlocked) {
        onUnlocked()
        return
    }

    ScreenScaffold(
        title = stringResource(R.string.app_lock_title),
        subtitle = stringResource(R.string.app_lock_subtitle),
    ) {
        if (!state.recovering) {
            OutlinedTextField(
                value = state.password,
                onValueChange = viewModel::onPasswordChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.app_lock_password)) },
                singleLine = true,
                enabled = !state.checking,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    textAlign = TextAlign.Center,
                    letterSpacing = 6.sp,
                    textDirection = TextDirection.Ltr,
                ),
                shape = MaterialTheme.shapes.medium,
            )
            state.error?.let { error -> NoticeCard(error.asString(), NoticeTone.Error) }
            PrimaryButton(
                text = stringResource(R.string.app_lock_open),
                onClick = viewModel::submit,
                enabled = state.password.isNotBlank(),
                loading = state.checking,
            )
            // The way back, named on the screen itself: with an address it goes through it,
            // and without one there is no way back - which the card that turned this on
            // said before it was switched on.
            if (state.email.isNullOrBlank()) {
                NoticeCard(stringResource(R.string.app_lock_no_way_back), NoticeTone.Warning)
            } else {
                SecondaryButton(
                    text = stringResource(R.string.app_lock_forgot),
                    onClick = viewModel::startRecovery,
                    enabled = !state.checking,
                )
            }
        } else {
            Text(
                text = stringResource(R.string.app_lock_recovery_body, state.email.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = state.accountPassword,
                onValueChange = viewModel::onAccountPasswordChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.account_password)) },
                singleLine = true,
                enabled = !state.checking,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
            )
            state.error?.let { error -> NoticeCard(error.asString(), NoticeTone.Error) }
            PrimaryButton(
                text = stringResource(R.string.app_lock_recovery_open),
                onClick = viewModel::recover,
                enabled = state.accountPassword.length >= AppLockViewModel.MIN_PASSWORD,
                loading = state.checking,
            )
            NoticeCard(stringResource(R.string.app_lock_recovery_note), NoticeTone.Info)
        }
        Spacer(Modifier.height(8.dp))
    }
}
