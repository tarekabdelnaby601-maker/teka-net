package com.tarek.tekanet.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The look picked by hand on this phone; null follows the phone's own setting. */
object ThemeChoice {
    var dark by mutableStateOf<Boolean?>(null)
        private set

    private fun store(context: Context) = context.getSharedPreferences("theme", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val prefs = store(context)
        dark = if (prefs.contains("dark")) prefs.getBoolean("dark", false) else null
    }

    fun set(context: Context, value: Boolean) {
        store(context).edit().putBoolean("dark", value).apply()
        dark = value
    }
}
