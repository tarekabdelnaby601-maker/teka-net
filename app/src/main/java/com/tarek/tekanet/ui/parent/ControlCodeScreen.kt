package com.tarek.tekanet.ui.parent

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.Space
import com.tarek.tekanet.ui.theme.TekText

/**
 * The control code, on its own screen: the one thing a parent changes when they want a
 * code only they know, and the way back after clearing a forgotten one.
 */
@Composable
fun ControlCodeScreen(
    onBack: () -> Unit,
    viewModel: ParentHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalPalette.current

    ScreenScaffold(
        title = stringResource(R.string.pin_card_title),
        subtitle = stringResource(R.string.index_code_meta),
        onBack = onBack,
    ) {
        Panel(palette = palette) {
            Text(
                text = stringResource(R.string.pin_card_body),
                style = TekText.body,
                color = palette.textSecondary,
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
        Spacer(Modifier.height(Space.x2))
    }
}
