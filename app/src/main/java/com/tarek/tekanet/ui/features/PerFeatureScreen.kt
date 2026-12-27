package com.tarek.tekanet.ui.features

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.features.FeatureId
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StuckNotice
import com.tarek.tekanet.ui.components.SwitchRow

/**
 * Ten switches, one per area, all on until one is turned off.
 *
 * Nothing here is a preference that only changes a label: every switch is read by the
 * tunnel, the check and the screens from the same document, so switching an area off
 * really stops it doing anything.
 */
@Composable
fun PerFeatureScreen(
    onBack: () -> Unit,
    viewModel: PerFeatureViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ScreenScaffold(
        title = stringResource(R.string.features_switches_title),
        subtitle = stringResource(R.string.features_switches_subtitle),
        onBack = onBack,
    ) {
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }

        if (state.notAllowed) {
            NoticeCard(stringResource(R.string.features_switches_not_allowed), NoticeTone.Warning)
            Spacer(Modifier.height(8.dp))
            return@ScreenScaffold
        }

        SectionCard(title = stringResource(R.string.features_switches_card)) {
            state.switches.forEach { switch ->
                SwitchRow(
                    title = featureLabel(switch.id),
                    checked = switch.on,
                    enabled = state.loaded && !state.saving,
                    onCheckedChange = { on -> viewModel.set(switch.id, on) },
                )
            }
            Text(
                text = if (state.switches.all { it.on }) {
                    stringResource(R.string.features_switches_all_on)
                } else {
                    stringResource(R.string.features_switches_off_count, state.switches.count { !it.on })
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!state.loaded) {
            StuckNotice(loading = state.loading, onRetry = viewModel::load)
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** What each area is called, in his words rather than the wire name. */
@Composable
private fun featureLabel(id: FeatureId): String = stringResource(
    when (id) {
        FeatureId.MONITORING -> R.string.feature_monitoring
        FeatureId.BLOCKING -> R.string.feature_blocking
        FeatureId.APP_CAP -> R.string.feature_app_cap
        FeatureId.QUOTA -> R.string.feature_quota
        FeatureId.FOREGROUND_ONLY -> R.string.feature_foreground_only
        FeatureId.WHITELIST -> R.string.feature_whitelist
        FeatureId.ALERTS -> R.string.feature_alerts
        FeatureId.USAGE_SYNC -> R.string.feature_usage_sync
        FeatureId.FORCED_UPDATE -> R.string.feature_forced_update
        FeatureId.WIDGET -> R.string.feature_widget
    },
)
