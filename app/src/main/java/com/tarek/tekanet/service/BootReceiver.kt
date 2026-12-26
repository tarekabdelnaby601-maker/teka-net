package com.tarek.tekanet.service

import android.content.BroadcastReceiver
import android.os.Build
import android.content.Context
import android.content.Intent
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Brings monitoring back after a reboot or an app update. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var sessionRepository: SessionRepository

    @Inject lateinit var scheduler: MonitoringScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            // One start. startForChild already brings the service back, and the explicit
            // start beside it started it twice on every boot and every update.
            runCatching { scheduler.startForChild() }
            pending.finish()
        }
    }
}
