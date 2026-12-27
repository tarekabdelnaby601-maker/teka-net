package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.local.SettingsCodec
import com.tarek.tekanet.data.local.db.SettingsCacheEntity
import com.tarek.tekanet.data.local.db.UsageDao
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.remote.FirestorePaths
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * The settings half of a device document.
 *
 * The parent is the only writer (the rules enforce it); a device listens to its own
 * document, keeps a JSON copy for offline decisions, and applies whatever it receives.
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
    private val usageDao: UsageDao,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
) {

    /** One snapshot is written and announced at a time: see the cache write in [observe]. */
    private val snapshotMutex = kotlinx.coroutines.sync.Mutex()

    fun observe(familyId: String, deviceId: String): Flow<DeviceSettings> {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) {
            return flowOf(DeviceSettings())
        }
        val ref = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)

        return callbackFlow {
            val registration = ref.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                // A document missing from the offline cache says nothing about the rules.
                if (snapshot != null && !snapshot.exists() && snapshot.metadata.isFromCache) {
                    return@addSnapshotListener
                }
                @Suppress("UNCHECKED_CAST")
                val map = snapshot?.get("settings") as? Map<String, Any?>
                val settings = DeviceSettings.fromMap(map)
                // Cached first, then announced. The other way round, the screens' collector
                // asked the tunnel to re-derive the moment it was told, the derive read the
                // cache, and the cache still held the previous document: a block the parent
                // had just lifted stayed enforced until some later trigger derived again.
                launch {
                    // Under a lock as well as in one coroutine: two snapshots arriving
                    // together were two coroutines, and the slower cache write could land
                    // after the newer one and leave the tunnel reading an older document.
                    snapshotMutex.withLock {
                        runCatching { cache(deviceId, settings) }
                        trySend(settings)
                    }
                }
            }
            awaitClose { registration.remove() }
        }.retryWithBackoff().distinctUntilChanged()
    }

    /**
     * Reads the settings straight from the document.
     *
     * [cached] answers "what did we last see", which on a parent phone can be the defaults
     * if nothing ever listened to that document. Anything that has to act on the parent's
     * own settings (a save) uses this instead.
     */
    suspend fun read(familyId: String, deviceId: String): DeviceSettings? =
        when (val state = documentState(familyId, deviceId)) {
            is DocumentState.Settings -> state.settings
            else -> null
        }

    /**
     * What the device document really holds.
     *
     * Three states, not two: a document that exists and carries no settings yet is not a
     * document that could not be read. A child phone creates its own document when it
     * pairs and only the parent ever writes `settings` into it, so a brand-new child has a
     * readable document with no settings - and every caller that read that as "unreadable"
     * showed a red row or a card of defaults for a phone that was working.
     */
    sealed interface DocumentState {
        data class Settings(val settings: DeviceSettings) : DocumentState

        /** The document is there; the parent has not written settings into it yet. */
        data object NoSettings : DocumentState

        /** No document, or it could not be read at all. */
        data object Missing : DocumentState

        /**
         * The read came back from the offline cache and holds no document.
         *
         * [observe] already treats that as "says nothing about the rules": an empty cache
         * on a phone that has never synced looks exactly like a missing document, and
         * calling it missing made the self test report a failure over a document that was
         * there all along.
         */
        data object Unknown : DocumentState
    }

    suspend fun documentState(familyId: String, deviceId: String): DocumentState {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) {
            return DocumentState.Missing
        }
        // A read that runs out of time says nothing about the document: it is the same
        // "don't know" an offline cache gives, and calling it missing turned a slow network
        // into a red failure row.
        val snapshot = withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
            firebase.firestore()
                .collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES).document(deviceId)
                .get()
                .await()
        } ?: return DocumentState.Unknown
        if (!snapshot.exists()) {
            return if (snapshot.metadata.isFromCache) DocumentState.Unknown else DocumentState.Missing
        }
        @Suppress("UNCHECKED_CAST")
        val map = snapshot.get("settings") as? Map<String, Any?>
            ?: return DocumentState.NoSettings
        val settings = DeviceSettings.fromMap(map)
        cache(deviceId, settings)
        return DocumentState.Settings(settings)
    }

    /**
     * Keys an older build wrote for the time rules this version no longer has.
     *
     * A family that had a bedtime or a daily limit lost them silently when those features
     * were removed. This is how the phone finds out it should say so.
     */
    /** True only when the server itself handed this phone its document: not the cache. */
    suspend fun serverAnswers(familyId: String, deviceId: String): Boolean {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return false
        return runCatching {
            withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
                firebase.firestore()
                    .collection(FirestorePaths.FAMILIES).document(familyId)
                    .collection(FirestorePaths.DEVICES).document(deviceId)
                    .get(com.google.firebase.firestore.Source.SERVER)
                    .await()
                    .exists()
            } ?: false
        }.getOrDefault(false)
    }

    suspend fun legacyTimeRuleKeys(familyId: String, deviceId: String): List<String> {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return emptyList()
        val snapshot = runCatching {
            firebase.firestore()
                .collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES).document(deviceId)
                .get()
                .await()
        }.getOrNull() ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        val map = snapshot.get("settings") as? Map<String, Any?> ?: return emptyList()
        return LEGACY_TIME_KEYS.filter { key ->
            val value = map[key]
            value != null && value != false && value != 0L && value != 0 &&
                value != emptyList<Any>() && value != ""
        }
    }

    /**
     * The cached document, or null when there is none or it cannot be read.
     *
     * Distinct from [cached], which answers with an empty document for both: the tunnel
     * must keep what it holds rather than derive every rule off from a corrupt copy.
     */
    suspend fun cachedOrNull(deviceId: String): DeviceSettings? {
        usageDao.cachedSettings(deviceId)?.let { row ->
            com.tarek.tekanet.data.local.SettingsCodec.decodeOrNull(row.payload)?.let { return it }
        }
        val stored = runCatching { preferences.settingsCache(deviceId) }.getOrNull()
        if (!stored.isNullOrBlank()) {
            com.tarek.tekanet.data.local.SettingsCodec.decodeOrNull(stored)?.let { return it }
        }
        return null
    }

    suspend fun cached(deviceId: String): DeviceSettings {
        usageDao.cachedSettings(deviceId)?.let { row ->
            runCatching { SettingsCodec.decode(row.payload) }.getOrNull()?.let { return it }
        }
        // The database is wiped by a schema migration, and the tunnel seeds from this
        // cache: after an app update the cut was off until Firestore answered. DataStore
        // is not touched by that migration, so the last copy lives there too.
        val stored = runCatching { preferences.settingsCache(deviceId) }.getOrNull()
        if (!stored.isNullOrBlank()) {
            runCatching { SettingsCodec.decode(stored) }.getOrNull()?.let { return it }
        }
        return DeviceSettings()
    }

    private suspend fun cache(deviceId: String, settings: DeviceSettings) {
        val payload = SettingsCodec.encode(settings)
        runCatching {
            usageDao.cacheSettings(
                SettingsCacheEntity(
                    deviceId = deviceId,
                    payload = payload,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        runCatching { preferences.setSettingsCache(deviceId, payload) }
    }

    /**
     * Parent only. Writes the settings the person actually changed, merged into the
     * document, so a save can never replace keys it did not touch.
     */
    suspend fun write(
        familyId: String,
        deviceId: String,
        settings: DeviceSettings,
        /**
         * The keys this screen changed. Null means "work them out", which is only right for
         * a caller that wrote the whole document on purpose (the guided test). A screen
         * that holds a copy from the moment it opened must pass its own keys: otherwise it
         * writes its stale value of every key another screen changed in between.
         */
        changedKeys: Set<String>? = null,
    ) {
        auth.ensureSignedIn()
        val document = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)

        // A transaction, so the comparison is against the document as it is at write time.
        // Reading first and diffing afterwards meant a screen opened minutes ago wrote its
        // stale copy of every key back over whatever the other screen had just changed.
        firebase.firestore().runTransaction { transaction ->
            val snapshot = transaction.get(document)
            val current = runCatching {
                @Suppress("UNCHECKED_CAST")
                DeviceSettings.fromMap(snapshot.get("settings") as? Map<String, Any?> ?: emptyMap())
            }.getOrNull()
            // No readable base means nothing is known to be unchanged: write every key the
            // caller holds rather than guessing which ones moved. The rule itself lives in
            // fieldsToWrite so a test can hold it without a Firestore document.
            val changes = SettingsWrite.fieldsToWrite(settings, current, changedKeys)
            if (changes.isNotEmpty()) {
                val updates = mutableMapOf<String, Any>()
                changes.forEach { (key, value) -> if (value != null) updates["settings.$key"] = value }
                updates["settingsUpdatedAt"] = FieldValue.serverTimestamp()
                transaction.update(document, updates)
            }
            null
        }.await()
    }

    private companion object {
        const val READ_TIMEOUT_MILLIS = 5_000L

        /** Written by builds before 0.9.14, read by nothing since. */
        val LEGACY_TIME_KEYS = listOf(
            "dailyLimitMinutes",
            "bedtimeEnabled",
            "bedtimeStart",
            "bedtimeEnd",
            "sleepStart",
            "sleepEnd",
            "schedules",
            "studyMode",
            "screenOffBlock",
        )
    }
}
