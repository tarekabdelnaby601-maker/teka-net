package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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
                launch { cache(deviceId, settings) }
                trySend(settings)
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
    suspend fun read(familyId: String, deviceId: String): DeviceSettings? {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return null
        val snapshot = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
            .get()
            .await()
        @Suppress("UNCHECKED_CAST")
        val map = snapshot.get("settings") as? Map<String, Any?>
        if (!snapshot.exists() || map == null) return null
        val settings = DeviceSettings.fromMap(map)
        cache(deviceId, settings)
        return settings
    }

    /**
     * Keys an older build wrote for the time rules this version no longer has.
     *
     * A family that had a bedtime or a daily limit lost them silently when those features
     * were removed. This is how the phone finds out it should say so.
     */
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

    private fun cacheKey(deviceId: String): String = "settingsCache:$deviceId"

    /**
     * Parent only. Writes the settings the person actually changed, merged into the
     * document, so a save can never replace keys it did not touch.
     */
    suspend fun write(familyId: String, deviceId: String, settings: DeviceSettings) {
        auth.ensureSignedIn()
        // Diff against the document as it is now, not against a guess: with no cached copy
        // a blind diff would call every field changed and write the whole map back.
        val previous = runCatching { read(familyId, deviceId) }.getOrNull()
            ?: runCatching {
                withTimeoutOrNull(READ_TIMEOUT_MILLIS) { observe(familyId, deviceId).first() }
            }.getOrNull()
            ?: cached(deviceId)
        val changes = settings.changedFrom(previous)
        if (changes.isEmpty()) return

        // Dotted field paths, one per changed key: an update can only touch what it
        // names, so no doubt is left about whether the rest of the map survives.
        val updates = mutableMapOf<String, Any>()
        changes.forEach { (key, value) -> if (value != null) updates["settings.$key"] = value }
        updates["settingsUpdatedAt"] = FieldValue.serverTimestamp()

        firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
            .update(updates)
            .await()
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
