package com.tarek.tekanet.data.remote

import android.net.Uri
import com.google.firebase.firestore.Source
import com.google.firebase.storage.StorageMetadata
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.model.UpdateInfo
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/** One reading of the published version, and whether it came from the server or the cache. */
data class PublishedUpdate(val info: UpdateInfo?, val fromCache: Boolean)

/**
 * The family's current app builds: one document per package saying what its latest version
 * is, and the APK itself in Storage.
 *
 * One family publishes two apps - the parent's phone and the child's - and they are two
 * packages with the same versionCode. A single document meant the child's phone was offered
 * the parent's file, which the installer refuses, and a forced publish gated the child's
 * app behind a build it could never install. So the document is keyed by package name.
 *
 * The parent publishes; every device reads its own package's document and decides for
 * itself whether it is behind. Nothing here installs anything: the device downloads, checks
 * the checksum and hands the file to the system installer, which is the one place a person
 * taps.
 */
@Singleton
class UpdateRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
) {

    private fun document(familyId: String, packageName: String) = firebase.firestore()
        .collection(FirestorePaths.FAMILIES).document(familyId)
        .collection(FirestorePaths.UPDATES).document(packageName)

    private fun reference(path: String) = firebase.storage().reference.child(path)

    /**
     * The latest published build, or null when the family has never published one.
     *
     * [PublishedUpdate.fromCache] matters: a cached snapshot must never be allowed to put
     * a phone behind the forced-update gate, because a cached one can be read with no
     * signal at all.
     */
    fun observeLatest(familyId: String, packageName: String): Flow<PublishedUpdate> {
        if (!firebase.isConfigured || familyId.isBlank() || packageName.isBlank()) {
            return flowOf(PublishedUpdate(info = null, fromCache = true))
        }
        return callbackFlow {
            val registration = document(familyId, packageName).addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val data = snapshot?.takeIf { it.exists() }?.data
                trySend(
                    PublishedUpdate(
                        info = UpdateInfo.fromMap(data),
                        fromCache = snapshot?.metadata?.isFromCache ?: true,
                    ),
                )
            }
            awaitClose { registration.remove() }
        }.retryWithBackoff()
    }

    /**
     * Uploads the APK and only then points the document at it, so a device never reads a
     * version whose file is not there yet.
     */
    suspend fun publish(familyId: String, apk: File, info: UpdateInfo): UpdateInfo {
        auth.ensureSignedIn()
        // Which app this build is for is part of the build, not something the publisher
        // works out: a document without a package is a document no phone can claim.
        require(info.packageName.isNotBlank()) { "publish needs the APK's package name" }
        // The rules hand this document and the APK to the family's own phones. The list is
        // written here, by the one actor that publishes, from the devices the parent can
        // already enumerate.
        runCatching { publishMembers(familyId) }
        // One segment: the package rides in the file name, so the Storage rule (which
        // matches families/{familyId}/updates/{fileName}) needs no new branch.
        val path = "${FirestorePaths.FAMILIES}/$familyId/${FirestorePaths.UPDATES}/" +
            "${info.packageName}-${apk.name}"
        val metadata = StorageMetadata.Builder()
            .setContentType(APK_MIME)
            .build()
        reference(path).putFile(Uri.fromFile(apk), metadata).await()

        // The previous path comes from the document as it is now. ApkPublisher hands over
        // an info whose path is empty, so reading it from there meant nothing was ever
        // deleted and every build stayed in the bucket.
        val previousPath = runCatching {
            document(familyId, info.packageName).get().await().getString("path")
        }.getOrNull().orEmpty()
        val published = info.copy(path = path)
        document(familyId, info.packageName).set(published.toMap()).await()
        // The previous build is deleted after the new one is published, best effort: the
        // delete rule landed but nothing ever called it, so every published APK stayed in
        // the bucket for ever.
        if (previousPath.isNotBlank() && previousPath != path) {
            runCatching { reference(previousPath).delete().await() }
        }
        return published
    }

    /** The browser-openable URL, for the manual path when the in-app download fails. */
    /**
     * Downloads to [destination], reporting bytes as they arrive. The caller writes to a
     * temporary file and only renames it after the checksum matches, so a failed or killed
     * download can never be mistaken for a complete one.
     */
    suspend fun download(path: String, destination: File, stop: () -> Boolean, onProgress: (Long) -> Unit) {
        auth.ensureSignedIn()
        val task = reference(path).getFile(destination)
        task.addOnProgressListener { snapshot ->
            onProgress(snapshot.bytesTransferred)
            // Cancelled at once: finishing it would spend mobile data.
            if (stop()) task.cancel()
        }
        task.await()
    }

    /**
     * One read of a package's published build, from the server.
     *
     * A flow's first emission can come from the cache, which is empty on a phone that has
     * never seen the document: the self test reported "nothing published" for a family that
     * had a build up.
     */
    suspend fun published(familyId: String, packageName: String): UpdateInfo? {
        if (!firebase.isConfigured || familyId.isBlank() || packageName.isBlank()) return null
        val snapshot = document(familyId, packageName).get(Source.SERVER).await()
        return if (snapshot.exists()) UpdateInfo.fromMap(snapshot.data) else null
    }

    private companion object {
        const val APK_MIME = "application/vnd.android.package-archive"
    }

    /** The uids allowed to read this family's build: the parent, and every joined phone. */
    private suspend fun publishMembers(familyId: String) {
        val db = firebase.firestore()
        val parentUid = auth.ensureSignedIn()
        val read = runCatching {
            db.collection(FirestorePaths.FAMILIES).document(familyId)
                .collection(FirestorePaths.DEVICES).get().await()
                .documents.mapNotNull { it.getString("ownerUid") }
        }
        // A failed read is not "no devices". Written unconditionally, one failed read
        // rewrote members to the parent alone and every child lost access to the update
        // document and the APK until it rejoined, while the publish reported success.
        val owners = read.getOrNull() ?: return
        val members = (owners + parentUid).filter { it.isNotBlank() }.distinct()
        db.collection(FirestorePaths.FAMILIES).document(familyId)
            .update("members", members).await()
    }
}
