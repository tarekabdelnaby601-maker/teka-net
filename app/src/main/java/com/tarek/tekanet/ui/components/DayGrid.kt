package com.tarek.tekanet.ui.components

import com.tarek.tekanet.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.TekText

/** One square per day, darker means more. An unmeasured day is only outlined. */
@Composable
fun DayGrid(days: List<Bar>, format: @Composable (Long) -> String) {
    val palette = LocalPalette.current
    var picked by remember { mutableStateOf<Int?>(null) }
    val top = days.maxOfOrNull { if (it.measured) it.wifi else 0L }?.coerceAtLeast(1L) ?: return
    days.chunked(7).forEachIndexed { row, week ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            week.forEachIndexed { column, day ->
                val index = row * 7 + column
                val share = day.wifi.toFloat() / top
                val strength = when {
                    share < 0.25f -> 0.18f
                    share < 0.55f -> 0.38f
                    share < 0.82f -> 0.68f
                    else -> 1f
                }
                val shape = RoundedCornerShape(6.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(shape)
                        .then(
                            if (day.measured) Modifier.background(palette.accent.copy(alpha = strength))
                            else Modifier.border(1.dp, palette.textTertiary, shape),
                        )
                        .clickable { picked = index },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        day.label,
                        style = TekText.micro,
                        color = if (day.measured && strength > 0.5f) palette.base else palette.textPrimary,
                    )
                }
            }
            repeat(7 - week.size) { Box(modifier = Modifier.weight(1f)) }
        }
    }
    val measured = days.filter { it.measured }
    val average = if (measured.isEmpty()) 0L else measured.sumOf { it.wifi } / measured.size
    picked?.let { days.getOrNull(it) }?.let { day ->
        if (day.measured && average > 0L) {
            Text(
                stringResource(if (day.wifi >= average) R.string.day_high else R.string.day_quiet),
                style = TekText.micro,
                color = if (day.wifi >= average) palette.warning else palette.positive,
            )
        }
        Text(
            day.label + " · " + if (day.measured) format(day.wifi) else "—",
            style = TekText.label,
            color = palette.textSecondary,
        )
    }
}
