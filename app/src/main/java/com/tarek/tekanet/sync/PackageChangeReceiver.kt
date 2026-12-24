package com.tarek.tekanet.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tarek.tekanet.data.local.AppPreferences
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Marks the app list stale the moment an app is installed or removed.
 *
 * The list used to be re-read on every fifteen-minute sync, which is a PackageManager
 * query over every installed app, every quarter of an hour, for a list that changes a few
 * times a month. The broadcast is the event; the sync publishes when the mark is set.
 */
@AndroidEntryPoint
class PackageChangeReceiver : BroadcastReceiver() {

    @Inject lateinit var preferences: AppPreferences

    @Inject lateinit var vpnController: com.tarek.tekanet.service.vpn.VpnController

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_REPLACED,
            Intent.ACTION_PACKAGE_FULLY_REMOVED,
            -> Unit
            else -> return
        }
        // Our own replacement is not a change the parent's list cares about, and it arrives
        // while the app is being updated.
        if (intent.data?.schemeSpecificPart == context.packageName) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { preferences.setMarker(MARKER_INVENTORY_DIRTY, "1") }
            // The tunnel was built from the old installed set: drop what the controller
            // believes is applied and derive again, or a newly installed blocked app is
            // never captured until something else changes.
            runCatching { vpnController.invalidateApplied() }
            runCatching {
                vpnController.rederive(com.tarek.tekanet.service.vpn.VpnController.Reason.CHILD_BLOCKS)
            }
            pending.finish()
        }
    }

    companion object {
        /** Read by the sync: the installed list has changed since it was last published. */
        const val MARKER_INVENTORY_DIRTY = "inventoryDirty"
    }
}
