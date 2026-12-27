package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.FieldValue
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.remote.FirestorePaths
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/**
 * The apps the child himself cut off: kept on his phone and mirrored to one small
 * document so the parent can see them.
 *
 * This is deliberately not part of the settings document. Settings belong to the parent,
 * and a child must never be able to write there. The phone's own list is what the tunnel
 * enforces (it works offline); the document is the copy the parent reads.
 */
@Singleton
class ChildBlockRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
) {

    private fun doc(familyId: String, deviceId: String) = firebase.firestore()
        .collection(FirestorePaths.FAMILIES).document(familyId)
        .collection(FirestorePaths.DEVICES).document(deviceId)
        .collection(FirestorePaths.SELF).document(BLOCKED)

    /**
     * The child's own block list, for the parent's device screen.
     *
     * Null when it could not be read: an unreadable list is not an empty one, and the
     * parent's screen says which it is.
     */
    suspend fun fetch(familyId: String, deviceId: String): List<String>? = runCatching {
        val snapshot = doc(familyId, deviceId).get().await()
        @Suppress("UNCHECKED_CAST")
        val apps = snapshot.get("blockedApps") as? List<String>
        // Older builds wrote the same list under "apps", and the rules still accept it: read
        // only blockedApps and their phones looked as if they had cut nothing off.
        @Suppress("UNCHECKED_CAST")
        val legacy = snapshot.get("apps") as? List<String>
        apps ?: legacy.orEmpty()
    }.getOrNull()

    /**
     * Kept for the family's copy of this phone's own blocks.
     *
     * Nothing reads it today, and the doc's shape is the one the rules validate. It is
     * written only from the child's own block path, once per change, so it is a record the
     * parent's screens can start reading without a new schema.
     */
    suspend fun publish(familyId: String, deviceId: String, apps: Set<String>) {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return
        auth.ensureSignedIn()
        doc(familyId, deviceId).set(
            mapOf(
                "blockedApps" to apps.toList(),
                "updatedAt" to System.currentTimeMillis(),
            ),
        ).await()
    }

    private companion object {
        const val BLOCKED = "blocked"
    }
}
