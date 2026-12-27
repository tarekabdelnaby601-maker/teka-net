package com.tarek.tekanet.ui.parent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.ProgressBar
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SecondaryButton
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.Space
import com.tarek.tekanet.ui.theme.TekText

/**
 * Publishing a build to the family, and installing it on this phone.
 *
 * Both used to sit in the home's flow; they are one destination now, because a parent
 * publishes a build once in a while and looks at the dashboard every day.
 */
@Composable
fun UpdateScreen(
    onBack: () -> Unit,
    viewModel: ParentHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ownUpdate by viewModel.updateState.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // The hold is cleared on resume, not here: this callback runs before onResume.
        if (uri != null) viewModel.publishUpdate(uri)
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.refreshOwnUpdatePermission()
        onPauseOrDispose { }
    }

    ScreenScaffold(
        title = stringResource(R.string.update_publish_title),
        subtitle = stringResource(R.string.index_update_meta),
        onBack = onBack,
    ) {
        com.tarek.tekanet.ui.components.CounterHero(
            listOf(
                androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_current) to com.tarek.tekanet.BuildConfig.VERSION_NAME,
                androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_new) to (ownUpdate.available?.versionName?.takeIf { it.isNotBlank() } ?: "—"),
            ),
        )
        Panel(palette = palette) {
            Text(
                text = stringResource(R.string.update_publish_body),
                style = TekText.body,
                color = palette.textSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                SecondaryButton(
                    text = stringResource(R.string.update_optional),
                    onClick = { viewModel.setForceUpdate(false) },
                    enabled = state.forceUpdate,
                )
                SecondaryButton(
                    text = stringResource(R.string.update_forced),
                    onClick = { viewModel.setForceUpdate(true) },
                    enabled = !state.forceUpdate,
                )
            }
            PrimaryButton(
                text = stringResource(R.string.update_publish_pick),
                onClick = {
                    viewModel.beginPick()
                    apkPicker.launch(arrayOf("application/vnd.android.package-archive"))
                },
                loading = state.publishingUpdate,
            )
            state.updateError?.let { NoticeCard(it.asString(), NoticeTone.Error) }
            if (state.updatePublished) {
                NoticeCard(stringResource(R.string.update_publish_done), NoticeTone.Info)
            }
        }

        ownUpdate.available?.let { build ->
            Panel(palette = palette) {
                Text(
                    text = stringResource(
                        R.string.update_available,
                        build.versionName.ifBlank { build.versionCode.toString() },
                    ),
                    style = TekText.body,
                    color = palette.textPrimary,
                )
                when {
                    ownUpdate.ready -> PrimaryButton(
                        text = stringResource(R.string.update_install),
                        onClick = { viewModel.installOwnUpdate() },
                    )
                    ownUpdate.downloading -> ProgressBar(fraction = ownUpdate.progress)
                    else -> PrimaryButton(
                        text = stringResource(R.string.update_download),
                        onClick = viewModel::downloadOwnUpdate,
                    )
                }
                if (ownUpdate.needsPermission) {
                    NoticeCard(stringResource(R.string.update_permission), NoticeTone.Warning)
                    SecondaryButton(
                        text = stringResource(R.string.update_open_settings),
                        onClick = viewModel::openOwnUpdateSettings,
                    )
                }
                if (ownUpdate.failed) {
                    NoticeCard(stringResource(R.string.update_failed), NoticeTone.Error)
                }
                if (ownUpdate.waitingForWifi) {
                    NoticeCard(stringResource(R.string.update_waiting_wifi), NoticeTone.Info)
                }
                if (ownUpdate.installFailed) {
                    NoticeCard(stringResource(R.string.update_install_failed), NoticeTone.Warning)
                }
                if (ownUpdate.readFailed) {
                    NoticeCard(stringResource(R.string.update_read_failed), NoticeTone.Warning)
                }
            }
        }
        Spacer(Modifier.height(Space.x2))
    }
}
