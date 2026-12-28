package com.tarek.tekanet.ui.child

import com.tarek.tekanet.ui.components.DividerLine
import androidx.compose.foundation.layout.Box
import com.tarek.tekanet.ui.components.SwitchRow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.filled.Apps
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.ListRow
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Space

/**
 * The child's settings: only what this phone may change on its own.
 *
 * The parent's settings panel stays behind the control code; this page is the three
 * things a child can act on - the permissions the phone asked for, the app's own test,
 * and which build is installed.
 */
@Composable
fun ChildSettingsScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSelfTest: () -> Unit,
    onOpenApps: () -> Unit,
    versionName: String,
    onHome: () -> Unit = onBack,
    viewModel: ChildHomeViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val speedTest by viewModel.speedTest.collectAsStateWithLifecycle()
    ScreenScaffold(
        title = stringResource(R.string.child_bar_settings),
        onBack = onBack,
        bottomBar = { ChildBar(selected = 2, onHome = onHome, onApps = onOpenApps, onSettings = {}) },
    ) {
        Panel(palette = LocalPalette.current) {
            Box(Modifier.clickable(onClick = onOpenPermissions)) {
                ListRow(
                    icon = Icons.Filled.VerifiedUser,
                    title = stringResource(R.string.child_permissions_title),
                    meta = stringResource(R.string.child_settings_permissions_hint),
                )
            }
            DividerLine()
            Box(Modifier.clickable(onClick = onOpenApps)) {
                ListRow(
                    icon = Icons.Filled.Apps,
                    title = stringResource(R.string.child_apps_panel_title),
                    meta = stringResource(R.string.child_apps_hint),
                )
            }
            DividerLine()
            Box(Modifier.clickable(onClick = onOpenSelfTest)) {
                ListRow(
                    icon = Icons.Filled.BugReport,
                    title = stringResource(R.string.self_test_entry),
                    meta = stringResource(R.string.self_test_subtitle),
                )
            }
        }
        HomeNetworkCard()
        // Everything that used to sit under the ring lives here now, still on the same
        // view model, so each row reads and writes the same data the home used to.
        ChildSpeedTestCard(
            state = speedTest,
            onWifi = state.onWifi,
            onRun = viewModel::runSpeedTest,
        )

        Panel(palette = LocalPalette.current) {
            SwitchRow(
                title = stringResource(R.string.child_alerts_title),
                subtitle = stringResource(R.string.child_alerts_hint),
                checked = state.dataNoticesEnabled,
                onCheckedChange = viewModel::setDataNotices,
            )
        }

        com.tarek.tekanet.ui.components.ShareAppButton()

        Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(
                text = stringResource(R.string.child_settings_version, versionName),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.child_settings_footer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
