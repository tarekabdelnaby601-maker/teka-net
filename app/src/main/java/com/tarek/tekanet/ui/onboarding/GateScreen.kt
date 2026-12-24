package com.tarek.tekanet.ui.onboarding

import android.app.Activity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.LoadingScreen
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import kotlinx.coroutines.delay

@Composable
fun GateScreen(
    onResolved: (GateDestination) -> Unit,
    viewModel: GateViewModel = hiltViewModel(),
) {
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // If the stored session cannot be read, this screen used to sit here forever with no
    // message and no button, which looks exactly like an app where nothing works.
    var stuck by remember { mutableStateOf(false) }
    LaunchedEffect(destination) {
        if (destination != GateDestination.Loading) onResolved(destination)
    }
    LaunchedEffect(Unit) {
        delay(STUCK_AFTER_MILLIS)
        if (destination == GateDestination.Loading) stuck = true
    }

    if (!stuck) {
        LoadingScreen()
    } else {
        ScreenScaffold(title = stringResource(R.string.app_name)) {
            Text(
                text = stringResource(R.string.gate_stuck_title),
                style = MaterialTheme.typography.titleMedium,
            )
            NoticeCard(stringResource(R.string.gate_stuck_body), NoticeTone.Warning)
            PrimaryButton(
                text = stringResource(R.string.gate_stuck_retry),
                onClick = { (context as? Activity)?.recreate() },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

private const val STUCK_AFTER_MILLIS = 6_000L
