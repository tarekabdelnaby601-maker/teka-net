package com.tarek.tekanet.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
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
 * The parent's account step. Not skippable: a parent phone with no email is one clear-data
 * away from losing the family, and the whole point of this screen is that it does not.
 */
@Composable
fun AccountScreen(
    /** True when this phone already has a family: it goes home, not to pairing. */
    onDone: (hasFamily: Boolean, startFamily: Boolean) -> Unit,
    /** Present only when the gate sent the parent here: then there is a way past it. */
    onDefer: (() -> Unit)? = null,
    /** The self test, from the parent's own side. */
    onOpenSelfTest: (() -> Unit)? = null,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.done) {
        if (state.done) onDone(state.hasFamily, state.startFamily)
    }

    ScreenScaffold(
        title = stringResource(R.string.account_title),
        subtitle = stringResource(R.string.account_subtitle),
        onBack = null,
    ) {
        OutlinedTextField(
            value = state.email,
            onValueChange = viewModel::setEmail,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.account_email)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        OutlinedTextField(
            value = state.password,
            onValueChange = viewModel::setPassword,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.account_password)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Text(
            text = stringResource(R.string.account_password_hint, AccountViewModel.MIN_PASSWORD),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        state.error?.let { error ->
            NoticeCard(error.asString(), NoticeTone.Error)
        }
        if (state.resetSent) {
            NoticeCard(stringResource(R.string.account_reset_sent), NoticeTone.Info)
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // With a family already on this phone the account is added to the one it has,
            // so the family and every device under it stay his.
            // The primary action follows the account, not the phone: with no signed-in
            // account there is nothing to link, and link-account threw where sign-in works.
            PrimaryButton(
                text = stringResource(
                    when {
                        // After "no account with this address" the useful action is to make
                        // one: both buttons said sign in, so there was no way forward.
                        state.noSuchAccount -> R.string.account_create
                        !state.hasAccount -> R.string.account_sign_in
                        state.hasFamily -> R.string.account_link
                        else -> R.string.account_create
                    },
                ),
                // A plain lambda, not two callable references inside a conditional: the
                // Kotlin backend crashed on that shape (psi2ir, null callable reference).
                onClick = {
                    if (state.hasAccount || state.noSuchAccount) {
                        viewModel.createAccount()
                    } else {
                        viewModel.signIn()
                    }
                },
                enabled = state.canSubmit,
                loading = state.busy,
            )
            SecondaryButton(
                text = stringResource(R.string.account_sign_in),
                onClick = viewModel::signIn,
                enabled = state.canSubmit,
            )
            if (state.emailTaken) {
                Text(
                    text = stringResource(R.string.account_use_sign_in),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            SecondaryButton(
                text = stringResource(R.string.account_reset),
                onClick = viewModel::sendReset,
                enabled = !state.busy,
            )
            if (state.hasFamily) {
                // What gets them back into the family, so it is visible, not implied.
                Text(
                    text = stringResource(R.string.account_linked_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Only with an address to change: on an anonymous account it threw a
                // generic error at a parent who had done nothing wrong.
                if (state.emailLinked) {
                    SecondaryButton(
                        text = stringResource(R.string.account_change_email),
                        onClick = viewModel::changeEmail,
                        enabled = state.canSubmit,
                    )
                }
                if (state.emailChanged) {
                    NoticeCard(stringResource(R.string.account_email_changed), NoticeTone.Info)
                }
                if (state.emailUnverified) {
                    NoticeCard(stringResource(R.string.account_email_unverified), NoticeTone.Warning)
                    SecondaryButton(
                        text = stringResource(R.string.account_send_verification),
                        onClick = viewModel::sendVerification,
                        enabled = !state.busy,
                    )
                    if (state.verificationSent) {
                        NoticeCard(stringResource(R.string.account_verification_sent), NoticeTone.Info)
                    }
                }
            }
        }
        onOpenSelfTest?.let { open ->
            SecondaryButton(
                text = stringResource(R.string.self_test_entry),
                onClick = open,
                enabled = !state.busy,
            )
        }
        onDefer?.let { defer ->
            // Offered, not silent: a phone with no network cannot link an address, and a
            // hard gate left its own dashboard unreachable. It is asked again next launch.
            TextButton(onClick = defer, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.account_defer))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
