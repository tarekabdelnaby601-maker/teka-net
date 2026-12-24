package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.FieldValue
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.model.CommandType
import com.tarek.tekanet.data.model.DeviceCommand
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.remote.FirestorePaths
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/** One-shot instructions from the parent: sync now, reload settings. */
@Singleton
class CommandRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
) {

    private fun collection(familyId: String, deviceId: String) = firebase.firestore()
        .collection(FirestorePaths.FAMILIES).document(familyId)
        .collection(FirestorePaths.DEVICES).document(deviceId)
        .collection(FirestorePaths.COMMANDS)

    suspend fun send(
        familyId: String,
        deviceId: String,
        type: CommandType,
        payload: Map<String, Any?> = emptyMap(),
    ) {
        auth.ensureSignedIn()
        collection(familyId, deviceId).add(
            mapOf(
                "type" to type.wire,
                "payload" to payload,
                "consumed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    /** Device side: only the commands still waiting for it. */
    fun observePending(familyId: String, deviceId: String): Flow<List<DeviceCommand>> {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return flowOf(emptyList())
        return callbackFlow {
            val registration = collection(familyId, deviceId)
                .whereEqualTo("consumed", false)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    val commands = snapshot?.documents.orEmpty().mapNotNull { document ->
                        val type = CommandType.fromWire(document.getString("type"))
                        // A command this build no longer knows (an old parent's lockNow)
                        // is ignored. It is not deleted: the rules let only a parent
                        // delete a command, so a delete from here is refused and retried
                        // for ever, which is worse than one stale document.
                        if (type == null) return@mapNotNull null
                        @Suppress("UNCHECKED_CAST")
                        val payload = document.get("payload") as? Map<String, Any?> ?: emptyMap()
                        DeviceCommand(
                            id = document.id,
                            type = type,
                            payload = payload,
                            consumed = document.getBoolean("consumed") ?: false,
                        )
                    }
                    trySend(commands)
                }
            awaitClose { registration.remove() }
        }.retryWithBackoff()
    }

    /**
     * Marks a command consumed and then deletes it.
     *
     * Marking alone left every command ever sent in the family's collection for ever, read
     * by a listener on every check. The document is deleted once the consumed update is
     * observed, so nothing accumulates and no device sees it again.
     */
    suspend fun consume(familyId: String, deviceId: String, commandId: String) {
        val document = collection(familyId, deviceId).document(commandId)
        runCatching {
            document.update(
                mapOf(
                    "consumed" to true,
                    "consumedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        runCatching { document.delete().await() }
    }
}
