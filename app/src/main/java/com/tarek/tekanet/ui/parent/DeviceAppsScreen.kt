package com.tarek.tekanet.ui.parent

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.R
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.AppAvatar
import com.tarek.tekanet.ui.components.DividerLine
import com.tarek.tekanet.ui.components.NoticeCard
import com.tarek.tekanet.ui.components.NoticeTone
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.tarek.tekanet.ui.components.ScreenScaffold
import com.tarek.tekanet.ui.components.SectionCard

/**
 * Every app on one device: its face, its name, today's usage. Searchable, and sorted by
 * what actually moved data, because that is the list a parent is looking for.
 */
@Composable
fun DeviceAppsScreen(
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit,
    viewModel: DeviceAppsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ScreenScaffold(
        title = stringResource(R.string.apps_title),
        subtitle = if (state.inventoryLoaded) {
            pluralStringResource(R.plurals.apps_count_plural, state.apps.size, state.apps.size)
        } else {
            null
        },
        onBack = onBack,
        onRefresh = { viewModel.refresh() },
        scrollable = false,
    ) {
        if (!state.inventoryLoaded && !state.loading) {
            // Never arrived is not the same as an empty phone: say which one it is.
            NoticeCard(stringResource(R.string.apps_empty), NoticeTone.Warning)
            Text(
                text = stringResource(R.string.apps_empty_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.inventoryLoaded && state.stale) {
            NoticeCard(
                stringResource(
                    R.string.apps_inventory_stale,
                    Formatters.relative(state.lastSeenAt).asString(),
                ),
                NoticeTone.Warning,
            )
        }

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.apps_search)) },
        )
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Checkbox(
                checked = state.showSystem,
                onCheckedChange = viewModel::setShowSystem,
            )
            Text(stringResource(R.string.child_apps_show_system))
        }

        Text(
            text = stringResource(R.string.apps_coverage_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // An empty day is not a day of zeros: if the phone has not sent per-app data,
        // say so instead of printing "مفيش بيانات" under every app as if it were measured.
        if (state.apps.isNotEmpty()) {
            com.tarek.tekanet.ui.components.CounterHero(
                listOf(
                    stringResource(R.string.count_apps) to state.apps.size.toString(),
                    stringResource(R.string.count_used) to state.usage.values.count { it.totalBytes > 0L }.toString(),
                ),
            )
        }

        if (state.usage.isEmpty() && state.rows.isNotEmpty()) {
            NoticeCard(stringResource(R.string.apps_no_report), NoticeTone.Info)
        }

        if (state.rows.isEmpty()) {
            Text(
                text = if (state.apps.isEmpty()) {
                    stringResource(R.string.apps_empty_hint)
                } else {
                    stringResource(R.string.apps_none_match)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // Lazy: a device with 150 apps composes the rows on screen and no more.
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            com.tarek.tekanet.ui.components.KeepAtTop(listState, state.rows.firstOrNull()?.info?.packageName, state.query)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                items(items = state.rows, key = { row -> row.info.packageName }) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenApp(row.info.packageName) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppAvatar(
                            packageName = row.info.packageName,
                            label = row.info.label,
                            png = row.png,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.info.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (row.todayBytes > 0L) {
                                    Size.format(row.todayBytes).asString()
                                } else {
                                    // This screen lists every installed app, so "not in the
                                    // top list" was false here: it means no traffic today.
                                    stringResource(R.string.apps_no_usage_today)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    DividerLine()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
