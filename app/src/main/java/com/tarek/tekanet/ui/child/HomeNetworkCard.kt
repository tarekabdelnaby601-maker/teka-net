package com.tarek.tekanet.ui.child

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.tarek.tekanet.R
import com.tarek.tekanet.service.vpn.HomeNetwork
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.SectionCard

/** Shown only once the parent has named a home network and a permission is missing. */
@Composable
fun HomeNetworkCard() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val wanted = remember(tick) { HomeNetwork.wanted(context) }
    val fine = remember(tick) { HomeNetwork.hasFine(context) }
    val background = remember(tick) { HomeNetwork.hasBackground(context) }
    if (wanted.isBlank()) return

    SectionCard(title = stringResource(R.string.home_net_title)) {
        NetworkTest(wanted)
        if (!fine || !background) {
            Text(stringResource(R.string.home_net_child_hint), style = MaterialTheme.typography.bodySmall)
            PrimaryButton(
                text = stringResource(R.string.home_net_allow),
                onClick = {
                    when {
                        !fine -> launcher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            ),
                        )
                        // Android 11 and up only offer "all the time" from the app's settings page.
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + context.packageName),
                            ),
                        )
                        else -> launcher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    }
                },
            )
        }
    }
}

/** Says what this phone sees right now, and why it does or does not count as home. */
@Composable
fun NetworkTest(homeSsid: String) {
    val context = LocalContext.current
    var result by remember(homeSsid) { androidx.compose.runtime.mutableStateOf("") }
    val home = stringResource(R.string.net_state_home)
    val other = stringResource(R.string.net_state_other)
    val strange = stringResource(R.string.net_test_router)
    val unsure = stringResource(R.string.net_state_unsure)
    val noPermission = stringResource(R.string.net_test_permission)
    val name = stringResource(R.string.net_test_name)
    androidx.compose.material3.TextButton(
        onClick = {
            val verdict = when (HomeNetwork.status(context, homeSsid)) {
                HomeNetwork.Status.HOME -> home
                HomeNetwork.Status.OTHER -> other
                HomeNetwork.Status.STRANGE_ROUTER -> strange
                HomeNetwork.Status.UNKNOWN -> unsure
            }
            val permission = if (HomeNetwork.hasFine(context) && HomeNetwork.hasBackground(context)) {
                ""
            } else {
                "\n" + noPermission
            }
            result = name + " " + (HomeNetwork.currentSsid(context) ?: "—") + "\n" + verdict + permission
        },
    ) {
        Text(stringResource(R.string.net_test_button))
    }
    if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall)
}
