package com.tarek.tekanet.ui.parent

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.TekText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What was cut or restored from this phone, newest first. Kept on this phone only. */
object CutLog {
    private const val KEPT = 30

    private fun prefs(context: Context) = context.getSharedPreferences("cut_log", Context.MODE_PRIVATE)

    fun add(context: Context, name: String, cut: Boolean) {
        val time = SimpleDateFormat("d/M h:mm a", Locale("ar", "EG")).format(Date())
        val action = context.getString(if (cut) R.string.log_cut else R.string.log_restore)
        val line = "$time · $action · ${name.replace('\n', ' ')}"
        val next = (listOf(line) + read(context)).take(KEPT)
        prefs(context).edit().putString("lines", next.joinToString("\n")).apply()
    }

    fun read(context: Context): List<String> =
        prefs(context).getString("lines", "").orEmpty().split("\n").filter { it.isNotBlank() }
}

@Composable
fun CutLogCard(changed: Any?) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val lines = remember(changed) { CutLog.read(context).take(5) }
    if (lines.isEmpty()) return
    Panel(palette = palette) {
        Text(stringResource(R.string.log_title), style = TekText.title, color = palette.textPrimary)
        lines.forEach { Text(it, style = TekText.label, color = palette.textSecondary) }
    }
}
