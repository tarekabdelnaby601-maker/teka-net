package com.tarek.tekanet.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tarek.tekanet.R
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.AppRollup
import com.tarek.tekanet.domain.Dates
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.notifications.Notifications
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * The weekly report that arrives on its own, on the parent phone.
 *
 * It builds the same numbers the report screen shows (this week, last week, top app per
 * device) and posts one notification. Tapping it opens the report screen.
 */
class WeeklyReportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerEntryPoint {
        fun sessionRepository(): SessionRepository
        fun familyRepository(): FamilyRepository
        fun usageRepository(): UsageRepository
        fun notifications(): Notifications
    }

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(applicationContext, WorkerEntryPoint::class.java)
        val session = runCatching { entry.sessionRepository().current() }.getOrNull() ?: return Result.success()
        if (!session.isParent) return Result.success()
        val familyId = session.familyId ?: return Result.success()

        return runCatching {
            val devices = entry.familyRepository().fetchDevicesOnce(familyId)
            val thisWeekFrom = Dates.daysAgoKey(6)
            val lastWeekFrom = Dates.daysAgoKey(13)

            val lines = devices.mapNotNull { device ->
                val days: List<UsageDay> = entry.usageRepository()
                    .fetchRecent(
                        familyId, device.deviceId, 14, lastWeekFrom,
                        source = com.google.firebase.firestore.Source.SERVER,
                    )
                if (days.isEmpty()) return@mapNotNull null
                val thisWeekDays = days.filter { it.date >= thisWeekFrom }
                val lastWeekDays = days.filter { it.date < thisWeekFrom }
                val thisWeek = thisWeekDays.sumOf { it.totalBytes }
                val lastWeek = lastWeekDays.sumOf { it.totalBytes }
                // No document in a week is not a week of zero: the line says so.
                val thisWeekText = if (thisWeekDays.isEmpty()) {
                    applicationContext.getString(R.string.report_not_measured)
                } else {
                    Size.format(applicationContext, thisWeek)
                }
                val lastWeekText = if (lastWeekDays.isEmpty()) {
                    applicationContext.getString(R.string.report_not_measured)
                } else {
                    Size.format(applicationContext, lastWeek)
                }
                val top = AppRollup.topApps(days.filter { it.date >= thisWeekFrom }, 1).firstOrNull()
                // Names typed on a phone land in an Arabic sentence: isolated, or a
                // Latin device or app name reorders the words around it.
                val line = applicationContext.getString(
                    R.string.report_line,
                    com.tarek.tekanet.core.Bidi.isolate(device.displayName),
                    thisWeekText,
                    lastWeekText,
                )
                val counted = if (thisWeekDays.size < 7 || lastWeekDays.size < 7) {
                    " (" + applicationContext.getString(
                        R.string.report_days, thisWeekDays.size, lastWeekDays.size,
                    ) + ")"
                } else {
                    ""
                }
                if (top != null) {
                    line + counted + " · " + applicationContext.getString(
                        R.string.report_line_top,
                        com.tarek.tekanet.core.Bidi.isolate(top.label),
                    )
                } else {
                    line + counted
                }
            }

            if (lines.isNotEmpty()) {
                entry.notifications().showWeeklyReport(
                    title = applicationContext.getString(R.string.report_notification_title),
                    text = lines.joinToString("\n"),
                )
            }
            Result.success()
        }.getOrElse { Result.retry() }
    }
}
