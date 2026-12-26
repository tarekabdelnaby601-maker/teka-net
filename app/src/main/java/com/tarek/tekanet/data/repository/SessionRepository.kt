package com.tarek.tekanet.data.repository

import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.LocalSession
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * The single place that decides what this phone is.
 *
 * The role is written exactly twice in the app's life: when a family is created here
 * (parent) and when a pairing code is accepted (child). No screen can flip it, and the
 * Firestore rules refuse a role change from a device.
 */
@Singleton
class SessionRepository @Inject constructor(
    private val prefs: AppPreferences,
) {
    val session: Flow<LocalSession> =
        kotlinx.coroutines.flow.combine(prefs.session, prefs.previewChild) { session, preview ->
            previewed(session, preview)
        }

    suspend fun current(): LocalSession =
        previewed(prefs.currentSession(), prefs.previewChildEnabled())

    /**
     * True only when this phone is really the child: the preview does not count.
     *
     * The preview runs the child's screens on the parent's phone. The tunnel, the monitoring
     * service and the inventory publisher read the role, and acting on the preview started a
     * service on the parent's phone and published the parent's app list over its own device
     * record.
     */
    suspend fun isReallyChild(): Boolean = prefs.currentSession().isChild

    /** True only when this phone is really the parent: the preview does not count. */
    suspend fun isReallyParent(): Boolean = !prefs.currentSession().isChild

    /**
     * Child mode on the parent's own phone.
     *
     * A preview, not a change of role: the stored role, the family and the device document
     * are untouched, so nothing in Firestore moves and turning it off restores the parent
     * side exactly. Only a phone that owns a family can be previewed, so a child phone has
     * no switch to find.
     */
    private fun previewed(session: LocalSession, preview: Boolean): LocalSession =
        if (preview && session.isParent) {
            session.copy(role = com.tarek.tekanet.data.model.DeviceRole.CHILD)
        } else {
            session
        }

    suspend fun previewChildEnabled(): Boolean = prefs.previewChildEnabled()

    /**
     * Whether this phone is previewing the child side, and so must not publish child data.
     *
     * The preview runs on the parent's own device record. Publishing a child's block list
     * onto that record would put a child's numbers on the parent's phone in every screen
     * that reads it, which is the kind of wrong number this app must not show. The blocks
     * themselves are local, which is where the tunnel reads them anyway.
     */
    suspend fun childDataMustNotBePublished(): Boolean = prefs.previewChildEnabled()

    suspend fun setPreviewChild(enabled: Boolean) = prefs.setPreviewChild(enabled)

    suspend fun deviceId(): String = prefs.deviceId()

    suspend fun completeParentSetup(familyId: String, familyName: String, deviceLabel: String) {
        prefs.setParent(familyId = familyId, familyName = familyName, deviceLabel = deviceLabel)
    }

    suspend fun completeChildSetup(familyId: String, familyName: String, deviceLabel: String) {
        prefs.setChild(familyId = familyId, familyName = familyName, deviceLabel = deviceLabel)
    }

    suspend fun clearLocalState() {
        prefs.clearAll()
    }
}
