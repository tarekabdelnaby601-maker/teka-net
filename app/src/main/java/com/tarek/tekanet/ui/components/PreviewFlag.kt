package com.tarek.tekanet.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** True while the main phone is looking at the child side. */
object PreviewFlag {
    var on by mutableStateOf(false)
}
