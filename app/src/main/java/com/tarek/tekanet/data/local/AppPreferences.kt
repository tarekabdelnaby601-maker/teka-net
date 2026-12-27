package com.tarek.tekanet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.model.LocalSession
import com.tarek.tekanet.data.model.PinRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "tekanet_prefs")

/**
 * Local, device-only state: who this phone is, which family it belongs to, and the
 * parent PIN hash. None of it is synced anywhere.
 */
@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val deviceIdMutex = Mutex()

    @Volatile
    private var childBlockedLost: Boolean = false

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_LABEL = stringPreferencesKey("device_label")
        val ROLE = stringPreferencesKey("role")
        val FAMILY_ID = stringPreferencesKey("family_id")
        val FAMILY_NAME = stringPreferencesKey("family_name")
        /**
         * How many dated keys are kept: a couple of months of daily flags, with room to
         * spare. Only dated keys are capped. A cap on everything would one day evict the
         * child's own block list, and a block that quietly disappears is worse than no
         * block at all.
         */
        const val MAX_DATED_MARKERS = 80
        const val MAX_SETTINGS_CACHES = 4
        const val MARKER_PER_APP_BLOCKED = "perAppBlocked"

        /**
         * The child's own block list. A DataStore key, not a string: it is indexed into
         * the preferences map, so it has to be a Preferences.Key like its neighbours.
         */
        val CHILD_BLOCKED = stringPreferencesKey("child_blocked")

        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")

        /**
         * The app's own lock, which is a different thing from the parent's code above.
         *
         * Its own keys on purpose: the code locks the parent's screens inside the app, and
         * this locks the app itself before anything is drawn. Neither replaces the other,
         * and turning one off must never clear the other.
         */
        /**
         * What the link mail that is on its way is for, and the address it went to.
         *
         * Kept here because the mail is opened minutes later, possibly in a new process: a
         * field in memory would have forgotten both by then, and a link with no address
         * cannot be completed.
         */
        val EMAIL_LINK_PURPOSE = stringPreferencesKey("email_link_purpose")
        val EMAIL_LINK_SENT_AT = longPreferencesKey("email_link_sent_at")
        val EMAIL_LINK_ADDRESS = stringPreferencesKey("email_link_address")

        val APP_LOCK_FAILURES = intPreferencesKey("app_lock_failures")
        val APP_LOCK_BLOCKED_UNTIL = longPreferencesKey("app_lock_blocked_until")
        val APP_LOCK_HASH = stringPreferencesKey("app_lock_hash")
        val APP_LOCK_SALT = stringPreferencesKey("app_lock_salt")
        val ACTIVE_PAIRING_CODE = stringPreferencesKey("active_pairing_code")
        val MARKERS = stringPreferencesKey("markers")
        val LAST_VALUES = stringPreferencesKey("last_values")
        val DATA_NOTICES = booleanPreferencesKey("limit_alerts")
        /** The last settings document per device, outside the marker store on purpose. */
        val SETTINGS_CACHE = stringPreferencesKey("settings_cache")
        /** Today's per-app limit blocks: a date and a list, its own key. */
        val PER_APP_BLOCKED = stringPreferencesKey("per_app_blocked")

        /**
         * Child mode on the parent's own phone, for trying the child side without a second
         * device. Local to this phone: nothing about the family, the account or the role in
         * Firestore changes, and turning it off puts the phone back exactly as it was.
         */
        val PREVIEW_CHILD = booleanPreferencesKey("preview_child_mode")
    }

    val session: Flow<LocalSession> = context.dataStore.data.map { it.toSession() }

    /**
     * Whether a password is set, as a stream.
     *
     * The gate in MainActivity used to read this once per launch, so a password switched on
     * while the app was open left the app open to anyone until it was relaunched.
     */
    val appLockEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.APP_LOCK_HASH] != null && prefs[Keys.APP_LOCK_SALT] != null
    }

    suspend fun currentSession(): LocalSession = context.dataStore.data.first().toSession()

    /**
     * The stable id of this phone. Generated once and reused, so a paired device keeps
     * the same Firestore document across app updates.
     */
    suspend fun deviceId(): String = deviceIdMutex.withLock {
        val existing = context.dataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return@withLock existing
        val generated = UUID.randomUUID().toString()
        context.dataStore.edit { it[Keys.DEVICE_ID] = generated }
        generated
    }

    suspend fun setDeviceLabel(label: String) {
        context.dataStore.edit { it[Keys.DEVICE_LABEL] = label }
    }

    suspend fun setParent(familyId: String, familyName: String, deviceLabel: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ROLE] = DeviceRole.PARENT.wire
            prefs[Keys.FAMILY_ID] = familyId
            prefs[Keys.FAMILY_NAME] = familyName
            prefs[Keys.DEVICE_LABEL] = deviceLabel
        }
    }

    suspend fun setChild(familyId: String, familyName: String, deviceLabel: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ROLE] = DeviceRole.CHILD.wire
            prefs[Keys.FAMILY_ID] = familyId
            prefs[Keys.FAMILY_NAME] = familyName
            prefs[Keys.DEVICE_LABEL] = deviceLabel
        }
    }

    suspend fun removePin() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.PIN_HASH)
            prefs.remove(Keys.PIN_SALT)
        }
    }

    suspend fun savePin(hash: String, salt: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PIN_HASH] = hash
            prefs[Keys.PIN_SALT] = salt
        }
    }

    suspend fun pin(): PinRecord? {
        val prefs = context.dataStore.data.first()
        val hash = prefs[Keys.PIN_HASH] ?: return null
        val salt = prefs[Keys.PIN_SALT] ?: return null
        return PinRecord(hash = hash, salt = salt)
    }

    suspend fun emailLink(): Pair<String, String>? {
        val prefs = context.dataStore.data.first()
        val purpose = prefs[Keys.EMAIL_LINK_PURPOSE] ?: return null
        val address = prefs[Keys.EMAIL_LINK_ADDRESS] ?: return null
        return purpose to address
    }

    suspend fun setEmailLink(purpose: String, address: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.EMAIL_LINK_PURPOSE] = purpose
            prefs[Keys.EMAIL_LINK_ADDRESS] = address
            prefs[Keys.EMAIL_LINK_SENT_AT] = com.tarek.tekanet.core.TrustedClock.now()
        }
    }

    /**
     * When the waiting link mail was asked for, or null when it predates the stamp.
     *
     * A request that never expires can be spent days later, by a mail the person has
     * long forgotten about.
     */
    suspend fun emailLinkSentAt(): Long? {
        val prefs = context.dataStore.data.first()
        return prefs[Keys.EMAIL_LINK_SENT_AT]
    }

    suspend fun clearEmailLink() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.EMAIL_LINK_PURPOSE)
            prefs.remove(Keys.EMAIL_LINK_ADDRESS)
            prefs.remove(Keys.EMAIL_LINK_SENT_AT)
        }
    }

    /** The app lock's own hash, or null when the lock is off. */
    /** Consecutive wrong app-lock passwords, and when the next try is allowed. */
    suspend fun appLockFailures(): Int {
        val prefs = context.dataStore.data.first()
        return prefs[Keys.APP_LOCK_FAILURES] ?: 0
    }

    suspend fun appLockBlockedUntil(): Long {
        val prefs = context.dataStore.data.first()
        return prefs[Keys.APP_LOCK_BLOCKED_UNTIL] ?: 0L
    }

    suspend fun noteAppLockFailure(count: Int, blockedUntil: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_FAILURES] = count
            prefs[Keys.APP_LOCK_BLOCKED_UNTIL] = blockedUntil
        }
    }

    suspend fun clearAppLockFailures() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.APP_LOCK_FAILURES)
            prefs.remove(Keys.APP_LOCK_BLOCKED_UNTIL)
        }
    }

    suspend fun appLock(): PinRecord? {
        val prefs = context.dataStore.data.first()
        val hash = prefs[Keys.APP_LOCK_HASH] ?: return null
        val salt = prefs[Keys.APP_LOCK_SALT] ?: return null
        return PinRecord(hash = hash, salt = salt)
    }

    suspend fun saveAppLock(hash: String, salt: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_HASH] = hash
            prefs[Keys.APP_LOCK_SALT] = salt
        }
    }

    suspend fun removeAppLock() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.APP_LOCK_HASH)
            prefs.remove(Keys.APP_LOCK_SALT)
        }
    }

    suspend fun activePairingCode(): String? = context.dataStore.data.first()[Keys.ACTIVE_PAIRING_CODE]

    suspend fun setActivePairingCode(code: String?) {
        context.dataStore.edit { prefs ->
            if (code == null) prefs.remove(Keys.ACTIVE_PAIRING_CODE) else prefs[Keys.ACTIVE_PAIRING_CODE] = code
        }
    }

    /**
     * Small persisted flags, so a warning fires once per period even after a restart.
     *
     * Two stores, because they are two different things. A key with a period in it
     * ("quotaStage:2026-12") is dated and gets pruned. A key without one ("lastSyncAt")
     * is a last value that must never be pruned, or the app forgets a setting.
     */
    private val markerMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun marker(key: String): String? = context.dataStore.data.first()
        .let { prefs -> if (key.isDated) prefs[Keys.MARKERS] else prefs[Keys.LAST_VALUES] }
        ?.split('|')
        ?.firstOrNull { it.startsWith("$key=") }
        ?.substringAfter('=')
        // A value may legitimately contain the separator: the store joins its whole
        // contents with '|', so one inside a value cut the value in half on the way out.
        // Written escaped, read unescaped, and a value written before this stays readable.
        ?.replace("\\p", "|")

    suspend fun setMarker(key: String, value: String) {
        context.dataStore.edit { prefs ->
            val store = if (key.isDated) Keys.MARKERS else Keys.LAST_VALUES
            val entries = prefs[store].orEmpty()
                .split('|')
                .filter { it.isNotBlank() && !it.startsWith("$key=") }
                .toMutableList()
            entries += "$key=${value.replace("|", "\\p")}"
            // A per-day key adds one entry every day for ever, so the dated store keeps
            // only the newest. Last values are a fixed set and are never trimmed.
            // Only whole-day keys are capped. The old rule capped everything that held a
            // colon, so quotaCut and quotaStage for this month were evicted by the daily
            // keys about a fortnight in and the quarter, half and quota notices fired
            // again; and wifiSeconds was exempted from the cap altogether, so it grew an
            // entry a day for ever and every read scanned the whole string.
            val daily = entries.filter { it.substringBefore('=').isDayScoped }
            val other = entries.filterNot { it.substringBefore('=').isDayScoped }
            prefs[store] = (other + daily.takeLast(Keys.MAX_DATED_MARKERS)).joinToString("|")
        }
    }

    /**
     * The apps this child cut off himself. Local and immediate, because the tunnel has
     * to know within a second and the phone may be offline; a copy is mirrored to the
     * family so the parent can see it.
     *
     * This has its own key rather than a marker: it is configuration, not a flag with a
     * date on it, and it must survive any pruning.
     */
    suspend fun childBlockedApps(): Set<String> {
        val stored = context.dataStore.data.first()[Keys.CHILD_BLOCKED]
        if (stored != null) return stored.toPackageSet()

        // One-time move off the old marker store. The old value was written before the
        // markers were split into dated and last-value stores, so it has to be looked for
        // in both: asking marker() would miss it, because "childBlocked" has no date in
        // it and would only ever be searched in the store that did not exist yet. That
        // miss is what silently unblocked a phone on upgrade.
        val legacy = legacyMarker(MARKER_CHILD_BLOCKED) ?: return emptySet()
        if (legacy.isBlank()) {
            setChildBlockedApps(emptySet())
            return emptySet()
        }
        val packages = legacy.toPackageSet()
        if (packages.isEmpty()) {
            // The old value was there and could not be read as a list. Do not write an
            // empty list over it: report it instead, once.
            childBlockedLost = true
            return emptySet()
        }
        setChildBlockedApps(packages)
        return packages
    }

    /** True when an old block list existed and could not be carried over. */
    fun childBlockedMigrationLost(): Boolean = childBlockedLost

    /** The same key read from either store, for the migration above only. */
    private suspend fun legacyMarker(key: String): String? {
        val prefs = context.dataStore.data.first()
        for (store in listOf(Keys.MARKERS, Keys.LAST_VALUES)) {
            val hit = prefs[store]
                ?.split('|')
                ?.firstOrNull { it.startsWith("$key=") }
                ?.substringAfter('=')
            if (hit != null) return hit
        }
        return null
    }

    private fun String.toPackageSet(): Set<String> =
        split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet()

    /**
     * The apps this phone is blocking today because their own limit ran out.
     *
     * Kept here, not in the monitoring service's memory: the process dies, START_STICKY
     * brings it back, and a block that lived only in a field came back as "nothing
     * blocked". The date is part of the value, so yesterday's blocks cannot linger.
     */
    suspend fun perAppBlockedApps(): Set<String> {
        // Its own key, like the child's blocks. A marker value cannot carry a '|': the
        // store joins entries with it, so the reader took the date and threw the list
        // away, and every per-app limit silently blocked nothing while the child was
        // told the app was stopped.
        val stored = context.dataStore.data.first()[Keys.PER_APP_BLOCKED] ?: return emptySet()
        val parts = stored.split('\t', limit = 2)
        if (parts.size != 2 || parts[0] != todayKey()) return emptySet()
        return parts[1].split(',').filter { it.isNotBlank() }.toSet()
    }

    suspend fun setPerAppBlockedApps(packages: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PER_APP_BLOCKED] = todayKey() + "\t" + packages.joinToString(",")
        }
    }

    /** The settings document as this phone last saw it, in its own key. */
    suspend fun settingsCache(deviceId: String): String? {
        val stored = context.dataStore.data.first()[Keys.SETTINGS_CACHE] ?: return null
        return stored.split('\n')
            .firstOrNull { it.startsWith("$deviceId\t") }
            ?.substringAfter('\t')
    }

    suspend fun setSettingsCache(deviceId: String, payload: String) {
        context.dataStore.edit { prefs ->
            val kept = prefs[Keys.SETTINGS_CACHE].orEmpty()
                .split('\n')
                .filter { it.isNotBlank() && !it.startsWith("$deviceId\t") }
                .takeLast(Keys.MAX_SETTINGS_CACHES - 1)
            prefs[Keys.SETTINGS_CACHE] = (kept + "$deviceId\t$payload").joinToString("\n")
        }
    }

    /**
     * Takes a marker only once.
     *
     * The check-then-set it replaces was two reads with a write in between, so two checks
     * running at the same moment could both pass and both alert.
     */
    suspend fun claimMarker(key: String): Boolean = markerMutex.withLock {
        if (marker(key) == "1") return@withLock false
        setMarker(key, "1")
        true
    }

    private fun todayKey(): String = java.time.LocalDate.parse(com.tarek.tekanet.core.TrustedClock.dayKey()).toString()

    /** Read, change and write in one edit, so two quick taps both land. */
    suspend fun changeChildBlockedApp(packageName: String, blocked: Boolean): Set<String> {
        var result = emptySet<String>()
        context.dataStore.edit { prefs ->
            val stored = prefs[Keys.CHILD_BLOCKED].orEmpty().split(",").filter { it.isNotBlank() }.toSet()
            val next = if (blocked) stored + packageName else stored - packageName
            prefs[Keys.CHILD_BLOCKED] = next.joinToString(",")
            result = next
        }
        return result
    }

    suspend fun setChildBlockedApps(packages: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CHILD_BLOCKED] = packages.joinToString(",")
        }
    }

    /** A dated key carries the period it belongs to after a colon. */
    /**
     * A per-day key, which the dated store trims to its newest entries.
     *
     * The connected-seconds counter is the exception: it is rewritten every fifteen minutes
     * for the same day, so left in the dated store it turned the whole store over inside a
     * day and evicted every other dated marker. Those markers then re-claimed themselves, so
     * the child was re-notified and the parent got the same quarter and quota alerts again
     * roughly daily.
     */
    private val String.isDated: Boolean
        get() = contains(':')

    /**
     * A key whose suffix is a whole day, like `quotaCut:2026-12-23`: the ones that grow one
     * per day and the only ones the store is allowed to trim. A month key keeps its place.
     */
    private val String.isDayScoped: Boolean
        get() {
            val suffix = substringAfter(':', "")
            return suffix.length >= 10 && suffix[4] == '-' && suffix[7] == '-'
        }

    /**
     * Whether this phone shows its own data notices. On by default: the child is told
     * when the Wi-Fi data is a quarter, half and three quarters gone. Turning it off
     * silences this phone only; the parent's own alerts are unaffected.
     *
     * The stored key keeps its old name on purpose: a child who silenced the notices
     * before this build must not hear them again after it.
     */
    val dataNotices: Flow<Boolean> = context.dataStore.data.map { it[Keys.DATA_NOTICES] ?: true }

    suspend fun dataNoticesEnabled(): Boolean =
        context.dataStore.data.first()[Keys.DATA_NOTICES] ?: true

    suspend fun setDataNotices(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DATA_NOTICES] = enabled }
    }

    /** Whether this phone is showing the child side of the app as a preview. */
    val previewChild: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.PREVIEW_CHILD] ?: false }

    suspend fun previewChildEnabled(): Boolean =
        context.dataStore.data.first()[Keys.PREVIEW_CHILD] ?: false

    suspend fun setPreviewChild(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PREVIEW_CHILD] = enabled }
    }

    /** Wi-Fi seconds recorded for one day, as this phone counted them. */
    suspend fun wifiSeconds(dateKey: String): Long =
        marker("wifiSeconds:$dateKey")?.toLongOrNull() ?: 0L

    suspend fun addWifiSeconds(dateKey: String, seconds: Long) {
        if (seconds <= 0L) return
        setMarker("wifiSeconds:$dateKey", (wifiSeconds(dateKey) + seconds).toString())
    }

    /** Wipes local state. Only reachable from a debug-only reset action. */
    suspend fun clearAll() {
        // The device id survives a reset. Wiped, a re-paired phone came back as a second
        // device and the family kept a ghost row that later raised a stale-device alert.
        context.dataStore.edit { prefs ->
            val deviceId = prefs[Keys.DEVICE_ID]
            prefs.clear()
            if (!deviceId.isNullOrBlank()) prefs[Keys.DEVICE_ID] = deviceId
        }
    }

    private companion object {
        const val MARKER_CHILD_BLOCKED = "childBlocked"
    }

    private fun Preferences.toSession(): LocalSession = LocalSession(
        deviceId = this[Keys.DEVICE_ID].orEmpty(),
        deviceLabel = this[Keys.DEVICE_LABEL].orEmpty(),
        role = DeviceRole.fromWire(this[Keys.ROLE]),
        familyId = this[Keys.FAMILY_ID],
        familyName = this[Keys.FAMILY_NAME],
        hasPin = this[Keys.PIN_HASH] != null,
    )
}
