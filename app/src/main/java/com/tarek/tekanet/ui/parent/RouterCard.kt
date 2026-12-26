package com.tarek.tekanet.ui.parent

import android.content.Context
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.TekText
import java.util.Calendar

private const val GIGA = 1_000_000_000L

/** Days since the last renewal and until the next one, for a renewal day of the month. */
internal fun renewalDays(day: Int, now: Calendar = Calendar.getInstance()): Pair<Int, Int> {
    fun inMonth(offset: Int): Calendar = (now.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, offset)
        set(Calendar.DAY_OF_MONTH, day.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
    }
    val thisMonth = inMonth(0)
    val passed = now.get(Calendar.DAY_OF_MONTH) >= thisMonth.get(Calendar.DAY_OF_MONTH)
    val last = if (passed) thisMonth else inMonth(-1)
    val next = if (passed) inMonth(1) else thisMonth
    fun between(a: Calendar, b: Calendar) =
        Math.round((b.timeInMillis - a.timeInMillis) / 86_400_000.0).toInt()
    return between(last, now) to between(now, next)
}

/**
 * The whole router's balance, typed in by the parent from the provider's page, and the
 * renewal day. Kept on this phone only.
 */
@Composable
fun RouterCard(packageMb: Int, measuredBytes: Long) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("router_balance", Context.MODE_PRIVATE) }
    var left by remember { mutableStateOf(prefs.getString("left", "").orEmpty()) }
    var day by remember { mutableStateOf(prefs.getString("day", "").orEmpty()) }

    Panel(palette = palette) {
        Text(stringResource(R.string.router_title), style = TekText.title, color = palette.textPrimary)
        OutlinedTextField(
            value = left,
            onValueChange = { left = it; prefs.edit().putString("left", it).apply() },
            label = { Text(stringResource(R.string.router_left)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
            value = day,
            onValueChange = { day = it; prefs.edit().putString("day", it).apply() },
            label = { Text(stringResource(R.string.router_day)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )

        val total = packageMb * 1_000_000L
        val remaining = left.toIntOrNull()?.let { it * GIGA }
        if (remaining != null && total > 0L && remaining <= total) {
            val used = total - remaining
            val others = (used - measuredBytes).coerceAtLeast(0L)
            Text(
                text = stringResource(R.string.router_others, Size.format(others).asString()),
                style = TekText.body,
                color = palette.textSecondary,
            )
            val renewal = day.toIntOrNull()?.takeIf { it in 1..31 }
            if (renewal != null) {
                val (elapsed, until) = renewalDays(renewal)
                val daily = used / elapsed.coerceAtLeast(1)
                val enough = daily * until <= remaining
                NoticeCard(
                    text = stringResource(
                        if (enough) R.string.router_enough else R.string.router_short,
                        until,
                    ),
                    tone = if (enough && until > 3) NoticeTone.Info else NoticeTone.Warning,
                )
            }
        }
    }
}
