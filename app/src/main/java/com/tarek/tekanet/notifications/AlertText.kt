package com.tarek.tekanet.notifications

import android.content.Context
import com.tarek.tekanet.R
import com.tarek.tekanet.data.model.AlertKind
import com.tarek.tekanet.data.model.DeviceAlert

/**
 * One sentence per alert, the same words in a notification and on the
 * dashboard list, so the same event never reads two different ways.
 */
object AlertText {

    /**
     * @param nameInTitle the notification already titles itself with the device name, so
     * the two kinds whose sentence starts with that name drop it here instead of saying
     * it twice on one line.
     */
    fun describe(context: Context, alert: DeviceAlert, nameInTitle: Boolean = false): String {
        // A device id is a random string: it read as "الجهاز 9f3c1a2b" on the dashboard.
        // Isolated like the app name: a Latin device name inside an Arabic sentence
        // reordered the words around it.
        val name = com.tarek.tekanet.core.Bidi.isolate(
            alert.deviceName.ifBlank { context.getString(R.string.device_unnamed) },
        )
        return when (alert.kind) {
            AlertKind.LIMIT_QUARTER -> context.getString(R.string.alert_limit_quarter, name, alert.detail)
            AlertKind.LIMIT_HALF -> context.getString(R.string.alert_limit_half, name, alert.detail)
            AlertKind.LIMIT_THREE_QUARTERS ->
                context.getString(R.string.alert_limit_three_quarters, name, alert.detail)
            AlertKind.LIMIT_NINETY ->
                context.getString(R.string.alert_limit_ninety, name, alert.detail)
            AlertKind.APP_LIMIT_REACHED ->
                if (nameInTitle) context.getString(R.string.alert_app_limit_plain, alert.detail)
                else context.getString(R.string.alert_app_limit, name, alert.detail)
            AlertKind.QUOTA_EXHAUSTED ->
                if (nameInTitle) context.getString(R.string.alert_quota_plain)
                else context.getString(R.string.alert_quota, name)
            AlertKind.VPN_STOPPED -> context.getString(R.string.alert_vpn_stopped, name)
            AlertKind.USAGE_ACCESS_REVOKED -> context.getString(R.string.alert_usage_access, name)
            AlertKind.CHILD_BLOCKS_LOST -> context.getString(R.string.alert_blocks_lost, name)
            AlertKind.BLOCK_DROPPED ->
                context.getString(R.string.alert_block_dropped, name, alert.detail)
            AlertKind.TIME_RULES_REMOVED ->
                context.getString(R.string.alert_time_rules_removed, name)
            AlertKind.MONITORING_REFUSED ->
                context.getString(R.string.alert_monitoring_refused, name)
            AlertKind.WHITELIST_LOST -> context.getString(R.string.alert_whitelist_lost, name)
            AlertKind.OTHER ->
                if (alert.detail == "adminOff") context.getString(R.string.alert_admin_off, name)
                else if (alert.detail == "netUnknown") context.getString(R.string.alert_net_unknown, name)
                else context.getString(R.string.alert_other, name)
        }
    }

}
