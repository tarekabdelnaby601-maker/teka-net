package com.tarek.tekanet.data.remote

import android.os.Build
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.core.AppConstants
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.local.db.DeviceDao
import com.tarek.tekanet.data.local.db.DeviceEntity
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.model.Family
import com.tarek.tekanet.data.model.PairingCode
import java.security.SecureRandom
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Failures a person can act on, instead of raw Firestore errors. */
sealed class PairingException(message: String) : Exception(message) {
    data object Invalid : PairingException("pairing code not found")
    data object Expired : PairingException("pairing code expired")
    data object AlreadyUsed : PairingException("pairing code already used")
    data object Malformed : PairingException("pairing code has the wrong shape")
}

/**
 * Everything that touches the family documents.
 *
 * The shape written here is the shape firestore.rules guards: a family document owned
 * by the parent uid, one device document per phone, and short-lived pairing codes that
 * a child may claim exactly once.
 */
@Singleton
class FamilyRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
    private val prefs: AppPreferences,
    private val deviceDao: DeviceDao,
) {

    /**
     * What a code points at, read without spending it.
     *
     * A preview of who a code belongs to is a result, not a failure: it is what the join
     * screen shows before the confirm tap.
     */
    data class PairingPreview(
        val familyName: String,
        val expired: Boolean,
        val used: Boolean,
    )

    /**
     * The family this uid already owns, if any.
     *
     * Creating a second family for one account leaves the first behind for ever: the rules
     * make a family undeletable, so a stray second family is permanent litter.
     *
     * A failed read is thrown, not answered with null: swallowed, one network blip told an
     * account that already owns a family to create another, and the screen acted on it.
     */
    suspend fun adoptOwnedFamily(): Family? = findFamilyForCurrentUid()

    suspend fun createFamily(familyName: String, deviceLabel: String): Family {
        val uid = auth.ensureSignedIn()
        val db = firebase.firestore()
        val deviceId = prefs.deviceId()
        // Re-checked at the write, not only when the screen opened: the document id is the
        // uid, so a second create overwrote the family that already existed, name and
        // created-at with it.
        findFamilyForCurrentUid()?.let { return it }
        // The document id is the account's uid: the rule requires it, so one account owns
        // one family and cannot fill the database with families it never reads.
        val familyRef = db.collection(FirestorePaths.FAMILIES).document(uid)

        val familyData = mapOf(
            "name" to familyName,
            "parentUid" to uid,
            "parentDeviceId" to deviceId,
            "createdAt" to FieldValue.serverTimestamp(),
            "schemaVersion" to AppConstants.SCHEMA_VERSION,
        )
        val deviceData = buildDeviceMap(
            deviceId = deviceId,
            familyId = familyRef.id,
            familyName = familyName,
            role = DeviceRole.PARENT,
            ownerUid = uid,
            displayName = deviceLabel,
            pairedWithCode = null,
        )

        db.runTransaction { transaction ->
            transaction.set(familyRef, familyData)
            transaction.set(familyRef.collection(FirestorePaths.DEVICES).document(deviceId), deviceData)
        }.await()

        return Family(id = familyRef.id, name = familyName, parentUid = uid)
    }

    /**
     * Creates a fresh 8-digit code. Old codes are left to expire on the server: a code
     * document that is past its expiry is rejected by the rules, so there is nothing to
     * clean up and no window where a deleted code could be reused.
     */
    suspend fun createPairingCode(familyId: String, familyName: String): PairingCode {
        val uid = auth.ensureSignedIn()
        val db = firebase.firestore()
        val random = SecureRandom()
        // This phone's own countdown for the screen. The document carries no expiry: the
        // server computes the real deadline from createdAt, and a phone six minutes fast
        // used to have every code creation refused.
        // On the trusted clock: the screen compares this against TrustedClock.now(), so a
        // phone whose own clock is behind showed the code as expired the instant it was
        // minted.
        val expiresAtMillis = com.tarek.tekanet.core.TrustedClock.now() + AppConstants.PAIRING_TTL_MILLIS

        repeat(MAX_CODE_ATTEMPTS) {
            val code = String.format(Locale.US, "%08d", random.nextInt(100_000_000))
            val codeRef = db.collection(FirestorePaths.PAIRING_CODES).document(code)
            val payload = mapOf(
                "code" to code,
                "familyId" to familyId,
                "familyName" to familyName,
                "parentUid" to uid,
                // No expiresAt: the rule computes the deadline from createdAt and the TTL.
                // Stamped from the phone, a parent six minutes fast had every code refused
                // and a phone five minutes slow created codes the server treated as dead.
                "used" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            )

            val created = db.runTransaction { transaction ->
                val existing = transaction.get(codeRef)
                // Any existing code is a collision, mine included: the set() on a document
                // that already exists is an update, which the rules refuse, so the call
                // threw instead of drawing another number.
                if (existing.exists()) {
                    false
                } else {
                    transaction.set(codeRef, payload)
                    true
                }
            }.await()

            if (created) {
                // One live code per family: the previous one is deleted, not left to
                // expire on its own, or two codes would open the same family.
                val previous = runCatching { prefs.activePairingCode() }.getOrNull()
                if (!previous.isNullOrBlank() && previous != code) {
                    runCatching { db.collection(FirestorePaths.PAIRING_CODES).document(previous).delete() }
                }
                prefs.setActivePairingCode(code)
                // And on the server, because the local record only helps this phone: a
                // second parent phone, or a cleared app, left an older code live until it
                // expired on its own. The family's own document names the live one, and the
                // rules let the parent delete a code it minted.
                runCatching {
                    val familyRef = db.collection(FirestorePaths.FAMILIES).document(familyId)
                    val previousOnServer = familyRef.get().await().getString("activePairingCode")
                    if (!previousOnServer.isNullOrBlank() && previousOnServer != code) {
                        db.collection(FirestorePaths.PAIRING_CODES).document(previousOnServer)
                            .delete().await()
                    }
                    familyRef.update("activePairingCode", code).await()
                }
                // The deadline the rules will enforce is the server's createdAt plus the
                // TTL, so the countdown is read back from the document rather than guessed
                // from this phone's clock: a phone running ahead used to show a live code
                // the rule had already refused, and the child got "الكود انتهى".
                val stamped = runCatching {
                    db.collection(FirestorePaths.PAIRING_CODES).document(code).get().await()
                        .getTimestamp("createdAt")?.toDate()?.time
                }.getOrNull()
                return PairingCode(
                    code = code,
                    familyId = familyId,
                    familyName = familyName,
                    expiresAtMillis = stamped?.plus(AppConstants.PAIRING_TTL_MILLIS)
                        ?: expiresAtMillis,
                )
            }
        }
        throw IllegalStateException("Could not allocate a free pairing code")
    }

    /**
     * Who a code belongs to, without spending it.
     *
     * Shown before the confirm tap: a code from a stranger and a code from his own phone
     * looked identical, so the screen asked him to commit before it said whose family it
     * was.
     */
    suspend fun previewCode(rawCode: String): PairingPreview? {
        val code = rawCode.trim()
        if (!code.matches(CODE_PATTERN)) return null
        runCatching { auth.ensureSignedIn() }
        val snapshot = runCatching {
            firebase.firestore().collection(FirestorePaths.PAIRING_CODES).document(code).get().await()
        }.getOrNull() ?: return null
        if (!snapshot.exists()) return null
        val familyName = snapshot.getString("familyName").orEmpty()
        val used = snapshot.getBoolean("used") == true
        val expiresAt = snapshot.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
        return PairingPreview(
            familyName = familyName,
            expired = effectiveExpiry(snapshot, expiresAt) <= com.tarek.tekanet.core.TrustedClock.now(),
            used = used,
        )
    }

    /**
     * Claims a pairing code and registers this phone as a child device.
     *
     * One transaction does three things that the rules check together: it reads the
     * code, it writes this device document, and it marks the code as used by this
     * device id. If any part is missing the rules reject the whole write, so a code
     * cannot be spent without producing a device and a device cannot appear without
     * spending a valid code.
     */
    /**
     * When this code really expires, counted from the server's own clock.
     *
     * `expiresAt` is stamped by the phone that made the code, so a phone set a day fast
     * produced a code the rules (which use server time) still accepted while this app
     * called it expired, and a phone set slow the other way round. The creation time is
     * written by the server, so the window is counted from there.
     */
    private fun effectiveExpiry(snapshot: com.google.firebase.firestore.DocumentSnapshot, stored: Long): Long {
        val created = snapshot.getTimestamp("createdAt")?.toDate()?.time ?: 0L
        if (created <= 0L) return stored
        // The server's own stamp, adopted as a clock seed: a fast phone refused a live code
        // and a slow one previewed a dead code as live, because both comparisons ran on the
        // device clock while the rule used the server's.
        com.tarek.tekanet.core.TrustedClock.observeServerStamp(created)
        return created + AppConstants.PAIRING_TTL_MILLIS
    }

    suspend fun joinFamily(rawCode: String, deviceLabel: String): DeviceDoc {
        val code = rawCode.trim()
        if (!code.matches(CODE_PATTERN)) throw PairingException.Malformed

        val uid = auth.ensureSignedIn()
        val db = firebase.firestore()
        val deviceId = prefs.deviceId()
        val codeRef = db.collection(FirestorePaths.PAIRING_CODES).document(code)

        // A phone killed between the commit and the local setup has a device document and
        // a spent code. The rules refuse both the set and the code update on that resume,
        // so the join is completed from the document that already exists instead.
        val existing = runCatching {
            val codeDoc = codeRef.get().await()
            val familyId = codeDoc.getString("familyId").orEmpty()
            if (familyId.isBlank()) {
                null
            } else {
                db.collection(FirestorePaths.FAMILIES).document(familyId)
                    .collection(FirestorePaths.DEVICES).document(deviceId).get().await()
            }
        }.getOrNull()
        if (existing != null && existing.exists()) {
            val doc = existing.toDeviceDoc()
            if (doc != null && doc.ownerUid == uid && doc.role == DeviceRole.CHILD) {
                deviceDao.upsert(doc.toEntity())
                // The same membership write the fresh join does. A phone killed between the
                // commit and that write resumed here and was never added, so the rules
                // refused it the update document for ever and the retry card never showed.
                writeMembership(doc.familyId, uid, deviceId)
                // The code this phone was handed is spent either way. Left in place it stayed
                // live for anyone who had seen it, and the rules refused to delete it later
                // because `used` was still false.
                deleteSpentCode(code)
                return doc
            }
        }

        val joined = runCatching {
        db.runTransaction { transaction ->
            val snapshot = transaction.get(codeRef)
            if (!snapshot.exists()) throw PairingException.Invalid

            val familyId = snapshot.getString("familyId") ?: throw PairingException.Invalid
            val familyName = snapshot.getString("familyName").orEmpty()
            val deviceRef = db.collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES).document(deviceId)
            // Spent by this same phone, in a join that did not finish writing the local
            // role: that is a resume, not "الكود مستخدم". The document is already there and
            // the code is already spent, so setting either again is refused by the rules -
            // the only correct answer is the document that exists. Reached when the pre-read
            // above failed, which used to surface as a permission error instead of a resume.
            val spentBy = snapshot.getString("usedByDeviceId").orEmpty()
            if (snapshot.getBoolean("used") == true && spentBy == deviceId) {
                val resumed = runCatching { transaction.get(deviceRef).toDeviceDoc() }.getOrNull()
                if (resumed != null && resumed.ownerUid == uid) return@runTransaction resumed
                throw PairingException.AlreadyUsed
            }
            if (snapshot.getBoolean("used") == true) {
                throw PairingException.AlreadyUsed
            }
            // Expiry is not decided here any more. The rule owns it, from the server's own
            // createdAt: counted on this phone, a child whose clock is more than ninety
            // seconds fast saw a fresh code as expired and could never pair, and a slow one
            // read a permission error that sent the parent to re-add a healthy phone. The
            // denial is mapped to Expired below.

            transaction.set(
                deviceRef,
                buildDeviceMap(
                    deviceId = deviceId,
                    familyId = familyId,
                    familyName = familyName,
                    role = DeviceRole.CHILD,
                    ownerUid = uid,
                    displayName = deviceLabel,
                    pairedWithCode = code,
                ),
            )
            transaction.update(
                codeRef,
                mapOf(
                    "used" to true,
                    "usedByDeviceId" to deviceId,
                    "usedAt" to FieldValue.serverTimestamp(),
                ),
            )

            DeviceDoc(
                deviceId = deviceId,
                familyId = familyId,
                familyName = familyName,
                role = DeviceRole.CHILD,
                ownerUid = uid,
                displayName = deviceLabel,
                deviceModel = deviceModelName(),
                manufacturer = Build.MANUFACTURER.orEmpty(),
                androidVersion = Build.VERSION.SDK_INT,
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                appVersion = BuildConfig.VERSION_NAME,
                pairedAt = System.currentTimeMillis(),
                lastSeenAt = System.currentTimeMillis(),
                online = true,
                fcmToken = null,
            )
        }.await()
        }.getOrElse { error ->
            // The rule refused the write: on this path that means the code is dead (expired
            // by the server's clock, or spent). Said in the app's own words rather than as a
            // permission error the parent cannot act on.
            val denied = (error as? com.google.firebase.firestore.FirebaseFirestoreException)
                ?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
            if (!denied) throw error
            // Not always a dead code: a phone that was killed between the commit and the
            // finish resumes with a transaction.set on a device document that already
            // exists, and the rules refuse that as an update. Reading the document back
            // proves the phone is joined, and the person was being told «الكود انتهى» for a
            // code that had already worked.
            // The family comes from the code document again: the transaction's own
            // familyId lives inside its lambda and is not in scope here.
            val resumed = runCatching {
                val family = codeRef.get().await().getString("familyId").orEmpty()
                if (family.isBlank()) {
                    null
                } else {
                    db.collection(FirestorePaths.FAMILIES).document(family)
                        .collection(FirestorePaths.DEVICES).document(deviceId).get().await()
                }
            }.getOrNull()
            if (resumed != null && resumed.exists() && resumed.getString("ownerUid") == uid) {
                resumed.toDeviceDoc() ?: throw PairingException.Expired
            } else {
                throw PairingException.Expired
            }
        }

        deviceDao.upsert(joined.toEntity())
        // A phone that pairs after the last publish is in no member list, so the family's
        // update document is refused to it and it never learns a build exists. It adds
        // itself here, in the one shape the rules allow.
        // Not swallowed: if this fails the rules refuse the update document for ever, so a
        // forced publish never reaches this phone and nothing on screen says the check
        // failed. The caller retries, and the child home surfaces the flag.
        writeMembership(joined.familyId, uid, deviceId)
        // The spent code is left in place. Deleted, a phone killed between the commit and
        // completeChildSetup could not resume and needed a fresh code; the next
        // createPairingCode already deletes the previous one.
        return joined
    }

    /**
     * Adds this phone to the family's member list, and records it when that fails.
     *
     * The only shape the rules allow a newly paired phone to write, and the only thing that
     * lets it read the family's update document afterwards.
     */
    private suspend fun writeMembership(familyId: String, uid: String, deviceId: String): Boolean {
        val written = runCatching {
            firebase.firestore().collection(FirestorePaths.FAMILIES).document(familyId)
                .update(
                    mapOf(
                        "members" to FieldValue.arrayUnion(uid),
                        "lastJoinedDeviceId" to deviceId,
                    ),
                )
                .await()
        }.isSuccess
        runCatching { prefs.setMarker("membersWriteFailed", if (written) "0" else "1") }
        return written
    }

    /**
     * Deletes a pairing code this phone has just spent.
     *
     * The rules allow the spender to delete it, and nothing did: a spent code stayed
     * readable by id to any signed-in account that knew the number.
     */
    suspend fun deleteSpentCode(code: String) {
        if (!firebase.isConfigured || code.isBlank()) return
        runCatching {
            firebase.firestore().collection(FirestorePaths.PAIRING_CODES).document(code)
                .delete().await()
        }
    }

    /**
     * Writes this phone into the family's member list again.
     *
     * The join's own write is the only thing that puts a late-paired phone in that array,
     * and without it the rules refuse the family's update document to this phone for ever:
     * a forced publish never reaches it. The join records the failure; this is what the
     * child home's retry calls, and it clears the record when the write lands.
     */
    suspend fun retryMembersWrite(): Boolean {
        if (!firebase.isConfigured) return false
        val session = runCatching { prefs.currentSession() }.getOrNull() ?: return false
        val familyId = session.familyId.orEmpty()
        if (familyId.isBlank()) return false
        val uid = runCatching { auth.ensureSignedIn() }.getOrNull() ?: return false
        val written = runCatching {
            firebase.firestore().collection(FirestorePaths.FAMILIES).document(familyId)
                .update(
                    mapOf(
                        "members" to FieldValue.arrayUnion(uid),
                        "lastJoinedDeviceId" to session.deviceId,
                    ),
                )
                .await()
        }.isSuccess
        runCatching { prefs.setMarker("membersWriteFailed", if (written) "0" else "1") }
        return written
    }

    /**
     * The family this signed-in account owns, for a parent who signed in again.
     *
     * The query is the only one the rules allow a signed-in account to run over families:
     * where parentUid is this uid. A child never runs it.
     */
    suspend fun findFamilyForCurrentUid(): Family? {
        if (!firebase.isConfigured) return null
        val uid = auth.ensureSignedIn()
        val read = runCatching {
            firebase.firestore().collection(FirestorePaths.FAMILIES)
                .whereEqualTo("parentUid", uid)
                // No orderBy: an equality plus an order on a different field needs a
                // composite index, and this project declares none, so the query failed with
                // FAILED_PRECONDITION and both the sign-in recovery and the create-family
                // step threw. It buys nothing either: the family's document id is the uid,
                // so one account has at most one family and limit(1) cannot pick wrongly.
                .limit(1)
                .get()
                .await()
        }
        // A failed read is thrown, not answered with null: null means "this account owns no
        // family", and telling a parent that on a network blip sent them to create another.
        val snapshot = read.getOrElse { error ->
            throw java.io.IOException("family lookup failed", error)
        }
        val doc = snapshot.documents.firstOrNull() ?: return null
        return Family(
            id = doc.id,
            name = doc.getString("name").orEmpty(),
            parentUid = uid,
        )
    }

    /**
     * Registers this phone as the parent's device under an existing family.
     *
     * Used only by recovery: the family exists, this phone is new, and without a device
     * document the dashboard has nothing to show and the phone cannot report its own state.
     */
    suspend fun registerParentDevice(familyId: String, familyName: String, deviceLabel: String) {
        if (!firebase.isConfigured || familyId.isBlank()) return
        val uid = auth.ensureSignedIn()
        val deviceId = prefs.deviceId()
        // A .set() on a document that already exists is an update, and the owner branch of
        // the rules allows an update only for the status keys: every other field was
        // refused and the failure was swallowed. Read first and leave it alone.
        val ref = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
        val existing = runCatching { ref.get().await() }.getOrNull()
        // An unreadable document may exist: writing over it would erase its settings.
        if (existing == null) {
            runCatching { prefs.setMarker("parentDeviceWriteFailed", "1") }
            return
        }
        if (existing.exists()) return
        val data = buildDeviceMap(
            deviceId = deviceId,
            familyId = familyId,
            familyName = familyName,
            role = DeviceRole.PARENT,
            ownerUid = uid,
            displayName = deviceLabel,
            pairedWithCode = null,
        )
        val written = runCatching { ref.set(data).await() }.isSuccess
        // Recorded, because a silent failure leaves the recovered phone with no own usage,
        // no month total and no row in the package breakdown, and nothing on screen.
        runCatching { prefs.setMarker("parentDeviceWriteFailed", if (written) "0" else "1") }
        if (!written) return
        // The phone this account used before is retired: it has no tile and cannot be
        // removed, but it still counted in the package breakdown as a device of the family.
        runCatching {
            firebase.firestore()
                .collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES)
                .get().await()
                .documents
                .filter { doc ->
                    doc.id != deviceId &&
                        doc.getString("role") == DeviceRole.PARENT.wire &&
                        doc.getString("ownerUid") == uid
                }
                .forEach { doc ->
                    // Its subcollections go with it, the same sweep deleteDevice does: the
                    // document alone left usage, apps, icons and commands behind for ever.
                    SUBCOLLECTIONS.forEach { name ->
                        runCatching {
                            doc.reference.collection(name).get().await().documents.forEach { child ->
                                runCatching { child.reference.delete().await() }
                            }
                        }
                    }
                    runCatching { doc.reference.delete().await() }
                }
        }
    }

    /**
     * Writes the recovered parent's device document again, for the marker the write leaves.
     *
     * Called when the dashboard opens: a failure there is otherwise invisible.
     */
    suspend fun retryParentDevice(familyId: String, familyName: String, deviceLabel: String) {
        if (!firebase.isConfigured || familyId.isBlank()) return
        if (runCatching { prefs.marker("parentDeviceWriteFailed") }.getOrNull() != "1") return
        registerParentDevice(familyId, familyName, deviceLabel)
    }

    /** Parent-only: every device in the family, newest first. */
    /**
     * One read of the family's devices from the server, for a worker.
     *
     * `observeDevices(...).first()` hands back the first emission of a listener, which is
     * the local cache: a device paired since the parent last opened the app was missing
     * from the weekly report, and with an empty cache the report posted nothing.
     */
    suspend fun fetchDevicesOnce(familyId: String): List<DeviceDoc> {
        if (!firebase.isConfigured || familyId.isBlank()) return emptyList()
        // A failure throws. Swallowed into an empty list, every caller's runCatching said
        // success and the parent was shown "no devices" or "0 bytes" for a read that never
        // happened, on the report, the summary and the package card at once.
        return firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES)
            .get()
            .await()
            .documents
            .mapNotNull { it.toDeviceDoc() }
            .numberDuplicateNames()
    }

    /** Two phones with one name read as "teka" and "teka 2", oldest first. Display only. */
    private fun List<DeviceDoc>.numberDuplicateNames(): List<DeviceDoc> {
        val position = groupBy { it.displayName }.values.flatMap { same ->
            same.sortedBy { it.pairedAt }.mapIndexed { index, d -> d.deviceId to index }
        }.toMap()
        return map { d ->
            val index = position[d.deviceId] ?: 0
            if (index == 0) d else d.copy(displayName = "${d.displayName} ${index + 1}")
        }
    }

    fun observeDevices(familyId: String): Flow<List<DeviceDoc>> {
        if (!firebase.isConfigured || familyId.isBlank()) return flowOf(emptyList())
        val query = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES)

        return callbackFlow {
            val registration = query.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val devices = snapshot?.documents?.mapNotNull { it.toDeviceDoc() }.orEmpty()
                    .sortedByDescending { it.pairedAt }
                launch { cacheDevices(familyId, devices) }
                trySend(devices.numberDuplicateNames())
            }
            awaitClose { registration.remove() }
        }.retryWithBackoff()
    }

    /** A single device: the child reads its own document this way. */
    fun observeDevice(
        familyId: String,
        deviceId: String,
        confirmedMissingOnly: Boolean = false,
    ): Flow<DeviceDoc?> {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return flowOf(null)
        val docRef = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)

        return callbackFlow {
            // Metadata changes too: otherwise the server confirming a cached miss is silent.
            val registration = docRef.addSnapshotListener(
                com.google.firebase.firestore.MetadataChanges.INCLUDE,
            ) { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val device = snapshot?.toDeviceDoc()
                if (confirmedMissingOnly && device == null && snapshot?.metadata?.isFromCache == true) {
                    return@addSnapshotListener
                }
                if (device != null) launch { deviceDao.upsert(device.toEntity()) }
                trySend(device)
            }
            awaitClose { registration.remove() }
        }.retryWithBackoff()
    }

    private suspend fun cacheDevices(familyId: String, devices: List<DeviceDoc>) {
        if (devices.isEmpty()) return
        deviceDao.upsertAll(devices.map { it.toEntity() })
        deviceDao.pruneFamily(familyId, devices.map { it.deviceId })
    }

    private fun buildDeviceMap(
        deviceId: String,
        familyId: String,
        familyName: String,
        role: DeviceRole,
        ownerUid: String,
        displayName: String,
        pairedWithCode: String?,
    ): Map<String, Any?> = mapOf(
        "deviceId" to deviceId,
        "familyId" to familyId,
        "familyName" to familyName,
        "role" to role.wire,
        "ownerUid" to ownerUid,
        "displayName" to displayName,
        "deviceModel" to deviceModelName(),
        "manufacturer" to Build.MANUFACTURER.orEmpty(),
        "androidVersion" to Build.VERSION.SDK_INT,
        "androidRelease" to Build.VERSION.RELEASE.orEmpty(),
        "appVersion" to BuildConfig.VERSION_NAME,
        "pairedWithCode" to pairedWithCode,
        "pairedAt" to FieldValue.serverTimestamp(),
        "lastSeenAt" to FieldValue.serverTimestamp(),
        "online" to true,
        "schemaVersion" to AppConstants.SCHEMA_VERSION,
    )

    private fun deviceModelName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model".trim()
    }

    /**
     * Rename a device. The name is what every screen shows for it.
     *
     * A device may rename itself as well as the parent renaming it: the caller decides which
     * document it means. Returns false when the write did not reach the family, so a phone
     * that renamed itself offline can say so instead of showing a name nobody else has.
     */
    suspend fun renameDevice(familyId: String, deviceId: String, name: String): Boolean {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return false
        val clean = name.trim().take(MAX_DEVICE_NAME)
        if (clean.isBlank()) return false
        return runCatching {
            auth.ensureSignedIn()
            firebase.firestore()
                .collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES).document(deviceId)
                .update("displayName", clean)
                .await()
            true
        }.getOrDefault(false)
    }

    /**
     * Parent only: remove a device from the family.
     *
     * The document goes; the phone itself keeps its own data until it is paired again,
     * which is what the child screen's reset is for. Without this there was no way to get
     * rid of a phone that was lost, sold or wiped.
     */
    suspend fun deleteDevice(familyId: String, deviceId: String) {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return
        auth.ensureSignedIn()
        val device = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)

        // The document alone left its usage, app list, icons, self blocks and commands
        // behind for ever, invisible and still billable. Each known subcollection goes
        // with it, best effort: one failure must not stop the rest.
        // Asked of the server first: offline, the deletes below waited for ever behind a
        // spinner. This fails at once and queues nothing.
        device.get(com.google.firebase.firestore.Source.SERVER).await()
        SUBCOLLECTIONS.forEach { name ->
            runCatching {
                device.collection(name).get().await().documents.forEach { child ->
                    runCatching { child.reference.delete().await() }
                }
            }
        }
        // These two cannot be listed (the rules name one document each), so the loop above
        // was refused and they stayed behind.
        runCatching { device.collection(FirestorePaths.INVENTORY).document("current").delete().await() }
        runCatching { device.collection(FirestorePaths.SELF).document("blocked").delete().await() }
        device.delete().await()
        // Alerts live on the family, not under the device, so a removed phone's history
        // stayed on the dashboard for ever, attributed to a device that no longer exists.
        runCatching {
            firebase.firestore()
                .collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.ALERTS)
                .whereEqualTo("deviceId", deviceId)
                .get()
                .await()
                .documents
                .forEach { alert -> runCatching { alert.reference.delete().await() } }
        }
        // And out of the member list, or a phone the parent removed keeps read access to
        // every build published from then on.
        runCatching { rewriteMembers(familyId) }
    }

    /** The uids allowed to read the family's build: the parent and every device still in it. */
    suspend fun rewriteMembers(familyId: String) {
        if (!firebase.isConfigured || familyId.isBlank()) return
        auth.ensureSignedIn()
        val db = firebase.firestore()
        val read = runCatching {
            db.collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES).get().await()
                .documents.mapNotNull { it.getString("ownerUid") }
        }
        // One failed read must not strip every child of access: skip the write and keep
        // the list as it is.
        val owners = read.getOrNull() ?: return
        val parent = runCatching {
            db.collection(FirestorePaths.FAMILIES).document(familyId).get().await()
                .getString("parentUid")
        }.getOrNull().orEmpty()
        val members = (owners + parent).filter { it.isNotBlank() }.distinct()
        runCatching {
            db.collection(FirestorePaths.FAMILIES).document(familyId)
                .update("members", members).await()
        }
    }

    private fun DocumentSnapshot.toDeviceDoc(): DeviceDoc? {
        val role = DeviceRole.fromWire(getString("role")) ?: return null
        val resolvedFamilyId = getString("familyId") ?: return null
        @Suppress("UNCHECKED_CAST")
        val settingsMap = get("settings") as? Map<String, Any?>
        val lastSeen = getTimestamp("lastSeenAt")?.toDate()?.time ?: 0L
        // A server-stamped time the app has just read: the trusted clock adopts it.
        if (lastSeen > 0L) com.tarek.tekanet.core.TrustedClock.observeServerStamp(lastSeen)
        return DeviceDoc(
            deviceId = getString("deviceId") ?: id,
            familyId = resolvedFamilyId,
            familyName = getString("familyName").orEmpty(),
            role = role,
            ownerUid = getString("ownerUid").orEmpty(),
            displayName = getString("displayName") ?: id,
            deviceModel = getString("deviceModel").orEmpty(),
            manufacturer = getString("manufacturer").orEmpty(),
            androidVersion = (getLong("androidVersion") ?: 0L).toInt(),
            androidRelease = getString("androidRelease").orEmpty(),
            appVersion = getString("appVersion").orEmpty(),
            pairedAt = getTimestamp("pairedAt")?.toDate()?.time ?: 0L,
            lastSeenAt = lastSeen,
            // Presence is derived, never trusted: a phone only ever wrote online=true,
            // and a process that is killed cannot write false. So a tile read "متصل"
            // forever, and the offline branch of every screen was unreachable.
            online = lastSeen > 0L &&
                System.currentTimeMillis() - lastSeen < ONLINE_WINDOW_MILLIS,
            // Written by the phone since the beginning, allowed by the rules, and never
            // read back: every screen showed a healthy phone as missing all three.
            monitoringActive = getBoolean("monitoringActive") ?: false,
            vpnActive = getBoolean("vpnActive") ?: false,
            usageAccessGranted = getBoolean("usageAccessGranted") ?: false,
            fcmToken = getString("fcmToken"),
            // Without this every reader of a device document saw the defaults, not the
            // settings the parent had saved: every quota read 0 and every status colour
            // came out green.
            settings = DeviceSettings.fromMap(settingsMap),
            onWifi = getBoolean("onWifi") ?: false,
            monthBytes = getLong("monthBytes") ?: 0L,
            monthKey = getString("monthKey").orEmpty(),
            monthDays = (getLong("monthDays") ?: 0L).toInt(),
            vpnConsent = getBoolean("vpnConsent") ?: false,
            notificationsGranted = getBoolean("notificationsGranted") ?: false,
            lastCheckAt = getTimestamp("lastCheckAt")?.toDate()?.time ?: 0L,
            netState = getString("netState").orEmpty(),
        )
    }

    private fun DeviceDoc.toEntity(): DeviceEntity = DeviceEntity(
        deviceId = deviceId,
        familyId = familyId,
        familyName = familyName,
        role = role.wire,
        displayName = displayName,
        deviceModel = deviceModel,
        androidVersion = androidVersion,
        lastSeenAt = lastSeenAt,
        online = online,
        cachedAt = System.currentTimeMillis(),
    )

    private companion object {
        /** Two sync periods plus slack: a phone that reported inside this is present. */
        const val ONLINE_WINDOW_MILLIS = 20L * 60L * 1000L
        const val MAX_DEVICE_NAME = 40

        /** Everything that hangs off a device document. */
        private val SUBCOLLECTIONS = listOf("usage", "inventory", "icons", "self", "commands")

        const val MAX_CODE_ATTEMPTS = 8
        val CODE_PATTERN = Regex("^\\d{${AppConstants.PAIRING_CODE_LENGTH}}$")
    }
}
