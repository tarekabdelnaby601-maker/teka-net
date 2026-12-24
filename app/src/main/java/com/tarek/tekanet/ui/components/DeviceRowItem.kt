package com.tarek.tekanet.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.core.Formatters
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.ui.model.DeviceRow

@Composable
fun DeviceRowItem(
    row: DeviceRow,
    modifier: Modifier = Modifier,
    showDivider: Boolean = false,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(online = row.online)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val subtitle = if (row.online) {
                    stringResource(R.string.parent_online)
                } else {
                    stringResource(R.string.parent_offline_since, Formatters.relative(row.lastSeenAt).asString())
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            RoleChip(
                label = if (row.role == DeviceRole.PARENT) {
                    stringResource(R.string.parent_role_parent)
                } else {
                    stringResource(R.string.parent_role_child)
                },
                highlighted = row.role == DeviceRole.PARENT,
            )
        }
        if (showDivider) DividerLine()
    }
}
