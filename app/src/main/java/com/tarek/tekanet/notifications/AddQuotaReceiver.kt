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
                    val monthly = settings.wifiQuotaMb > 0
                    val daily = settings.wifiDailyQuotaMb > 0
                    check(settings.wifiQuotaEnabled && (monthly || daily))
                    // Temporary: this month's and today's top-ups, never the limits themselves.
                    val quota = com.tarek.tekanet.domain.DailyQuota
                    entry.settingsRepository().write(
                        familyId,
                        deviceId,
                        settings.copy(
                            quotaExtraMb = if (monthly) quota.monthExtraMb(settings) + ADD_MB else settings.quotaExtraMb,
                            quotaExtraMonth = if (monthly) com.tarek.tekanet.core.TrustedClock.monthKey() else settings.quotaExtraMonth,
                            dailyExtraMb = if (daily) quota.dayExtraMb(settings) + ADD_MB else settings.dailyExtraMb,
                            dailyExtraDay = if (daily) com.tarek.tekanet.core.TrustedClock.dayKey() else settings.dailyExtraDay,
                        ),
                        changedKeys = buildSet {
                            if (monthly) addAll(listOf("quotaExtraMb", "quotaExtraMonth"))
                            if (daily) addAll(listOf("dailyExtraMb", "dailyExtraDay"))
                        },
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
