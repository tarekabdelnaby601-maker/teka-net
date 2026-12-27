package com.tarek.tekanet.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.domain.UsageRange
import com.tarek.tekanet.ui.theme.Radius
import com.tarek.tekanet.ui.theme.Space

/**
 * The range selector: today, this week, this month, this year, or a start date.
 *
 * One row of five equal pills. The labels are short Arabic words, and the from-date chip
 * shows "25/12" instead of the full key, so five of them fit across a phone.
 */
@Composable
fun UsageRangeChips(
    range: UsageRange,
    fromDate: String?,
    onPick: (UsageRange) -> Unit,
    onPickDate: (String?) -> Unit,
) {
    val context = LocalContext.current
    val labels = listOf(
        UsageRange.DAY to stringResource(R.string.child_range_day),
        UsageRange.WEEK to stringResource(R.string.child_range_week),
        UsageRange.MONTH to stringResource(R.string.child_range_month),
        UsageRange.YEAR to stringResource(R.string.child_range_year),
        UsageRange.FROM to stringResource(R.string.child_range_from),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        labels.forEach { (value, label) ->
            val selected = range == value
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .clickable {
                        if (value == UsageRange.FROM) {
                            val calendar = java.util.Calendar.getInstance()
                            android.app.DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    onPickDate(
                                        String.format(
                                            java.util.Locale.US,
                                            "%04d-%02d-%02d",
                                            year,
                                            month + 1,
                                            day,
                                        ),
                                    )
                                },
                                calendar.get(java.util.Calendar.YEAR),
                                calendar.get(java.util.Calendar.MONTH),
                                calendar.get(java.util.Calendar.DAY_OF_MONTH),
                            ).show()
                        } else {
                            onPick(value)
                        }
                    }
                    .padding(vertical = Space.x1),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    // "25/12" in a narrow chip: the full key was cut in half.
                    text = if (value == UsageRange.FROM && fromDate != null) {
                        fromDate.split("-").let { parts ->
                            if (parts.size == 3) parts[2] + "/" + parts[1] else fromDate
                        }
                    } else {
                        label
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
    // The gap under the chips, so the row does not sit on the total under it.
    Box(Modifier.padding(top = Space.x1))
}
