package com.tarek.tekanet.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tarek.tekanet.R
import kotlinx.coroutines.delay

/**
 * A way out of a screen that never finishes loading.
 *
 * Nothing in this app may sit on a spinner forever with no message: after a few seconds
 * this says what is happening and offers a retry, so a slow or refused read can never look
 * like an app where nothing works.
 */
@Composable
fun StuckNotice(
    loading: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var stuck by remember { mutableStateOf(false) }

    LaunchedEffect(loading) {
        stuck = false
        if (loading) {
            delay(STUCK_AFTER_MILLIS)
            stuck = true
        }
    }

    if (stuck) {
        NoticeCard(stringResource(R.string.stuck_body), NoticeTone.Warning, modifier)
        SecondaryButton(text = stringResource(R.string.stuck_retry), onClick = onRetry)
    }
}

private const val STUCK_AFTER_MILLIS = 6_000L
