package com.tarek.tekanet.ui.onboarding

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.ScreenScaffold

@Composable
fun OnboardingScreen(
    onCreateFamily: () -> Unit,
    onJoinFamily: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    // Creating a family from a phone that already belongs to one makes a second main
    // device with a family of its own: that is how his second space became one. The join
    // path is first, and creating is behind one confirmation that names the risk. It is
    // not a question about what this device is, and nothing is asked on join.
    var confirmingCreate by remember { mutableStateOf(false) }

    if (confirmingCreate) {
        AlertDialog(
            onDismissRequest = { confirmingCreate = false },
            title = { Text(stringResource(R.string.gate_create_confirm_title)) },
            text = { Text(stringResource(R.string.gate_create_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingCreate = false
                    onCreateFamily()
                }) { Text(stringResource(R.string.gate_create_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingCreate = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    ScreenScaffold(
        title = stringResource(R.string.gate_title),
        // Role-based, not ownership-based: a child's own phone must not be invited to
        // create a family.
        subtitle = stringResource(R.string.gate_subtitle),
    ) {
        if (!viewModel.backendConfigured) {
            NoticeCard(stringResource(R.string.common_offline_banner), NoticeTone.Warning)
        }

        ChoiceCard(
            title = stringResource(R.string.gate_join_title),
            hint = stringResource(R.string.gate_join_hint),
            onClick = onJoinFamily,
        )
        ChoiceCard(
            title = stringResource(R.string.gate_create_title),
            hint = stringResource(R.string.gate_create_hint),
            onClick = { confirmingCreate = true },
        )
        // The recovery path, on the first screen. It used to be reachable only through
        // "create a family", so a parent returning on a new phone had to invent a family
        // name and a code before they could sign in, and usually made a second family.
        ChoiceCard(
            title = stringResource(R.string.gate_signin_title),
            hint = stringResource(R.string.gate_signin_hint),
            onClick = onSignIn,
        )

        NoticeCard(stringResource(R.string.gate_child_note), NoticeTone.Info)
    }
}

@Composable
private fun ChoiceCard(
    title: String,
    hint: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}
