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
    viewModel: AppLockViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // No "unlocked" branch here: this view model is held by the activity, so its own flag
    // stayed true across a lock and the screen then drew nothing at all - a coloured empty
    // page after unlocking and coming back. The caller decides, from AppLockState.
    AppLockContent(
        state = state,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::submit,
        onStartRecovery = viewModel::startRecovery,
        onSendRecoveryLink = viewModel::sendRecoveryLink,
        onPastedLinkChange = viewModel::onPastedLinkChange,
        onUsePastedLink = viewModel::usePastedLink,
    )
}

/**
 * The lock's body, drawn from a state rather than from a view model.
 *
 * Split out so the screen can be rendered and read without a phone, a Hilt graph or a
 * password: the layout is the part that has to be looked at.
 */
@Composable
fun AppLockContent(
    state: AppLockViewModel.UiState,
    onPasswordChange: (String) -> Unit = {},
    onSubmit: () -> Unit = {},
    onStartRecovery: () -> Unit = {},
    onSendRecoveryLink: () -> Unit = {},
    onPastedLinkChange: (String) -> Unit = {},
    onUsePastedLink: () -> Unit = {},
) {
    ScreenScaffold(
        title = stringResource(R.string.app_lock_title),
        subtitle = stringResource(R.string.app_lock_subtitle),
    ) {
        if (!state.recovering) {
            OutlinedTextField(
                value = state.password,
                onValueChange = onPasswordChange,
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
                onClick = onSubmit,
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
                    onClick = onStartRecovery,
                    enabled = !state.checking,
                )
            }
        } else {
            Text(
                text = stringResource(R.string.app_lock_recovery_body, state.email.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.error?.let { error -> NoticeCard(error.asString(), NoticeTone.Error) }
            PrimaryButton(
                text = stringResource(R.string.app_lock_recovery_send),
                onClick = onSendRecoveryLink,
                enabled = state.canSendLinks && !state.recoverySent,
                loading = state.checking,
            )
            if (state.recoverySent) {
                NoticeCard(stringResource(R.string.app_lock_recovery_sent), NoticeTone.Info)
                // Only once a mail is actually on its way: before that there is no link to
                // paste, and a box that does nothing is worse than no box. Android 12 opens
                // an unverified https link in the browser, so the app never sees the code;
                // pasting it here is the way back that needs no console change.
                NoticeCard(stringResource(R.string.app_lock_recovery_note), NoticeTone.Info)
                OutlinedTextField(
                    value = state.pastedLink,
                    onValueChange = onPastedLinkChange,
                    label = { Text(stringResource(R.string.app_lock_link_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.checking,
                )
                PrimaryButton(
                    text = stringResource(R.string.app_lock_link_use),
                    onClick = onUsePastedLink,
                    enabled = state.pastedLink.isNotBlank() && !state.checking,
                    loading = state.checking,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
