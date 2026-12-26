package com.tarek.tekanet.ui.components

import com.tarek.tekanet.core.asString
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.domain.ChartPoint
import com.tarek.tekanet.domain.ChartRange
import com.tarek.tekanet.domain.Size

/**
 * The app chart card, the same on both sides of the app: a span to pick, the total for
 * that span, and the chart itself. Everything it shows comes from what the caller already
 * holds, so the card costs nothing on its own.
 */
@Composable
fun AppUsageChartCard(
    range: ChartRange,
    onRangeChange: (ChartRange) -> Unit,
    total: Long,
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ChartRange.entries.forEach { option ->
            FilterChip(
                selected = range == option,
                onClick = { onRangeChange(option) },
                label = { Text(stringResource(rangeLabel(option))) },
            )
        }
    }
    Text(
        text = Size.format(total).asString(),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        text = stringResource(R.string.app_chart_total_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    UsageChart3D(points = points)
    Text(
        text = stringResource(R.string.app_chart_note),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    }
}

/** The word on each span chip. */
private fun rangeLabel(range: ChartRange): Int = when (range) {
    ChartRange.WEEK -> R.string.app_chart_week
    ChartRange.MONTH -> R.string.app_chart_month
    ChartRange.YEAR -> R.string.app_chart_year
}
