package com.tarek.tekanet.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.ui.components.KeyValueRow
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StatusDot

/**
 * The settings panel.
 *
 * Four cards, each one a decision about this phone and nothing about the family's
 * documents: the address that gets the family back, the role, the app's own lock, and the
 * way into the rest of the app's settings.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    /** Present once the per-feature switches screen exists. */
    onOpenFeatures: (() -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }
    var lockPassword by remember { mutableStateOf("") }
    var lockConfirm by remember { mutableStateOf("") }
    var lockError by remember { mutableStateOf<String?>(null) }

    // A reset wipes the role, so the whole app has to start again: the gate only runs at
    // launch, and a screen left on the dashboard would describe a phone that no longer
    // belongs to a family.
    LaunchedEffect(state.resetDone) {
        if (state.resetDone) {
            (context as? android.app.Activity)?.recreate()
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.settings_title),
        subtitle = state.familyName.takeIf { it.isNotBlank() },
        onBack = onBack,
    ) {
        com.tarek.tekanet.ui.components.CounterHero(
            listOf(
                androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_email) to
                    if (state.email.isNullOrBlank()) androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_not_linked) else androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_linked),
            ),
        )
        // ---- the address that gets the family back
        SectionCard(title = stringResource(R.string.settings_email_title)) {
            KeyValueRow(
                label = stringResource(R.string.settings_email_state),
                value = state.email?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.settings_email_unlinked),
            )
            if (state.linked) {
                NoticeCard(stringResource(R.string.settings_email_linked_note), NoticeTone.Info)
            } else {
                // His own sentence, before any uninstall: without an address the family is
                // gone with the app.
                NoticeCard(stringResource(R.string.settings_email_lost_warning), NoticeTone.Warning)
            }
            if (!state.linked) {
                Text(
                    text = stringResource(R.string.settings_email_link_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.emailDraft,
                    onValueChange = viewModel::setEmailDraft,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !state.busy,
                    label = { Text(stringResource(R.string.account_email)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                // A build with no Firebase config cannot send a link at all, and a button that
                // does nothing is worse than one that says why it is off.
                if (!state.canSendLinks) {
                    NoticeCard(stringResource(R.string.settings_email_no_firebase), NoticeTone.Warning)
                }
                PrimaryButton(
                    text = stringResource(
                        if (state.linked) R.string.settings_email_change else R.string.settings_email_link,
                    ),
                    onClick = viewModel::sendEmailLink,
                    enabled = state.canSendLinks && state.emailDraft.contains('@') && !state.busy,
                    loading = state.busy,
                )
                if (state.pendingAddress != null) {
                    var pasted by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = pasted,
                        onValueChange = { pasted = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.settings_email_paste)) },
                    )
                    SecondaryButton(
                        text = stringResource(R.string.settings_email_paste_go),
                        onClick = { viewModel.openPastedLink(pasted) },
                        enabled = pasted.startsWith("http"),
                    )
                }
            }
            state.emailNotice?.let { notice -> NoticeCard(notice.asString(), NoticeTone.Info) }
            state.pendingAddress?.let { address ->
                NoticeCard(
                    text = stringResource(R.string.settings_email_pending, address),
                    tone = NoticeTone.Info,
                )
                TextButton(onClick = viewModel::forgetPendingEmail) {
                    Text(stringResource(R.string.settings_email_pending_cancel))
                }
            }
        }

        if (state.isParent && com.tarek.tekanet.ui.lock.BiometricLock.supported) {
            SectionCard(title = stringResource(R.string.bio_title)) {
                var on by remember { mutableStateOf(com.tarek.tekanet.ui.lock.BiometricLock.enabled(context)) }
                val prompt = stringResource(R.string.bio_prompt)
                com.tarek.tekanet.ui.components.SwitchRow(
                    title = stringResource(R.string.bio_switch),
                    subtitle = stringResource(R.string.bio_hint),
                    checked = on,
                    onCheckedChange = { want ->
                        // Proven first, both ways: a phone with no lock cannot switch it on
                        // and shut itself out, and only the owner can switch it off.
                        com.tarek.tekanet.ui.lock.BiometricLock.prompt(context, prompt) {
                            com.tarek.tekanet.ui.lock.BiometricLock.passed = true
                            com.tarek.tekanet.ui.lock.BiometricLock.setEnabled(context, want)
                            on = want
                        }
                    },
                )
            }
        }

        // Only the main device names phones: a child must keep the name it was given.
        if (state.isParent) {
            // ---- this phone's own name
            SectionCard(title = stringResource(R.string.device_rename_title)) {
                Text(
                    text = stringResource(R.string.device_rename_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.deviceDraft,
                    onValueChange = viewModel::setDeviceDraft,
                    singleLine = true,
                    label = { Text(stringResource(R.string.device_rename_label)) },
                )
                PrimaryButton(
                    text = stringResource(R.string.device_rename_save),
                    onClick = viewModel::renameDevice,
                    enabled = state.deviceDraft.isNotBlank() && state.deviceDraft != state.deviceName,
                    loading = state.busy,
                )
                state.deviceNotice?.let { notice ->
                    Text(
                        text = notice.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ---- the app's own lock
        // ---- the role, and the way out of a wrong one
        com.tarek.tekanet.ui.components.ShareAppButton()

        SectionCard(title = stringResource(R.string.settings_role_title)) {
            KeyValueRow(
                label = stringResource(R.string.settings_role_label),
                value = stringResource(
                    if (state.isParent) R.string.settings_role_parent else R.string.settings_role_child,
                ),
            )
            Text(
                text = stringResource(R.string.settings_role_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SecondaryButton(
                text = stringResource(R.string.settings_role_reset),
                onClick = { confirmReset = true },
                enabled = !state.busy,
            )
        }

        Spacer(Modifier.height(8.dp))
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.settings_role_confirm_title)) },
            // Everything it clears, named: this is the one button on the phone that takes
            // the family off it.
            text = { Text(stringResource(R.string.settings_role_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        viewModel.resetRole()
                    },
                ) { Text(stringResource(R.string.settings_role_confirm_go)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
