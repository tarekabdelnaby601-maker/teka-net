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
    val session: Flow<LocalSession> = prefs.session

    suspend fun current(): LocalSession = prefs.currentSession()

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
