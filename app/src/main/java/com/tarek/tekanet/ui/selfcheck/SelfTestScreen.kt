package com.tarek.tekanet.ui.selfcheck

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.tarek.tekanet.domain.selfcheck.SelfCheckGroup
import com.tarek.tekanet.domain.selfcheck.SelfCheckRow
import com.tarek.tekanet.domain.selfcheck.SelfCheckState
import com.tarek.tekanet.domain.selfcheck.SettingRow
import com.tarek.tekanet.domain.selfcheck.SettingTarget
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.components.SectionCard

/**
 * The diagnostics, as a board: one card per section, each line a state and its value.
 *
 * It used to be one column of thirteen lines with the build facts on top, which is a log.
 * Here every section is its own card, the general settings card lists every setting and
 * what it is set to, and the copy button still hands him the whole thing in one paste -
 * grouped by the same sections, not as one flat list.
 */
@Composable
fun SelfTestScreen(
    onBack: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    onOpenAccount: (() -> Unit)? = null,
    onOpenFeatures: (() -> Unit)? = null,
    viewModel: SelfTestViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val report by viewModel.report.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val liveSteps by viewModel.liveSteps.collectAsStateWithLifecycle()
    val liveReport by viewModel.liveReport.collectAsStateWithLifecycle()
    val liveRunning by viewModel.liveRunning.collectAsStateWithLifecycle()
    val guided by viewModel.guided.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    ScreenScaffold(
        title = stringResource(R.string.self_test_title),
        subtitle = stringResource(R.string.self_test_subtitle),
        onBack = onBack,
    ) {
        com.tarek.tekanet.ui.components.CounterHero(
            listOf(
                androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_passed) to "${rows.count { it.state == com.tarek.tekanet.domain.selfcheck.SelfCheckState.PASSED }}",
                androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_failed) to "${rows.count { it.state == com.tarek.tekanet.domain.selfcheck.SelfCheckState.FAILED }}",
                androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_skipped) to "${rows.count { it.state == com.tarek.tekanet.domain.selfcheck.SelfCheckState.SKIPPED }}",
            ),
        )
        PrimaryButton(
            text = stringResource(
                if (running) R.string.self_test_running else R.string.self_test_run,
            ),
            onClick = { viewModel.run() },
            enabled = !running,
        )

        // ---- one card per section, before and after a run
        if (rows.isEmpty()) {
            SectionCard(title = stringResource(R.string.self_test_panels)) {
                Text(
                    text = stringResource(R.string.self_test_not_run),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            SelfCheckGroup.entries.forEach { group ->
                val groupRows = rows.filter { it.group == group }
                if (groupRows.isEmpty()) return@forEach
                SectionCard(title = stringResource(group.titleRes)) {
                    groupRows.forEach { row -> SelfCheckLine(row) }
                    if (group == SelfCheckGroup.VERSION && facts.isNotEmpty()) {
                        facts.forEach { fact ->
                            Text(
                                text = fact,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // ---- every setting and its value, each row opening the place it is set
        SectionCard(title = stringResource(R.string.self_test_general_settings)) {
            if (settings.isEmpty()) {
                Text(
                    text = stringResource(R.string.self_test_not_run),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            settings.forEach { setting ->
                SettingLine(
                    setting = setting,
                    onOpenSettings = onOpenSettings,
                    onOpenAccount = onOpenAccount,
                    onOpenFeatures = onOpenFeatures,
                )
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
            SecondaryButton(
                text = stringResource(R.string.self_test_copy),
                onClick = { clipboard.setText(AnnotatedString(report.orEmpty())) },
            )
        }

        // ---- the guided run: it tells him what to open and waits for his word
        Spacer(Modifier.height(4.dp))
        SectionCard(title = stringResource(R.string.guided_title)) {
            val step = guided.current
            when {
                guided.steps.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.guided_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrimaryButton(
                        text = stringResource(R.string.guided_start),
                        onClick = viewModel::startGuided,
                    )
                }
                guided.finished -> {
                    guided.answers.forEach { answer ->
                        Text(text = answer, style = MaterialTheme.typography.bodySmall)
                    }
                    SecondaryButton(
                        text = stringResource(R.string.guided_close),
                        onClick = viewModel::guidedClose,
                    )
                }
                step != null -> {
                    Text(
                        text = stringResource(
                            R.string.guided_progress,
                            guided.index + 1,
                            guided.steps.size,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(text = step.title, style = MaterialTheme.typography.titleMedium)
                    Text(text = step.instruction, style = MaterialTheme.typography.bodyMedium)
                    guided.answers.forEach { answer ->
                        Text(
                            text = answer,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // The waiting panel: nothing is assumed while he is away, and the two
                    // answers are the only things that move the run on.
                    if (guided.waiting) {
                        NoticeCard(
                            text = stringResource(R.string.guided_waiting),
                            tone = NoticeTone.Info,
                        )
                        PrimaryButton(
                            text = stringResource(R.string.guided_done),
                            onClick = viewModel::guidedConfirm,
                        )
                        SecondaryButton(
                            text = stringResource(R.string.guided_skip),
                            onClick = viewModel::guidedSkip,
                        )
                    }
                }
            }
        }
        // Said before the button, not after: the run changes this phone's own settings for
        // a few minutes, and he has to know that before he taps it.
        Text(
            text = stringResource(R.string.self_test_live_notice),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SecondaryButton(
            text = stringResource(
                if (liveRunning) R.string.self_test_live_stop else R.string.self_test_live_run,
            ),
            onClick = { if (liveRunning) viewModel.cancelLive() else viewModel.runLive() },
        )
        if (liveSteps.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.self_test_live_timeline)) {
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
                                com.tarek.tekanet.domain.selfcheck.LiveVerdict.NEEDS_CONFIRMATION,
                                com.tarek.tekanet.domain.selfcheck.LiveVerdict.NOT_APPLICABLE ->
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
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

/** One check: a dot, the name, and the value or reason under it. */
@Composable
private fun SelfCheckLine(row: SelfCheckRow) {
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

/** One setting: its name and value, and the tap that goes to where it is set. */
@Composable
private fun SettingLine(
    setting: SettingRow,
    onOpenSettings: (() -> Unit)?,
    onOpenAccount: (() -> Unit)?,
    onOpenFeatures: (() -> Unit)?,
) {
    val open: (() -> Unit)? = when (setting.target) {
        SettingTarget.SETTINGS -> onOpenSettings
        SettingTarget.ACCOUNT -> onOpenAccount
        SettingTarget.FEATURES -> onOpenFeatures
        null -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (open != null) Modifier.clickable(onClick = open) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = setting.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = setting.value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
