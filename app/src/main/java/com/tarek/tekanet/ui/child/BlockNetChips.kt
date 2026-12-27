package com.tarek.tekanet.ui.child

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.service.vpn.BlockNet

/** Three small boxes beside an app: red blocks that connection, tapping it again lifts it. */
@Composable
internal fun BlockNetChips(
    packageName: String,
    blocked: Boolean,
    enabled: Boolean,
    onBlock: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var net by remember(packageName, blocked) {
        mutableStateOf(if (blocked) BlockNet.get(context, packageName) else null)
    }
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.alpha(if (enabled) 1f else 0.4f),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(
            Triple(BlockNet.MOBILE, R.string.block_net_mobile_short, Icons.Filled.SignalCellularAlt),
            Triple(BlockNet.WIFI, R.string.block_net_wifi_short, Icons.Filled.Wifi),
            Triple(BlockNet.BOTH, R.string.block_net_both, Icons.Filled.Public),
        ).forEach { (choice, label, icon) ->
            val on = net == choice
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (on) colors.errorContainer else Color.Transparent,
                contentColor = if (on) colors.onErrorContainer else colors.onSurfaceVariant,
                border = BorderStroke(1.dp, if (on) colors.error else colors.outlineVariant),
                modifier = Modifier
                    .width(44.dp)
                    .height(42.dp)
                    .toggleable(value = on, enabled = enabled, role = Role.Checkbox) {
                        net = if (on) null else choice
                        BlockNet.set(context, packageName, if (on) BlockNet.WIFI else choice)
                        onBlock(!on)
                    },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}
