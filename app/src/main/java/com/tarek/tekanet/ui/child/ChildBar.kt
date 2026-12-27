package com.tarek.tekanet.ui.child

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.BarItem
import com.tarek.tekanet.ui.components.BottomBar

/** The child's bar, drawn like the parent's: home is the raised round button in the middle. */
@Composable
fun ChildBar(
    selected: Int,
    onHome: () -> Unit,
    onApps: () -> Unit,
    onSettings: () -> Unit,
) {
    BottomBar(
        items = listOf(
            BarItem(stringResource(R.string.child_bar_apps), Icons.Filled.Apps),
            BarItem(stringResource(R.string.child_bar_home), Icons.Filled.Home),
            BarItem(stringResource(R.string.child_bar_settings), Icons.Filled.Settings),
        ),
        // selected: 0 home, 1 apps, 2 settings; on screen apps come first.
        selected = when (selected) { 0 -> 1; 1 -> 0; else -> 2 },
        onSelect = { index -> when (index) { 0 -> onApps(); 1 -> onHome(); else -> onSettings() } },
        center = 1,
    )
}
