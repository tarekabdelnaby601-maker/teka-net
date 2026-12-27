package com.tarek.tekanet.ui.parent

import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.LocalHeaderTabs

/** The weekly report, the summary and the average speed, as three tabs. */
@Composable
fun ReportsHub(start: Int, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(start) }
    val titles = listOf(R.string.tab_weekly, R.string.dash_summary, R.string.tab_speed)
    val tabs: @Composable () -> Unit = {
        TabRow(selectedTabIndex = tab) {
            titles.forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title)) })
            }
        }
    }
    CompositionLocalProvider(LocalHeaderTabs provides tabs) {
        when (tab) {
            0 -> ReportScreen(onBack = onBack)
            1 -> SummaryScreen(onBack = onBack)
            else -> SpeedPanelScreen(onBack = onBack)
        }
    }
}
