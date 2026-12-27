package com.tarek.tekanet.ui.parent

import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size

/** Day 1..31, last month beside this one. A day with no reading has no bar and reads "—". */
@Composable
fun MonthCompare(days: List<UsageDay>, todayKey: String) {
    val palette = LocalPalette.current
    val today = java.time.LocalDate.parse(todayKey)
    val byDate = days.associate { it.date to it.totalBytes }
    val now = java.time.YearMonth.from(today)
    val before = now.minusMonths(1)
    fun value(month: java.time.YearMonth, day: Int): Long? =
        if (month.isValidDay(day)) byDate[month.atDay(day).toString()] else null
    val top = byDate.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    var picked by remember { mutableStateOf(today.dayOfMonth) }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (1..31).forEach { day ->
            Column(
                modifier = Modifier.clickable { picked = day },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.height(80.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf(
                        value(before, day) to palette.accentAlt.copy(alpha = 0.55f),
                        value(now, day) to palette.accent,
                    ).forEach { (bytes, color: Color) ->
                        val tall = (80f * (bytes ?: 0L) / top).coerceAtLeast(3f)
                        if (bytes == null) {
                            // Not measured: a dashed baseline, never a zero.
                            Canvas(Modifier.width(7.dp).height(2.dp)) {
                                drawLine(
                                    color = palette.textTertiary,
                                    start = Offset(0f, size.height / 2f),
                                    end = Offset(size.width, size.height / 2f),
                                    strokeWidth = size.height,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 1.5.dp.toPx())),
                                )
                            }
                        } else {
                            Box(Modifier.width(7.dp).height(tall.dp).background(color))
                        }
                    }
                }
                Text(
                    "$day",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (day == picked) palette.accent else palette.textTertiary,
                )
            }
        }
    }
    val last = value(before, picked)?.let { Size.format(it).asString() } ?: "—"
    val current = value(now, picked)?.let { Size.format(it).asString() } ?: "—"
    Text(
        stringResource(R.string.months_day, picked, current, last),
        style = MaterialTheme.typography.bodySmall,
    )
    // Only days measured in both months, so a gap never reads as a drop.
    val both = (1 until today.dayOfMonth).mapNotNull { day ->
        val a = value(now, day)
        val b = value(before, day)
        if (a != null && b != null) a to b else null
    }
    val old = both.sumOf { it.second }
    if (old > 0L) {
        val percent = ((both.sumOf { it.first } - old) * 100 / old).toInt()
        Text(
            stringResource(if (percent >= 0) R.string.months_more else R.string.months_less, kotlin.math.abs(percent), both.size),
            style = MaterialTheme.typography.labelMedium,
            color = if (percent > 0) palette.warning else palette.positive,
        )
    }
}
