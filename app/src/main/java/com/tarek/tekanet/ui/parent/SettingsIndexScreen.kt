package com.tarek.tekanet.ui.parent

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import android.app.ActivityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.DashSection
import com.tarek.tekanet.ui.components.ListRow
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.Space
import com.tarek.tekanet.ui.theme.TekText

/**
 * The app's index: one row per destination, grouped, and complete.
 *
 * The home carries the essentials only, so this is where everything else lives. Nothing
 * that used to be on the home may be missing from here - that is the whole point of the
 * list.
 */
data class SettingsIndexActions(
    val onOpenSettings: () -> Unit = {},
    val onOpenReport: () -> Unit = {},
    val onOpenSummary: () -> Unit = {},
    val onOpenSpeedPanel: () -> Unit = {},
    val onOpenControlCode: () -> Unit = {},
    val onOpenUpdate: () -> Unit = {},
    val onOpenFeatures: () -> Unit = {},
    val onOpenSelfTest: () -> Unit = {},
    /** The month's package: quota and what is left of it. */
    val onOpenPackage: () -> Unit = {},
    /** Opens the system's usage-access screen for this phone. */
    val onUsageAccess: () -> Unit = {},
    /** Asks for the control code, then flips this phone to the child's side. */
    val onTogglePreview: () -> Unit = {},
)

@Composable
fun SettingsIndexContent(
    actions: SettingsIndexActions,
    /** What the update row says under its title, when there is a build waiting. */
    updateMeta: String? = null,
    /** Whether this phone is already showing the child side as a preview. */
    previewChild: Boolean = false,
    /** False when no child device is paired: the per-feature row has nothing to open. */
    featuresAvailable: Boolean = true,
) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(Space.x4)) {
        DashSection(title = stringResource(R.string.index_group_account), accent = palette.accent) {
            Panel(palette = palette) {
                ListRow(
                    icon = Icons.Filled.Settings,
                    title = stringResource(R.string.settings_title),
                    meta = stringResource(R.string.index_settings_meta),
                    onClick = actions.onOpenSettings,
                    palette = palette,
                )
                ListRow(
                    icon = Icons.Filled.Lock,
                    title = stringResource(R.string.index_app_lock),
                    meta = stringResource(R.string.index_app_lock_meta),
                    onClick = actions.onOpenSettings,
                    palette = palette,
                )
            }
        }

        DashSection(title = stringResource(R.string.index_group_reports), accent = palette.tilePackage) {
            Panel(palette = palette) {
                ListRow(
                    icon = Icons.Filled.Assessment,
                    title = stringResource(R.string.dash_report),
                    meta = stringResource(R.string.index_report_meta),
                    onClick = actions.onOpenReport,
                    palette = palette,
                )
                ListRow(
                    icon = Icons.Filled.DataUsage,
                    title = stringResource(R.string.dash_summary),
                    meta = stringResource(R.string.index_summary_meta),
                    onClick = actions.onOpenSummary,
                    palette = palette,
                )
                ListRow(
                    icon = Icons.Filled.Speed,
                    title = stringResource(R.string.dash_speed_panel),
                    meta = stringResource(R.string.index_speed_meta),
                    onClick = actions.onOpenSpeedPanel,
                    palette = palette,
                )
                ListRow(
                    icon = Icons.Filled.DataUsage,
                    title = stringResource(R.string.package_title),
                    meta = stringResource(R.string.index_package_meta),
                    onClick = actions.onOpenPackage,
                    palette = palette,
                )
            }
        }

        DashSection(title = stringResource(R.string.index_group_device), accent = palette.tileDevices) {
            Panel(palette = palette) {
                // Trying the child side on this phone, without a second device and without
                // a second account. Behind the control code, and it changes nothing outside
                // this phone: the family, the stored role and the account stay put.
                ListRow(
                    icon = Icons.Filled.SwitchAccount,
                    title = stringResource(R.string.preview_child_title),
                    meta = stringResource(
                        if (previewChild) {
                            R.string.preview_child_meta_on
                        } else {
                            R.string.preview_child_meta_off
                        },
                    ),
                    onClick = actions.onTogglePreview,
                    palette = palette,
                )
                ListRow(
                    icon = Icons.Filled.SystemUpdate,
                    title = stringResource(R.string.update_publish_title),
                    meta = updateMeta ?: stringResource(R.string.index_update_meta),
                    onClick = actions.onOpenUpdate,
                    palette = palette,
                )
                ListRow(
                    icon = Icons.Filled.Tune,
                    title = stringResource(R.string.settings_features),
                    // A row that opens nothing read as a broken button: with no device
                    // paired it says so, and it is disabled rather than silently doing zero.
                    meta = if (featuresAvailable) {
                        stringResource(R.string.index_features_meta)
                    } else {
                        stringResource(R.string.index_features_no_device)
                    },
                    onClick = if (featuresAvailable) actions.onOpenFeatures else null,
                    palette = palette,
                )
                // The one grant this phone cannot ask for from inside the app: the system
                // screen that counts what each app used.
                ListRow(
                    icon = Icons.Filled.Visibility,
                    title = stringResource(R.string.index_usage_access),
                    meta = stringResource(R.string.index_usage_access_meta),
                    onClick = actions.onUsageAccess,
                    palette = palette,
                )
            }
        }

        DashSection(title = stringResource(R.string.index_group_diagnostics), accent = palette.tileChart) {
            Panel(palette = palette) {
                ListRow(
                    icon = Icons.Filled.BugReport,
                    title = stringResource(R.string.index_diagnostics_row),
                    meta = stringResource(R.string.index_diagnostics_meta),
                    onClick = actions.onOpenSelfTest,
                    palette = palette,
                )
                ListRow(
                    icon = Icons.Filled.Security,
                    title = stringResource(R.string.self_test_entry),
                    meta = stringResource(R.string.index_self_test_meta),
                    onClick = actions.onOpenSelfTest,
                    palette = palette,
                )
            }
        }

        var confirmReset by remember { mutableStateOf(false) }
        val context = LocalContext.current
        Panel(palette = palette) {
            ListRow(
                icon = Icons.Filled.Settings,
                title = stringResource(R.string.ds_reset),
                meta = stringResource(R.string.ds_reset_meta),
                iconTint = palette.danger,
                onClick = { confirmReset = true },
                palette = palette,
            )
        }
        if (confirmReset) {
            AlertDialog(
                onDismissRequest = { confirmReset = false },
                title = { Text(stringResource(R.string.ds_reset)) },
                text = { Text(stringResource(R.string.ds_reset_body)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmReset = false
                            // The system wipes this app's storage and permissions, then stops it.
                            context.getSystemService(ActivityManager::class.java)
                                ?.clearApplicationUserData()
                        },
                    ) { Text(stringResource(R.string.ds_reset_confirm), color = palette.danger) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmReset = false }) {
                        Text(stringResource(R.string.ds_cancel))
                    }
                },
            )
        }

        Text(
            text = stringResource(R.string.index_footer),
            style = TekText.micro,
            color = palette.textTertiary,
        )
        Spacer(Modifier.height(Space.x2))
    }
}
