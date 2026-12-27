package com.tarek.tekanet.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.theme.TekText

/** The hero card of a screen that has no figure of its own to show. */
@Composable
fun HeroHeader(title: String) {
    Column(
        modifier = Modifier.fillMaxWidth().heroSurface(0L, 1L).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandMark()
        Text(title, style = TekText.title, color = Color.White)
    }
}

/** A few counts side by side on a hero card. */
@Composable
fun CounterHero(counts: List<Pair<String, String>>) {
    Row(modifier = Modifier.fillMaxWidth().heroSurface(0L, 1L).padding(16.dp)) {
        counts.forEach { (name, value) ->
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = TekText.title, color = Color.White)
                Text(name, style = TekText.micro, color = Color.White)
            }
        }
    }
}

/** Average and busiest slot of an app's chart; unmeasured slots are not zeros. */
@Composable
fun ChartStats(points: List<com.tarek.tekanet.domain.ChartPoint>) {
    val measured = points.filter { it.measured }
    val peak = measured.maxByOrNull { it.bytes } ?: return
    CounterHero(
        listOf(
            androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_average) to
                Size.format(measured.sumOf { it.bytes } / measured.size).asString(),
            androidx.compose.ui.res.stringResource(com.tarek.tekanet.R.string.hero_peak, peak.label) to
                Size.format(peak.bytes).asString(),
        ),
    )
}
