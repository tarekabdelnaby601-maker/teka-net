package com.tarek.tekanet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.tarek.tekanet.MainActivity
import com.tarek.tekanet.R
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.local.SettingsCodec
import com.tarek.tekanet.data.local.db.UsageDao
import com.tarek.tekanet.data.local.db.isCurrentToday
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.Size
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Home-screen widget on the parent phone: today's usage and what is left of the quota.
 *
 * The system refreshes it every 30 minutes (`updatePeriodMillis`), the floor the platform
 * allows, so it cannot become a battery drain. Tapping it opens the app. No service, no
 * wake lock, no polling.
 */
class UsageWidgetProvider : AppWidgetProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun sessionRepository(): SessionRepository
        fun usageDao(): UsageDao
        fun appPreferences(): AppPreferences
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // Keeps the process alive until the reads finish.
        val pending = goAsync()
        val jobs = appWidgetIds.map { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, baseViews(context))
            refresh(context, appWidgetManager, widgetId)
        }
        CoroutineScope(Dispatchers.IO).launch {
            jobs.forEach { it.join() }
            pending?.finish()
        }
    }

    private fun baseViews(context: Context): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_usage).apply {
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            setOnClickPendingIntent(R.id.widget_root, open)
            // Isolation marks around a Latin app name inside an Arabic layout.
            setTextViewText(R.id.widget_title, "\u2066" + context.getString(R.string.app_name) + "\u2069")
        }

    private fun refresh(context: Context, manager: AppWidgetManager, widgetId: Int): kotlinx.coroutines.Job =
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val entry = runCatching {
                EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
            }.getOrNull() ?: return@launch

            runCatching {
                val views = baseViews(context)
                // The numbers in this widget are this phone's own tables, which only a
                // monitored phone fills. On the parent's phone it could only ever show 0,
                // so it says what it is instead of lying with a zero.
                val session = runCatching { entry.sessionRepository().current() }.getOrNull()
                // The preview is not the role: it drew the parent's own numbers in the
                // child's template.
                if (session == null || !entry.sessionRepository().isReallyChild()) {
                    views.setTextViewText(R.id.widget_usage, context.getString(R.string.widget_usage_na))
                    views.setTextViewText(R.id.widget_quota, context.getString(R.string.widget_parent_body))
                    manager.updateAppWidget(widgetId, views)
                    return@runCatching
                }
                // The number keeps its label: the bare app name left it saying nothing
                // about what it counted.
                views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_today_title))
                val dao = entry.usageDao()
                val day = dao.day(session.deviceId, com.tarek.tekanet.core.TrustedClock.dayKey())
                val settings = dao.cachedSettings(session.deviceId)
                    ?.let { SettingsCodec.decode(it.payload) }

                // A day with no row is a day this phone did not report: "0 بايت" was a
                // measurement the app never made. A row that is hours old is not today
                // either: every parent screen shows a dash for the same row, so the widget
                // was the one place a three-hour-old number read as this morning's.
                views.setTextViewText(
                    R.id.widget_usage,
                    // A day with no row is not a dash with no meaning: it says it was not
                    // measured, the same way the app does.
                    day?.takeIf { it.isCurrentToday() }
                        ?.let { Size.format(context, it.wifiBytes) }
                        ?: context.getString(R.string.widget_day_unknown),
                )

                // The month, from the counter the phone publishes - not today's bytes
                // subtracted from a monthly quota, which reset at midnight and always
                // overstated what was left.
                val thisMonth = com.tarek.tekanet.core.TrustedClock.monthKey()
                // Two markers, and the number only counts under the key it was written
                // with: the pair is written number-first, key-last, so a torn write shows
                // unknown rather than last month's figure as this month's.
                val storedMonth = entry.appPreferences().marker("monthKey")
                val monthBytes = entry.appPreferences().marker("monthBytes")?.toLongOrNull()
                    ?.takeIf { storedMonth == thisMonth }
                // The per-feature switch decides: a widget switched off in the app was
                // still drawing the month as if it were on.
                val widgetOn = settings == null || com.tarek.tekanet.domain.features.FeatureFlags
                    .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.WIDGET)
                // The feature switch, not the stored field: with the quota switched off the
                // parent's and the child's screens both said so and this kept showing
                // «فاضل X من الحصة».
                val quotaOn = widgetOn && settings != null &&
                    com.tarek.tekanet.domain.features.FeatureFlags.quotaOn(settings)
                val totalMb = if (quotaOn) settings?.let { com.tarek.tekanet.domain.DailyQuota.monthLimitMb(it) } ?: 0 else 0
                val usedMb = (monthBytes ?: 0L) / (1_000_000.0)
                // Unknown is not zero: with no counter published the line says so
                // instead of showing the whole quota as still available.
                val quotaText = if (!widgetOn) {
                    context.getString(R.string.widget_off_by_parent)
                } else if (monthBytes == null || settings == null) {
                    // No cached settings is an empty cache, not a quota switched off: the
                    // widget told the parent the quota was off for a family that has one.
                    context.getString(R.string.widget_quota_unknown)
                } else if (totalMb > 0) {
                    context.getString(
                        R.string.widget_quota_value,
                        Size.format(
                            context,
                            ((totalMb - usedMb).coerceAtLeast(0.0) * 1_000_000).toLong(),
                        ),
                    )
                } else if (quotaOn) {
                    context.getString(R.string.widget_quota_unset)
                } else {
                    // Switched off is the parent's choice, not a quota nobody set.
                    context.getString(R.string.widget_quota_off)
                }
                views.setTextViewText(R.id.widget_quota, quotaText)
                manager.updateAppWidget(widgetId, views)
            }
        }
}
