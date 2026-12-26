package com.tarek.tekanet.service

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.tarek.tekanet.R
import com.tarek.tekanet.data.model.AlertKind
import com.tarek.tekanet.data.repository.AlertRepository
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Device admin, for one reason: Android will not uninstall an active admin app until the
 * admin is switched off. It asks for no policy at all, and it can be switched off from the
 * system settings, so this slows removal down and reports it; it does not forbid it.
 */
class TekaAdminReceiver : DeviceAdminReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun alerts(): AlertRepository
        fun sessions(): SessionRepository
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)

    override fun onDisabled(context: Context, intent: Intent) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                kotlinx.coroutines.withTimeoutOrNull(8_000) {
                    runCatching {
                        val session = deps.sessions().current()
                        deps.alerts().report(
                            familyId = session.familyId.orEmpty(),
                            deviceId = session.deviceId,
                            deviceName = session.deviceLabel,
                            // "other" is already accepted by the deployed rules.
                            kind = AlertKind.OTHER,
                            detail = "adminOff",
                        )
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
