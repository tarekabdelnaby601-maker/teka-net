package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.FieldValue
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.local.db.AppIconEntity
import com.tarek.tekanet.data.local.db.UsageDao
import com.tarek.tekanet.data.model.AppInfo
import com.tarek.tekanet.data.model.AppInventory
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
 * The app list and app icons of one device.
 *
 * Two documents per device, not one per app: the installed list is a single document
 * the device rewrites when it changes, and each icon is its own tiny document, so the
 * parent fetches only the icons it is missing and keeps them on disk afterwards.
 */
@Singleton
class AppInventoryRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
    private val usageDao: UsageDao,
) {

    private fun deviceDoc(familyId: String, deviceId: String) = firebase.firestore()
        .collection(FirestorePaths.FAMILIES).document(familyId)
        .collection(FirestorePaths.DEVICES).document(deviceId)

    fun observeInventory(familyId: String, deviceId: String): Flow<AppInventory?> {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return flowOf(null)
        val ref = deviceDoc(familyId, deviceId)
            .collection(FirestorePaths.INVENTORY).document(CURRENT)

        return callbackFlow {
            val registration = ref.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }
                @Suppress("UNCHECKED_CAST")
                val map = snapshot.data as? Map<String, Any?> ?: return@addSnapshotListener
                trySend(AppInventory.fromMap(deviceId, map))
            }
            awaitClose { registration.remove() }
        }.retryWithBackoff()
    }

    /**
     * One read of a device's installed list, for a decision that cannot wait on a listener.
     *
     * Used before the parent writes an app list to a phone: a rule must never land on a
     * device that does not have the app, and that question has to be answered now.
     */
    suspend fun inventoryOnce(familyId: String, deviceId: String): AppInventory? {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return null
        auth.ensureSignedIn()
        val snapshot = runCatching {
            deviceDoc(familyId, deviceId)
                .collection(FirestorePaths.INVENTORY).document(CURRENT)
                .get()
                .await()
        }.getOrNull() ?: return null
        if (!snapshot.exists()) return null
        @Suppress("UNCHECKED_CAST")
        val map = snapshot.data as? Map<String, Any?> ?: return null
        return AppInventory.fromMap(deviceId, map)
    }

    /** The icons already on this phone, so a list can be drawn with no network. */
    fun observeIcons(deviceId: String): Flow<List<AppIconEntity>> = usageDao.observeIcons(deviceId)

    /** Every cached icon, whichever phone sent it: a package's face is the same on all. */
    fun observeAllIcons(): Flow<List<AppIconEntity>> = usageDao.observeAllIcons()

    /**
     * Fetches the icons this phone does not have yet, and only those.
     *
     * One read per missing icon, once ever: the result is cached on disk, so opening the
     * app list again costs nothing.
     */
    suspend fun refreshIcons(familyId: String, deviceId: String, packages: Collection<String>) {
        if (!firebase.isConfigured || familyId.isBlank() || packages.isEmpty()) return
        val known = usageDao.icons(deviceId).map { it.packageName }.toSet()
        val missing = packages.filterNot { it in known }.take(MAX_ICON_FETCHES)
        if (missing.isEmpty()) return

        auth.ensureSignedIn()
        val collection = deviceDoc(familyId, deviceId).collection(FirestorePaths.ICONS)
        val fetched = mutableListOf<AppIconEntity>()
        missing.forEach { packageName ->
            val snapshot = runCatching { collection.document(packageName).get().await() }.getOrNull()
            val png = snapshot?.getString("png").orEmpty()
            if (snapshot?.exists() == true && png.isNotBlank()) {
                fetched += AppIconEntity(
                    deviceId = deviceId,
                    packageName = packageName,
                    png = png,
                    // The phone writes this as a server timestamp, so getLong always
                    // answered 0 and every icon looked brand new.
                    updatedAt = (snapshot.getTimestamp("updatedAt")?.toDate()?.time
                        ?: snapshot.getLong("updatedAt")
                        ?: 0L),
                )
            }
        }
        if (fetched.isNotEmpty()) usageDao.upsertIcons(fetched)
    }

    /** Child side: the whole installed list, one write. */
    suspend fun publishInventory(familyId: String, deviceId: String, apps: List<AppInfo>) {
        if (!firebase.isConfigured) return
        auth.ensureSignedIn()
        deviceDoc(familyId, deviceId)
            .collection(FirestorePaths.INVENTORY).document(CURRENT)
            .set(
                mapOf(
                    "apps" to apps.take(AppInventory.MAX_APPS).map { it.toMap() },
                    // The count of what was actually sent, never of what the phone holds:
                    // a count above the list is a lie to the parent, and a write the rules
                    // refuse leaves the parent with an empty list and no error anywhere.
                    "count" to minOf(apps.size, AppInventory.MAX_APPS),
                    // The same packages as plain strings. The rules check an icon against
                    // this list, so a modified client cannot create icon documents for
                    // packages the phone does not have.
                    "packages" to apps.take(AppInventory.MAX_APPS).map { it.packageName },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()
    }

    /** Child side: one app's icon, once. */
    suspend fun publishIcon(familyId: String, deviceId: String, packageName: String, png: String): Boolean {
        if (!firebase.isConfigured) return false
        auth.ensureSignedIn()
        val written = runCatching {
            deviceDoc(familyId, deviceId)
                .collection(FirestorePaths.ICONS).document(packageName)
                .set(mapOf("png" to png, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
        }
        // A refusal is final for this package: an icon for a package the published inventory
        // does not list is refused by the rules, and the caller treated every failure the
        // same, so it retried the same refused write every fifteen minutes for ever.
        val refused = (written.exceptionOrNull() as? com.google.firebase.firestore.FirebaseFirestoreException)
            ?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        return written.isSuccess || refused
    }

    private companion object {
        const val CURRENT = "current"
        const val MAX_ICON_FETCHES = 60
    }
}
