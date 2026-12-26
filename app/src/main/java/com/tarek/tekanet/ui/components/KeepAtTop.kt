package com.tarek.tekanet.ui.components

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Keeps a list on its first row while it is still loading and re-sorting. A keyed LazyColumn
 * otherwise follows the old first item down the list and seems to open in the middle.
 */
@Composable
fun KeepAtTop(state: LazyListState, firstKey: Any?, resetKey: String) {
    var touched by rememberSaveable { mutableStateOf(false) }
    var lastReset by rememberSaveable { mutableStateOf(resetKey) }
    val dragged by state.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) touched = true }
    LaunchedEffect(firstKey, resetKey) {
        if (resetKey != lastReset) {
            lastReset = resetKey
            touched = false
        }
        if (!touched) state.scrollToItem(0)
    }
}
