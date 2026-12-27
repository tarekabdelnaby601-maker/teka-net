package com.tarek.tekanet.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tarek.tekanet.MainActivity
import com.tarek.tekanet.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every notification the app can show. Channels are created once; a child phone only
 * ever sees data notices.
 */
@Singleton
class Notifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITORING,
                context.getString(R.string.channel_monitoring),
                NotificationManager.IMPORTANCE_MIN,
            ).apply { setShowBadge(false) },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.channel_alerts),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SUMMARY,
                context.getString(R.string.channel_summary),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        // The old channel carried the extra-time requests. It is gone with the feature,
        // and a channel left behind would sit in the phone's settings for ever.
        runCatching { manager.deleteNotificationChannel("requests") }
    }

    fun monitoringNotification(text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_notification)
            // The Arabic name, not app_name: the label is «تكا نت» and the notification
            // title was the Latin "Teka net" in the middle of an Arabic sentence.
            .setContentTitle(context.getString(R.string.notif_title))
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openAppIntent())
            .build()

    fun showAlert(title: String, text: String, id: Int) {
        notify(CHANNEL_ALERTS, title, text, id)
    }

    fun showRequestUpdate(title: String, text: String, id: Int) {
        notify(CHANNEL_SUMMARY, title, text, id)
    }

    /** The staged data notices: a quarter, a half and three quarters of the quota. */
    fun showQuotaStage(percent: Int) {
        showAlert(
            title = context.getString(R.string.notif_limit_stage_title),
            text = context.getString(R.string.notif_limit_stage_text, percent),
            id = NOTIFICATION_LIMIT_STAGE,
        )
    }

    /** Child phone: an app hit its own data cap, with the reason. */
    fun showAppNearLimit(appLabel: String) {
        showAlert(
            title = context.getString(R.string.notif_app_near_title),
            text = context.getString(R.string.notif_app_near_text, appLabel),
            id = NOTIFICATION_APP_BLOCKED + 256 + (appLabel.hashCode() and 0xFF),
        )
    }

    fun showAppBlocked(appLabel: String, reason: String) {
        showAlert(
            title = context.getString(R.string.notif_app_blocked_title),
            text = context.getString(R.string.notif_app_blocked_text, appLabel, reason),
            // One id per app: a shared id meant two apps hitting their cap in the same
            // check left only the last one visible.
            id = NOTIFICATION_APP_BLOCKED + (appLabel.hashCode() and 0xFF),
        )
    }

    /** Parent phone: an alert from a child device, one tap through to the app. */
    fun showParentAlert(alertId: String, title: String, text: String, addQuotaTo: String? = null): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent())
            .apply {
                if (addQuotaTo != null) {
                    val intent = android.content.Intent(context, AddQuotaReceiver::class.java)
                        .putExtra(AddQuotaReceiver.DEVICE, addQuotaTo)
                        .putExtra(AddQuotaReceiver.NOTIFICATION, alertId.hashCode())
                    val pending = android.app.PendingIntent.getBroadcast(
                        context,
                        alertId.hashCode(),
                        intent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                            android.app.PendingIntent.FLAG_IMMUTABLE,
                    )
                    addAction(
                        NotificationCompat.Action.Builder(0, context.getString(R.string.notif_add_quota), pending)
                            .setAuthenticationRequired(true)
                            .build(),
                    )
                }
            }
            .build()
        return runCatching {
            NotificationManagerCompat.from(context).notify(alertId.hashCode(), notification)
        }.isSuccess
    }

    /**
     * A newer build of this app has been published for the family.
     *
     * Nothing announced it before: a phone could sit a version behind for weeks with the
     * only sign being a screen it never opened. One notice per version, and tapping it
     * opens the app where the update lives.
     */
    fun showUpdateAvailable(versionName: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_update_title))
            .setContentText(context.getString(R.string.notif_update_text, versionName))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.notif_update_text, versionName)),
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openAppIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_UPDATE, notification)
        }
    }

    /** Parent phone: the evening summary, one tap through to the dashboard. */

    /** Parent phone: the weekly report, one tap from the report screen. */
    fun showWeeklyReport(title: String, text: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_REPORT, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            NOTIFICATION_WEEKLY_REPORT,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_WEEKLY_REPORT, notification)
        }
    }

    private fun notify(channel: String, title: String, text: String, id: Int) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent())
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CHANNEL_MONITORING = "monitoring"
        const val CHANNEL_ALERTS = "alerts"
        const val CHANNEL_SUMMARY = "summary"
        const val MONITORING_NOTIFICATION_ID = 1001
        const val NOTIFICATION_LIMIT_STAGE = 2002
        const val NOTIFICATION_APP_BLOCKED = 2004
        const val NOTIFICATION_WEEKLY_REPORT = 3001
        const val NOTIFICATION_UPDATE = 4100
    }
}
