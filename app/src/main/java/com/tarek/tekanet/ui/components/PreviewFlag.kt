package com.tarek.tekanet.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** True while the main phone is looking at the child side. */
object PreviewFlag {
    var on by mutableStateOf(false)

    /** Set by the strip on a sub-screen: each screen goes back until the child home leaves. */
    var leaving by mutableStateOf(false)
}
