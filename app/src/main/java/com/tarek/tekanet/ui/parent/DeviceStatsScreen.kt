package com.tarek.tekanet.ui.parent

import com.tarek.tekanet.ui.components.heroSurface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tarek.tekanet.data.model.isCurrentToday
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.AccuracyReport
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.notifications.AlertText
import com.tarek.tekanet.ui.components.Bar
import com.tarek.tekanet.ui.components.KeyValueRow
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import com.tarek.tekanet.ui.components.ProgressBar
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.ui.components.StuckNotice
import com.tarek.tekanet.ui.components.UsageBarChart

/**
 * One device's dashboard: today against the quota, the Wi-Fi and mobile split, the chart,
 * the apps using the most, the accuracy comparison, and what this phone asked for or
 * reported. Everything that used to be spread over the device page lives here.
 */
@Composable
fun DeviceStatsScreen(
    onBack: () -> Unit,
    viewModel: DeviceStatsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings = state.settings
    val range = state.rangeDays
    // One bar per day of the window, not one per stored row: a week with two days of data
    // used to draw two bars stretched across the whole width.
    val bars = (range - 1 downTo 0).map { offset ->
        val key = Dates.daysAgoKey(offset)
        val day = state.days.firstOrNull { it.date == key }
        Bar(
            // Thirty two-word weekday names do not fit under thirty bars.
            label = if (range > 7) Dates.dayOfMonth(key) else Dates.shortLabel(key),
            wifi = day?.wifiBytes ?: 0L,
            // A day with no row is not a measured zero: the bar is drawn as a gap.
            measured = day != null,
        )
    }
    val todayMeasured = state.today.isCurrentToday()
    val todayBytes = state.today?.totalBytes ?: 0L

    ScreenScaffold(
        title = stringResource(R.string.stats_title),
        subtitle = state.device?.displayName,
        onBack = onBack,
        onRefresh = viewModel::retry,
    ) {
        if (state.offline) {
            NoticeCard(stringResource(R.string.detail_offline), NoticeTone.Warning)
        }
        StuckNotice(loading = !state.settingsLoaded && state.error == null, onRetry = viewModel::retry)
        state.error?.let { NoticeCard(it.asString(), NoticeTone.Error) }

        val white = androidx.compose.ui.graphics.Color.White
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxWidth().heroSurface(0L, 1L).padding(20.dp),
        ) {
            Text(stringResource(R.string.stats_today), style = MaterialTheme.typography.labelMedium, color = white)
            Text(
                text = if (todayMeasured) Size.format(todayBytes).asString() else "—",
                style = MaterialTheme.typography.headlineMedium,
                color = white,
            )
            com.tarek.tekanet.ui.components.SparkBars(bars) { Size.format(it).asString() }
        }

        SectionCard(title = stringResource(R.string.ds_quota_card)) {
            // The headline above is this same number: printing it twice under two labels
            // read as two measurements.
            if (!todayMeasured && !state.loading) {
                // The number above is not "nothing used": this phone has sent nothing for
                // today yet, and the difference matters to a parent.
                Text(
                    text = stringResource(R.string.stats_today_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (com.tarek.tekanet.domain.features.FeatureFlags.quotaOn(settings)) {
                // The quota is a month, so the bar is the month's Wi-Fi, not today's, and
                // it is the number the phone itself counted and cuts on.
                val freshMonth = com.tarek.tekanet.domain.MonthCoverage.isShowable(
                    state.device?.monthKey,
                    com.tarek.tekanet.core.TrustedClock.monthKey(),
                    state.device?.monthDays ?: 0,
                )
                val monthBytes = state.device?.monthBytes ?: 0L
                val usedMb = monthBytes / (1_000_000.0)
                val limitMb = com.tarek.tekanet.domain.DailyQuota.monthLimitMb(settings)
                val left = ((limitMb - usedMb).coerceAtLeast(0.0) * 1_000_000).toLong()
                // No number for this month is not zero. Forcing it to zero drew an empty
                // bar and said the whole quota was left, which is the not-measured rule
                // missed for the month in this card.
                if (!freshMonth) {
                    Text(
                        text = stringResource(R.string.stats_month_missing),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (!com.tarek.tekanet.domain.MonthCoverage.isComplete(
                            state.device?.monthDays ?: 0,
                            com.tarek.tekanet.core.TrustedClock.dayKey(),
                        )
                    ) {
                        Text(
                            text = stringResource(
                                R.string.month_partial_coverage,
                                state.device?.monthDays ?: 0,
                                com.tarek.tekanet.domain.MonthCoverage.daysElapsed(
                                    com.tarek.tekanet.core.TrustedClock.dayKey(),
                                ),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ProgressBar(fraction = (usedMb / limitMb).toFloat())
                    Text(
                        text = stringResource(
                            R.string.stats_quota_progress,
                            Size.format(monthBytes).asString(),
                            Size.format((limitMb * 1_000_000.0).toLong()).asString(),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.detail_quota_left, Size.format(left).asString()),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.stats_no_quota),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Today against this device's own measured days; fewer than three is no baseline.
        val earlier = bars.dropLast(1).filter { it.measured }
        val usual = if (earlier.size >= 3) earlier.sumOf { it.wifi } / earlier.size else 0L
        if (todayMeasured && usual > 0L) {
            val percent = ((todayBytes - usual) * 100 / usual).toInt()
            SectionCard(title = stringResource(R.string.habit_title)) {
                Text(
                    text = when {
                        percent >= 18 -> stringResource(R.string.habit_higher, percent)
                        percent <= -18 -> stringResource(R.string.habit_lower, -percent)
                        else -> stringResource(R.string.habit_usual)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                com.tarek.tekanet.domain.AppRollup.topApps(listOfNotNull(state.today), 1).firstOrNull()?.let {
                    Text(stringResource(R.string.habit_top, it.label), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        val heavy = com.tarek.tekanet.domain.AppRollup.topApps(state.days, 5)
        if (heavy.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.ds_top5)) {
                val biggest = heavy.maxOf { it.totalBytes }.coerceAtLeast(1L)
                heavy.forEach { app ->
                    com.tarek.tekanet.ui.components.AppUsageLine(
                        app.packageName, app.label, app.totalBytes, app.totalBytes.toFloat() / biggest,
                    )
                }
            }
        }

        if (range > 7) {
            androidx.compose.runtime.LaunchedEffect(state.device?.deviceId) {
                if (state.device != null && state.months == null) viewModel.loadMonths()
            }
            val today = java.time.LocalDate.parse(Dates.daysAgoKey(0))
            val first = today.withDayOfMonth(1)
            val known = (state.months.orEmpty() + state.days).associateBy { it.date }
            val month = (0 until today.lengthOfMonth()).map { offset ->
                val day = known[first.plusDays(offset.toLong()).toString()]
                Bar(label = "${offset + 1}", wifi = day?.wifiBytes ?: 0L, measured = day != null)
            }
            SectionCard(title = stringResource(R.string.grid_title)) {
                com.tarek.tekanet.ui.components.DayGrid(
                    month,
                    weekdays = true,
                    start = first,
                    todayIndex = today.dayOfMonth - 1,
                    topApp = { index ->
                        com.tarek.tekanet.domain.AppRollup
                            .topApps(listOfNotNull(known[first.plusDays(index.toLong()).toString()]), 1)
                            .firstOrNull()?.label
                    },
                ) { Size.format(it).asString() }
                if (month.none { it.measured }) {
                    Text(stringResource(R.string.detail_no_data), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        SectionCard(title = stringResource(R.string.months_title)) {
            val months = state.months
            if (months == null) {
                androidx.compose.material3.TextButton(onClick = viewModel::loadMonths) {
                    Text(stringResource(R.string.months_load))
                }
            } else {
                MonthCompare(months, com.tarek.tekanet.core.TrustedClock.dayKey())
            }
        }

        SectionCard(title = stringResource(R.string.stats_chart)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = range == 7,
                    onClick = { viewModel.setRange(7) },
                    label = { Text(stringResource(R.string.range_7)) },
                )
                FilterChip(
                    selected = range == 30,
                    onClick = { viewModel.setRange(30) },
                    label = { Text(stringResource(R.string.range_30)) },
                )
            }
            if (bars.isEmpty()) {
                Text(stringResource(R.string.detail_no_data), style = MaterialTheme.typography.bodyMedium)
            } else {
                UsageBarChart(bars = bars)
            }
        }

        // The app's own row: this app uploads its numbers, so it uses data, and it was the
        // one app missing from a list of the apps using data. Added when it does not make
        // the top six on its own.
        val allApps = state.today?.apps.orEmpty()
        // No own-app row: the collector skips this app's uid when it builds the rows, so the
        // fallback that looked for it could never fire.
        val topApps = allApps.take(6)
        if (topApps.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.dash_top_apps)) {
                topApps.forEach { app ->
                    com.tarek.tekanet.ui.components.AppUsageLine(app.packageName, app.label, app.totalBytes)
                }
            }
        }

        // Two different numbers: what the phone attributed to apps, and Android's own
        // whole-device total. Comparing the total with itself always agreed with itself.
        // The phone's own whole-day total. It is the same read as the day's Wi-Fi total
        // above, so the card is about app coverage: how much of that total the per-app
        // rows account for.
        val deviceBytes = state.today?.deviceBytes ?: 0L
        val appBytes = state.today?.apps.orEmpty().sumOf { it.totalBytes }
        // Only when there is a device total to compare against: the card printed 0 بايت and
        // then said the figure was unavailable, in the same breath.
        if (deviceBytes > 0L) {
            val report = AccuracyReport(appBytes = appBytes, androidBytes = deviceBytes)
            SectionCard(title = stringResource(R.string.accuracy_title)) {
                // The app's own total is the day's Wi-Fi total: printing it twice under
                // two labels implied a split that does not exist.
                KeyValueRow(stringResource(R.string.accuracy_android), Size.format(report.androidBytes).asString())
                when {
                    deviceBytes <= 0L -> Text(
                        text = stringResource(R.string.accuracy_unavailable_android),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    appBytes <= 0L -> Text(
                        text = stringResource(R.string.accuracy_no_split),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> {
                        Text(
                            text = stringResource(
                                R.string.accuracy_diff,
                                Size.format(kotlin.math.abs(report.diffBytes)).asString(),
                                report.gapPercentRounded.toString(),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (!report.worthChecking) {
                                stringResource(R.string.accuracy_ok, report.gapPercentRounded.toString())
                            } else {
                                stringResource(R.string.accuracy_check, report.gapPercentRounded.toString())
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (!report.worthChecking) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                        Text(
                            text = stringResource(R.string.accuracy_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (state.alerts.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.dash_alerts)) {
                state.alerts.take(8).forEach { alert ->
                    Text(
                        text = AlertText.describe(context, alert),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
