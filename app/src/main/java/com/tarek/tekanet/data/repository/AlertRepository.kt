package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.model.AlertKind
import com.tarek.tekanet.data.model.DeviceAlert
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.remote.FirestorePaths
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/** Alerts a device reports about itself; the parent reads them. */
@Singleton
class AlertRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
) {

    private fun collection(familyId: String) = firebase.firestore()
        .collection(FirestorePaths.FAMILIES).document(familyId)
        .collection(FirestorePaths.ALERTS)

    /**
     * Reports one alert from this phone.
     *
     * The owner is read from the signed-in session here rather than passed in: the rules
     * require the document's ownerUid to equal the caller's uid, and a caller that passed
     * a device id instead would have every alert silently rejected.
     */
    suspend fun report(
        familyId: String,
        deviceId: String,
        deviceName: String,
        kind: AlertKind,
        detail: String,
    ) {
        if (!firebase.isConfigured || familyId.isBlank()) return
        val ownerUid = auth.ensureSignedIn()
        collection(familyId).add(
            mapOf(
                "deviceId" to deviceId,
                // Clamped by UTF-8 BYTES, not characters: an Arabic letter is two bytes, so
                // a name of 31 characters could pass a 60-character clamp and still be over
                // a 60-byte rule, and a refused write is a notice the parent never gets.
                // Clamping by bytes is correct whichever way rules size() counts.
                "deviceName" to deviceName.clampedToBytes(60),
                "ownerUid" to ownerUid,
                "kind" to kind.wire,
                "detail" to detail.clampedToBytes(600),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    /** The longest prefix of this string that fits in [maxBytes] when encoded as UTF-8. */
    private fun String.clampedToBytes(maxBytes: Int): String {
        val bytes = toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return this
        var end = length
        while (end > 0 && substring(0, end).toByteArray(Charsets.UTF_8).size > maxBytes) end--
        return substring(0, end)
    }

    /**
     * One read from the server, for a worker.
     *
     * `observeRecent(...).first()` returns the first emission of a snapshot listener, which
     * is the local cache: a worker that took it saw only what this phone already had, so a
     * parent's alerts stopped arriving once the app was closed.
     */
    suspend fun fetchRecent(familyId: String, limit: Long = 50): List<DeviceAlert> =
        read(familyId, limit) { it.orderBy("createdAt", Query.Direction.DESCENDING) }

    /**
     * Only the alerts newer than [since], for the 15-minute worker.
     *
     * The worker read the newest fifty every run - about four thousand eight hundred
     * documents a day, almost all of them already announced. A range on the same field it
     * orders by needs no composite index, so this stays inside the free tier's rules.
     */
    suspend fun fetchSince(familyId: String, since: Long, limit: Long = 20): List<DeviceAlert> =
        read(familyId, limit) {
            // A plain Date, which the SDK stores as a Timestamp: the same field the
            // documents already hold, without a second timestamp type in this file.
            it.whereGreaterThan("createdAt", java.util.Date(since))
                .orderBy("createdAt", Query.Direction.DESCENDING)
        }

    private suspend fun read(
        familyId: String,
        limit: Long,
        shape: (Query) -> Query,
    ): List<DeviceAlert> {
        if (!firebase.isConfigured || familyId.isBlank()) return emptyList()
        return runCatching {
            shape(collection(familyId))
                .limit(limit)
                .get()
                .await()
                .documents
                .mapNotNull { document ->
                    DeviceAlert(
                        id = document.id,
                        deviceId = document.getString("deviceId") ?: return@mapNotNull null,
                        deviceName = document.getString("deviceName").orEmpty(),
                        ownerUid = document.getString("ownerUid").orEmpty(),
                        kind = AlertKind.fromWire(document.getString("kind")),
                        detail = document.getString("detail").orEmpty(),
                        createdAt = document.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                    )
                }
        }.getOrDefault(emptyList())
    }

    fun observeRecent(familyId: String, limit: Long = 50): Flow<List<DeviceAlert>> {
        if (!firebase.isConfigured || familyId.isBlank()) return flowOf(emptyList())
        return callbackFlow {
            // Newest first, ordered by the server, with a single field so no composite
            // index is needed. The limit keeps the read bounded on a long-lived family.
            val registration = collection(familyId)
                // Newest first on the server: an unordered limit(50) froze the dashboard
                // as soon as a family had more than fifty alerts.
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    val alerts = snapshot?.documents.orEmpty().mapNotNull { document ->
                        DeviceAlert(
                            id = document.id,
                            deviceId = document.getString("deviceId") ?: return@mapNotNull null,
                            deviceName = document.getString("deviceName").orEmpty(),
                            ownerUid = document.getString("ownerUid").orEmpty(),
                            kind = AlertKind.fromWire(document.getString("kind")),
                            detail = document.getString("detail").orEmpty(),
                            createdAt = document.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                        )
                    }.sortedByDescending { it.createdAt }.take(20)
                    trySend(alerts)
                }
            awaitClose { registration.remove() }
        }.retryWithBackoff()
    }
}
