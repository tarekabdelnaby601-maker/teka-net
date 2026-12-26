package com.tarek.tekanet.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import com.tarek.tekanet.R
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** The "add 500 MB" button on the parent's quota-finished notification. */
class AddQuotaReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry {
        fun sessionRepository(): SessionRepository
        fun familyRepository(): FamilyRepository
        fun settingsRepository(): SettingsRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        val deviceId = intent.getStringExtra(DEVICE) ?: return
        val notification = intent.getIntExtra(NOTIFICATION, 0)
        val app = context.applicationContext
        val entry = EntryPointAccessors.fromApplication(app, Entry::class.java)
        val pending = goAsync()
        // Taken down at once, so a second tap cannot add twice.
        NotificationManagerCompat.from(app).cancel(notification)
        CoroutineScope(Dispatchers.Main).launch {
            val done = runCatching {
                withTimeout(8_000L) {
                    val session = entry.sessionRepository().current()
                    check(session.isParent)
                    val familyId = checkNotNull(session.familyId)
                    val device = entry.familyRepository().fetchDevicesOnce(familyId)
                        .first { it.deviceId == deviceId }
                    val settings = device.settings
                    check(settings.wifiQuotaEnabled && settings.wifiQuotaMb > 0)
                    entry.settingsRepository().write(
                        familyId,
                        deviceId,
                        settings.copy(wifiQuotaMb = settings.wifiQuotaMb + ADD_MB),
                        changedKeys = setOf("wifiQuotaMb"),
                    )
                }
            }.isSuccess
            Toast.makeText(
                app,
                app.getString(if (done) R.string.quota_added else R.string.quota_add_failed),
                Toast.LENGTH_LONG,
            ).show()
            pending.finish()
        }
    }

    companion object {
        const val DEVICE = "deviceId"
        const val NOTIFICATION = "notificationId"
        private const val ADD_MB = 500
    }
}
