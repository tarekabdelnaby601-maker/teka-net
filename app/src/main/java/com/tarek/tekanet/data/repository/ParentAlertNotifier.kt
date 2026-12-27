package com.tarek.tekanet.data.repository

import android.content.Context
import com.tarek.tekanet.R
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.DeviceAlert
import com.tarek.tekanet.notifications.AlertText
import com.tarek.tekanet.notifications.Notifications
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

/**
 * Posts parent notifications for device alerts that have not been announced yet.
 *
 * One implementation, two callers: the in-process watcher while the app is open, and the
 * 15-minute worker when it is not. Both share the same persisted marker, so neither
 * double-posts and neither replays an old alert after a restart.
 */
@Singleton
class ParentAlertNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val alertRepository: AlertRepository,
    private val notifications: Notifications,
    private val preferences: AppPreferences,
) {

    /** The live stream the in-process watcher uses. */
    fun alertFlow(familyId: String) = alertRepository.observeRecent(familyId)

    /**
     * One poster at a time.
     *
     * The in-process watcher and the fifteen-minute worker both call this in the same
     * process, and read-then-write on the marker was not atomic: when they overlapped the
     * parent was posted the same alerts twice.
     */
    private val posting = kotlinx.coroutines.sync.Mutex()

    suspend fun notifyUnseen(familyId: String, alerts: List<DeviceAlert>? = null): Int =
        posting.withLock { notifyUnseenLocked(familyId, alerts) }

    private suspend fun notifyUnseenLocked(familyId: String, alerts: List<DeviceAlert>?): Int {
        // The marker is the time of the newest alert already posted, not an id: an id
        // comparison would call every older alert "unseen" on the next run and post it
        // again, which is exactly the double-post this class exists to prevent.
        val lastPostedAt = preferences.marker(KEY_LAST_POSTED_AT)?.toLongOrNull() ?: 0L
        val list = alerts
            // A server read, not the first emission of a listener: that first emission is
            // the local cache, so the worker only ever saw alerts this phone already had.
            // Read from the marker, not the newest fifty: every run re-read the whole
            // recent list and then threw nearly all of it away.
            ?: runCatching {
                if (lastPostedAt > 0L) {
                    alertRepository.fetchSince(familyId, lastPostedAt)
                } else {
                    // No marker yet: one document is enough to start it at the newest.
                    alertRepository.fetchRecent(familyId, limit = 1)
                }
            }.getOrDefault(emptyList())
        if (list.isEmpty()) {
            // A family with no alerts yet still needs its starting line, or the first alert
            // it ever got was taken as that line and never shown.
            if (lastPostedAt <= 0L) {
                preferences.setMarker(
                    KEY_LAST_POSTED_AT,
                    (com.tarek.tekanet.core.TrustedClock.now() - BASELINE_SLACK_MILLIS).toString(),
                )
            }
            return 0
        }

        if (lastPostedAt <= 0L) {
            // First run on a family that already has history: the marker starts at the
            // newest alert instead of at zero, or a parent joining today had the whole
            // backlog posted three at a time for hours.
            val newest = list.maxOfOrNull { it.createdAt } ?: 0L
            if (newest > 0L) {
                preferences.setMarker(KEY_LAST_POSTED_AT, newest.toString())
                return 0
            }
        }
        // createdAt <= 0 is a document whose server timestamp has not landed yet: skip it
        // this time rather than treat it as ancient, the next snapshot carries the real time.
        val unseen = list.filter { it.createdAt > 0L && it.createdAt > lastPostedAt }
            .sortedBy { it.createdAt }
        if (unseen.isEmpty()) return 0

        var newestPosted = lastPostedAt
        unseen.take(MAX_PER_RUN).forEach { alert ->
            // Every alert in this batch is posted on its own, routine ones included. They
            // used to be collapsed into one notification that showed only the newest of
            // them, and the marker then moved past the ones nobody had seen: a routine
            // event could be skipped for good. A burst larger than MAX_PER_RUN is still
            // delivered over the following runs.
            val posted = notifications.showParentAlert(
                alertId = alert.id,
                // The device it came from, not the channel name: every alert was titled
                // the same, so the shade could not tell one kind from another.
                // The same name the body uses, not the channel's: a blank device name
                // titled the notification "التنبيهات" while the body said "جهاز بدون اسم".
                title = alert.deviceName.ifBlank { context.getString(R.string.device_unnamed) },
                // The title above is the device name: the body must not start with it.
                text = AlertText.describe(context, alert, nameInTitle = true),
                addQuotaTo = alert.deviceId.takeIf {
                    alert.kind == com.tarek.tekanet.data.model.AlertKind.QUOTA_EXHAUSTED
                },
            )
            // Only past an alert that was really posted. With notifications off the post
            // was skipped and the marker still moved, so those alerts were never announced
            // even after the parent turned notifications back on.
            if (posted) newestPosted = alert.createdAt
        }

        // The marker moves only as far as what was actually posted, so a burst of more
        // than three alerts is delivered over the following runs instead of being skipped.
        if (newestPosted > lastPostedAt) {
            preferences.setMarker(KEY_LAST_POSTED_AT, newestPosted.toString())
        }
        return unseen.size
    }

    companion object {
        private const val KEY_LAST_POSTED_AT = "lastAlertAt"
        private const val MAX_PER_RUN = 3
        private const val BASELINE_SLACK_MILLIS = 10L * 60L * 1000L
    }
}
