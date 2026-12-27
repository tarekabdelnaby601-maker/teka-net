package com.tarek.tekanet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.TekText

/** Two Wi-Fi arcs and a dot on the app's green-to-blue square. */
@Composable
fun BrandMark() {
    Canvas(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF0E5F52), Color(0xFF1546B0)))),
    ) {
        val centre = Offset(size.width / 2f, size.height * 0.72f)
        listOf(0.52f to Color.White, 0.30f to Color(0xFF5CCBB0)).forEach { (scale, color) ->
            val radius = size.width * scale
            drawArc(
                color = color,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(centre.x - radius, centre.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        drawCircle(Color.White, radius = 2.dp.toPx(), center = centre)
    }
}

/** Parts of a whole. Tapping a legend row picks that part out. */
@Composable
fun Donut(parts: List<Pair<String, Long>>) {
    val total = parts.sumOf { it.second }
    if (total <= 0L) return
    val palette = LocalPalette.current
    val colors = listOf(palette.accent, palette.accentAlt, palette.warning, palette.positive, palette.textTertiary)
    var picked by remember { mutableStateOf<Int?>(null) }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(Size.format(total).asString(), style = TekText.title, color = palette.textPrimary)
        Canvas(modifier = Modifier.size(140.dp)) {
            val stroke = 18.dp.toPx()
            var start = -90f
            parts.forEachIndexed { index, part ->
                val sweep = 360f * part.second / total
                drawArc(
                    color = colors[index % colors.size].copy(
                        alpha = if (picked == null || picked == index) 1f else 0.35f,
                    ),
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke),
                )
                start += sweep
            }
        }
    }
    parts.forEachIndexed { index, (name, bytes) ->
        Row(
            modifier = Modifier.fillMaxWidth().clickable { picked = if (picked == index) null else index },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(colors[index % colors.size]))
            Spacer(Modifier.width(8.dp))
            Text(name, modifier = Modifier.weight(1f), style = TekText.label, color = palette.textPrimary)
            Text(Size.format(bytes).asString() + " · ${bytes * 100 / total}%", style = TekText.label, color = palette.textSecondary)
        }
    }
}
