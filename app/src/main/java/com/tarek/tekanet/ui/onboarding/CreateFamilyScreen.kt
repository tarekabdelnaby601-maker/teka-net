package com.tarek.tekanet.ui.onboarding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold

@Composable
fun CreateFamilyScreen(
    onBack: () -> Unit,
    onCreated: () -> Unit,
    viewModel: CreateFamilyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.createdFamilyName) {
        if (state.createdFamilyName != null) onCreated()
    }

    ScreenScaffold(
        title = stringResource(R.string.create_title),
        subtitle = stringResource(R.string.create_subtitle),
        onBack = onBack,
    ) {
        if (!viewModel.backendConfigured) {
            NoticeCard(stringResource(R.string.common_offline_banner), NoticeTone.Warning)
        }
        if (state.blocked) {
            NoticeCard(stringResource(R.string.create_blocked), NoticeTone.Error)
        }

        OutlinedTextField(
            value = state.familyName,
            onValueChange = viewModel::onFamilyNameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.create_family_name)) },
            placeholder = { Text(stringResource(R.string.create_family_name_placeholder)) },
            singleLine = true,
            enabled = !state.blocked && !state.loading,
            shape = MaterialTheme.shapes.medium,
        )

        OutlinedTextField(
            value = state.deviceLabel,
            onValueChange = viewModel::onDeviceLabelChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.create_device_name)) },
            singleLine = true,
            enabled = !state.blocked && !state.loading,
            shape = MaterialTheme.shapes.medium,
        )

        OutlinedTextField(
            value = state.pin,
            onValueChange = viewModel::onPinChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.create_pin_optional)) },
            supportingText = { Text(stringResource(R.string.create_pin_hint)) },
            singleLine = true,
            enabled = !state.blocked && !state.loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            shape = MaterialTheme.shapes.medium,
        )

        OutlinedTextField(
            value = state.pinConfirm,
            onValueChange = viewModel::onPinConfirmChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.create_pin_confirm_optional)) },
            singleLine = true,
            enabled = !state.blocked && !state.loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            shape = MaterialTheme.shapes.medium,
        )

        state.error?.let { error ->
            NoticeCard(text = error.asString(), tone = NoticeTone.Error)
        }

        PrimaryButton(
            text = stringResource(R.string.create_submit),
            onClick = viewModel::submit,
            enabled = viewModel.backendConfigured && !state.blocked,
            loading = state.loading,
        )

        Text(
            text = stringResource(R.string.create_pin_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
