package com.tarek.tekanet.data.repository

import android.content.Context
import android.net.Uri
import android.os.Build
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.data.model.UpdateInfo
import com.tarek.tekanet.data.remote.UpdateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Parent phone: turn a picked APK into a published build.
 *
 * The file is copied into the app's own cache first, because a picked document is only
 * readable while the picker's permission lasts, and because the version has to be read
 * from a real path. The copy is deleted as soon as the upload finishes, and the APK is
 * named after its version so a device can never confuse two builds.
 */
@Singleton
class ApkPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updates: UpdateRepository,
) {

    suspend fun publish(familyId: String, uri: Uri, forced: Boolean = false): UpdateInfo =
        withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, UPDATES).apply { mkdirs() }
        val copy = File(directory, "upload.apk")
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(copy).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Cannot read the picked file")
        }.getOrElse { error ->
            copy.delete()
            throw error
        }

        val archive = runCatching {
            context.packageManager.getPackageArchiveInfo(copy.absolutePath, 0)
        }.getOrNull()
        // This family ships two apps, and the parent publishes both from one phone: its own
        // build and the child's. Anything else is not ours to publish.
        val ours = archive != null &&
            (archive.packageName == context.packageName ||
                archive.packageName == BuildConfig.SIBLING_PACKAGE)
        if (archive == null || !ours) {
            copy.delete()
            throw NotOurAppException()
        }
        // Same package is not enough. The installer refuses an update signed with a
        // different key, and a forced update would then gate every child phone behind a
        // build none of them can install, with an uninstall as the only way out and the
        // family's data gone with it. A build that is not signed like the installed app is
        // not publishable at all.
        if (!sameSigner(copy.absolutePath)) {
            copy.delete()
            throw ForeignSignatureException()
        }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode
        }
        // Publishing a build that is not newer than the phone doing the publishing reports
        // success while nothing changes on any device, and a forced publish of an equal
        // build sets the gate at a version every phone already has.
        //
        // Only for this phone's own package: the child's build carries the same versionCode
        // as the parent's, so comparing it with the installed one refused every child build
        // the parent tried to publish.
        if (archive.packageName == context.packageName && versionCode <= BuildConfig.VERSION_CODE) {
            copy.delete()
            throw StaleBuildException()
        }
        // The other package's comparison is against what is already published for it.
        val alreadyPublished = runCatching { updates.published(familyId, archive.packageName) }
            .getOrNull()
        if (alreadyPublished != null && alreadyPublished.versionCode >= versionCode) {
            copy.delete()
            throw StaleBuildException()
        }
        val checksum = sha256(copy)
        val size = copy.length()

        // A name of its own: the updater's download lives at app-<code>.apk in the same
        // directory, so publishing the version already downloaded deleted the file under
        // the updater's handle and left it "ready" over nothing.
        val apk = File(directory, "publish-$versionCode.apk")
        if (apk.exists()) apk.delete()
        if (!copy.renameTo(apk)) {
            copy.copyTo(apk, overwrite = true)
            copy.delete()
        }

        try {
            updates.publish(
                familyId = familyId,
                apk = apk,
                info = UpdateInfo(
                    versionCode = versionCode,
                    versionName = archive.versionName.orEmpty(),
                    packageName = archive.packageName,
                    path = "",
                    sizeBytes = size,
                    checksum = checksum,
                    uploadedAt = System.currentTimeMillis(),
                    minVersionCode = if (forced) versionCode else 0,
                ),
            )
        } finally {
            apk.delete()
        }
    }

    /**
     * True when the archive carries the same signing certificate as the installed app.
     *
     * This is the normal case, not an edge one: a debug build from a fresh CI runner is
     * signed with a new debug key every run, so every APK built that way is uninstallable
     * as an update over the one before it.
     */
    private fun sameSigner(path: String): Boolean = runCatching {
        val manager = context.packageManager
        val archive = archiveInfo(manager, path) ?: return@runCatching false
        val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
        }
        val theirs = signerDigests(archive)
        theirs.isNotEmpty() && theirs == signerDigests(installed)
    }.getOrDefault(false)

    private fun archiveInfo(
        manager: android.content.pm.PackageManager,
        path: String,
    ): android.content.pm.PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.getPackageArchiveInfo(path, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageArchiveInfo(path, android.content.pm.PackageManager.GET_SIGNATURES)
        }

    private fun signerDigests(info: android.content.pm.PackageInfo): Set<String> = buildSet {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.forEach { add(sha256(it.toByteArray())) }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.forEach { add(sha256(it.toByteArray())) }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { byte -> "%02x".format(byte) }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    private companion object {
        const val UPDATES = "updates"
    }
}

/** The picked archive is not newer than the build installed on this phone. */
class StaleBuildException : IllegalStateException("The picked build is not newer than this one")

/** The picked archive is not this app at all: a different package name. */
class NotOurAppException : IllegalStateException("The picked build is not Teka net")

/** The picked archive is signed with a different key than the installed app. */
class ForeignSignatureException : IllegalStateException("The picked build is signed with another key")
