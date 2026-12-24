package com.tarek.tekanet.ui.join

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.tarek.tekanet.ui.components.SectionCard

@Composable
fun JoinFamilyScreen(
    onBack: () -> Unit,
    onJoined: () -> Unit,
    viewModel: JoinFamilyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val joinedFamilyName = state.joinedFamilyName
    LaunchedEffect(joinedFamilyName) {
        if (joinedFamilyName != null) onJoined()
    }

    ScreenScaffold(
        title = stringResource(R.string.join_title),
        subtitle = stringResource(R.string.join_subtitle),
        onBack = onBack,
    ) {
        if (!viewModel.backendConfigured) {
            NoticeCard(stringResource(R.string.common_offline_banner), NoticeTone.Warning)
        }
        if (state.blocked) {
            NoticeCard(stringResource(R.string.join_blocked), NoticeTone.Error)
        }

        OutlinedTextField(
            value = state.code,
            onValueChange = viewModel::onCodeChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.join_code_label)) },
            placeholder = { Text(stringResource(R.string.join_code_placeholder)) },
            singleLine = true,
            enabled = !state.blocked && !state.loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            textStyle = MaterialTheme.typography.headlineMedium.copy(
                textAlign = TextAlign.Center,
                letterSpacing = 6.sp,
                textDirection = TextDirection.Ltr,
            ),
            shape = MaterialTheme.shapes.medium,
        )

        // Whose family this code is, before he commits: a stranger's code and his own
        // phone's code used to look identical until after the tap.
        state.preview?.let { preview ->
            Text(
                text = if (preview.familyName.isBlank()) {
                    stringResource(R.string.join_preview_unknown)
                } else {
                    // A name typed on another phone is dropped into an Arabic sentence:
                    // isolated, or a Latin name reorders the words around it.
                    stringResource(
                        R.string.join_preview,
                        com.tarek.tekanet.core.Bidi.isolate(preview.familyName),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (preview.expired) {
                NoticeCard(stringResource(R.string.join_preview_expired), NoticeTone.Warning)
            }
            if (preview.used) {
                NoticeCard(stringResource(R.string.join_preview_used), NoticeTone.Warning)
            }
        }

        state.error?.let { error ->
            NoticeCard(text = error.asString(), tone = NoticeTone.Error)
        }

        PrimaryButton(
            text = stringResource(R.string.join_submit),
            onClick = viewModel::submit,
            enabled = viewModel.backendConfigured && !state.blocked,
            loading = state.loading,
        )

        SectionCard {
            Text(
                text = stringResource(R.string.join_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(8.dp))
    }
}
