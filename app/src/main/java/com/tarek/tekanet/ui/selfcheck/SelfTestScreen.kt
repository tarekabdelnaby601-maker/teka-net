package com.tarek.tekanet.ui.selfcheck

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.domain.selfcheck.SelfCheckState
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard

/**
 * The self test: one button, a row per part, green or red, and one message to send.
 *
 * Written for someone who cannot run a manual test, so the whole result is one tap away
 * from the clipboard and the summary names the first thing that failed.
 */
@Composable
fun SelfTestScreen(
    onBack: () -> Unit,
    viewModel: SelfTestViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val report by viewModel.report.collectAsStateWithLifecycle()
    val liveSteps by viewModel.liveSteps.collectAsStateWithLifecycle()
    val liveReport by viewModel.liveReport.collectAsStateWithLifecycle()
    val liveRunning by viewModel.liveRunning.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    ScreenScaffold(
        title = stringResource(R.string.self_test_title),
        subtitle = stringResource(R.string.self_test_subtitle),
        onBack = onBack,
    ) {
        PrimaryButton(
            text = stringResource(
                if (running) R.string.self_test_running else R.string.self_test_run,
            ),
            onClick = { viewModel.run() },
            enabled = !running,
        )

        if (facts.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.self_test_facts)) {
                facts.forEach { fact ->
                    Text(
                        text = fact,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .then(
                            Modifier.background(
                                when (row.state) {
                                    SelfCheckState.PASSED -> Color(0xFF2E7D32)
                                    SelfCheckState.FAILED -> MaterialTheme.colorScheme.error
                                    SelfCheckState.SKIPPED -> MaterialTheme.colorScheme.outline
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                        ),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(text = row.title, style = MaterialTheme.typography.bodyMedium)
                    if (row.detail.isNotBlank()) {
                        Text(
                            text = row.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (row.state == SelfCheckState.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }

        if (report != null) {
            val passed = rows.count { it.state == SelfCheckState.PASSED }
            val failed = rows.count { it.state == SelfCheckState.FAILED }
            val first = rows.firstOrNull { it.state == SelfCheckState.FAILED }
            Text(
                text = if (first == null) {
                    stringResource(R.string.self_test_all_passed, passed)
                } else {
                    stringResource(R.string.self_test_summary, passed, failed, first.title)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (first == null) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = stringResource(R.string.self_test_copy),
                onClick = { clipboard.setText(AnnotatedString(report.orEmpty())) },
            )
        }
        Spacer(Modifier.height(16.dp))
        // Said before the button, not after: the run changes this phone's own settings for
        // a few minutes, and he has to know that before he taps it.
        Text(
            text = stringResource(R.string.self_test_live_notice),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // The live run: it changes this phone's own settings and puts them back, so it is
        // offered separately from the read-only checks above.
        SecondaryButton(
            text = stringResource(
                if (liveRunning) R.string.self_test_live_stop else R.string.self_test_live_run,
            ),
            onClick = { if (liveRunning) viewModel.cancelLive() else viewModel.runLive() },
        )
        liveSteps.forEach { step ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "${step.at} - ${step.title}",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = "${step.requested} ← ${step.reported}",
                    style = MaterialTheme.typography.labelSmall,
                    color = when (step.verdict) {
                        com.tarek.tekanet.domain.selfcheck.LiveVerdict.FAILED ->
                            MaterialTheme.colorScheme.error
                        com.tarek.tekanet.domain.selfcheck.LiveVerdict.NEEDS_CONFIRMATION ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
        if (liveReport != null) {
            SecondaryButton(
                text = stringResource(R.string.self_test_live_copy),
                onClick = { clipboard.setText(AnnotatedString(liveReport.orEmpty())) },
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}
