package com.tarek.tekanet.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.data.model.UpdateInfo
import com.tarek.tekanet.data.remote.PublishedUpdate
import com.tarek.tekanet.data.remote.UpdateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A device keeping itself up to date, with a person's tap at the end.
 *
 * It watches the family's published version, and only ever offers a build whose
 * versionCode is above the one installed. The download goes to a temporary file, the
 * SHA-256 has to match before it becomes an APK, and even then nothing is installed:
 * the system installer is opened with a FileProvider URI and the person taps install.
 * A failed download leaves no partial file behind, and the next check starts clean.
 */
@Singleton
class AppUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updates: UpdateRepository,
    private val notifications: com.tarek.tekanet.notifications.Notifications,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
    private val sessionRepository: com.tarek.tekanet.data.repository.SessionRepository,
) {

    data class State(
        val available: UpdateInfo? = null,
        val downloading: Boolean = false,
        val downloadedBytes: Long = 0L,
        val ready: Boolean = false,
        val needsPermission: Boolean = false,
        val failed: Boolean = false,
        /** True only when a live read says this phone is below the required version. */
        val required: Boolean = false,
        val minVersionCode: Int = 0,
        /** The installer was opened and the phone is still on the old build. */
        val installFailed: Boolean = false,
        /** The installer was opened at least once for this build. */
        val installAttempted: Boolean = false,
        /** The person let himself past the gate for this launch. */
        val bypassed: Boolean = false,
        /** The build this launch escaped: a newer one re-arms the gate. */
        val bypassedVersionCode: Int = 0,
        /** When the escape ends, on the monotonic clock. A bypass is not for the process. */
        val bypassedUntilMillis: Long = 0L,
        /** The download is waiting for Wi-Fi: this app never spends mobile data. */
        val waitingForWifi: Boolean = false,
        /** The published version could not be read: the updater will try again. */
        val readFailed: Boolean = false,
    ) {
        val progress: Float
            get() {
                val total = available?.sizeBytes ?: 0L
                if (total <= 0L) return 0f
                return (downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watch: Job? = null

    /** The family this updater is watching: a different one restarts the watch. */
    private var watchedFamily: String = ""
    private var apk: File? = null

    /** Starts watching the family's published version. Safe to call more than once. */
    fun start(familyId: String) {
        if (familyId.isBlank()) {
            // A gated phone that resets pairing or is removed keeps `required` in this
            // singleton, and the forced screen was then drawn over onboarding: the person
            // could not pair again until the process died.
            stop()
            return
        }
        // Keyed on the family, not "started once": after a reset-pairing into another
        // family the updater kept watching the old one, so the new family's forced build
        // never arrived and the old one could still gate the phone.
        if (watchedFamily == familyId && watch != null) return
        if (watchedFamily != familyId) {
            watch?.cancel()
            watch = null
            _state.value = State()
        }
        watchedFamily = familyId
        watch = scope.launch {
            // The floor the family last set, read before the first snapshot: it used to
            // live only in memory, so a phone that restarted with no connection (or that
            // escaped the gate once) had no minimum at all and airplane mode dodged the
            // forced build for as long as it stayed offline.
            runCatching {
                preferences.marker(KEY_MIN_VERSION_CODE)?.toIntOrNull()
            }.getOrNull()?.let { stored ->
                if (stored > 0) {
                    _state.update { it.copy(minVersionCode = maxOf(it.minVersionCode, stored)) }
                }
            }
            prune()
            // This phone's own package: the family publishes two apps, and the other one's
            // build is not an update for this one.
            updates.observeLatest(familyId, context.packageName)
                .catch { error ->
                    // Nulling the handle is what makes start() able to try again: left
                    // set, one failed listen disabled the updater for the life of the
                    // process, which here can be days.
                    watch = null
                    _state.update { it.copy(readFailed = true) }
                }
                .collect { info -> onPublished(info) }
        }
    }

    /** Stops watching, and forgets the gate. Used when this phone has no family. */
    fun stop() {
        watch?.cancel()
        watch = null
        watchedFamily = ""
        _state.value = State()
    }

    /**
     * One reading of the published version.
     *
     * The gate is raised only by a snapshot that came from the server: a cached reading
     * can arrive with no signal, and locking a phone that cannot reach the internet would
     * leave it with nothing it could do about it. A cached reading never clears the gate
     * either, so a download in progress cannot drop it halfway.
     */
    private fun onPublished(published: PublishedUpdate) {
        // Belt and braces on the document's own key: a build that names another package is
        // not an update for this phone, whatever document it arrived in.
        val info = published.info?.takeIf {
            it.packageName.isBlank() || it.packageName == context.packageName
        }
        // A newer build without a checksum is not offered: verified only when non-blank
        // meant an optional publish with no checksum installed with no integrity check.
        val newer = info != null &&
            info.versionCode > BuildConfig.VERSION_CODE &&
            info.checksum.isNotBlank()
        // The gate needs a build to actually install: minVersionCode alone could point at
        // a version the family has not published, which would lock the phone for nothing.
        // A gate with nothing to install is not a gate: it used to stay up with no
        // download, no install and no escape, which locked a phone out of its own app.
        // Null, not false: a snapshot read from the cache says nothing about what is
        // required, and treating it as "not required" dropped the gate for anyone who
        // opened the app without a connection.
        val gate: Boolean? = if (published.fromCache) {
            null
        } else {
            info != null &&
                info.minVersionCode > BuildConfig.VERSION_CODE &&
                info.versionCode > BuildConfig.VERSION_CODE &&
                // A version number alone is not enough to lock a phone behind: the build
                // has to be described well enough to fetch and verify it.
                info.path.isNotBlank() &&
                info.checksum.isNotBlank()
        }

        // A server reading is the only thing that raises the gate, so it is also the only
        // thing that may set the floor: a cached snapshot says nothing about what is
        // required and must not be remembered as if it had.
        if (gate == true && info != null) {
            val floor = info.minVersionCode
            scope.launch { runCatching { preferences.setMarker(KEY_MIN_VERSION_CODE, floor.toString()) } }
        }

        if (!newer) {
            // Nothing newer than what is installed: never offer it, and drop any file.
            apk?.delete()
            apk = null
        }
        if (newer && info != null) {
            // Announced once per version, from a server reading only: a cached snapshot
            // can arrive with no signal, and telling someone to update on a phone that
            // cannot reach the network is noise.
            if (!published.fromCache) {
                scope.launch {
                    // The parent's own phone is the one that published this build, so it is
                    // the publisher's uid: announcing his own file back to him is noise, and
                    // there was nowhere on the dashboard to act on it anyway. He gets the
                    // card on the parent home instead.
                    val isParent = runCatching { sessionRepository.current().isParent }
                        .getOrDefault(false)
                    if (isParent) return@launch
                    runCatching {
                        // The marker is spent only when a notification can actually appear.
                        // Claiming it with notifications off meant the one announcement for
                        // this version was used up on a phone that showed nothing, and it
                        // never came back after the permission was granted.
                        val canNotify = com.tarek.tekanet.data.usage.DevicePermissions(context)
                            .notificationsEnabled()
                        if (canNotify &&
                            preferences.claimMarker("updateNotified_${info.versionCode}")
                        ) {
                            // A blank versionName printed a sentence with an empty gap.
                            notifications.showUpdateAvailable(
                                info.versionName.ifBlank { info.versionCode.toString() },
                            )
                        }
                    }
                }
            }
        }

        _state.update { current ->
            // The checksum too: a republish with the same code and a different file left
            // "ready" pointing at the older download, and a phone that installed the first
            // never saw the second because `newer` is false for the same code.
            val sameVersion = newer &&
                current.available?.versionCode == info?.versionCode &&
                current.available?.checksum == info?.checksum
            current.copy(
                available = if (newer) info else null,
                // A bypass is for this launch: a snapshot that arrives afterwards must not
                // put the gate back up on a phone whose person already got past it.
                required = if (
                    current.bypassed &&
                    current.bypassedVersionCode == (info?.versionCode ?: 0) &&
                    android.os.SystemClock.elapsedRealtime() < current.bypassedUntilMillis
                ) {
                    false
                } else {
                    gate ?: current.required
                },
                minVersionCode = info?.minVersionCode ?: current.minVersionCode,
                // Cleared by the read that works: left set, both homes kept the notice and a
                // retry button that changed nothing.
                readFailed = false,
                downloading = sameVersion && current.downloading,
                downloadedBytes = if (sameVersion) current.downloadedBytes else 0L,
                failed = if (sameVersion) current.failed else false,
                // The rest of the per-version state too: a phone that failed 945 showed the
                // install button for 946 before anything had been downloaded.
                installFailed = if (sameVersion) current.installFailed else false,
                installAttempted = if (sameVersion) current.installAttempted else false,
                waitingForWifi = if (sameVersion) current.waitingForWifi else false,
                // The file can be gone: the cache is cleared by the system and by prune(),
                // and a ready flag that outlived the file made the install throw later.
                ready = sameVersion && current.ready && apk?.exists() == true,
                needsPermission = !canInstall(),
            )
        }
    }

    fun download() {
        val info = _state.value.available ?: return
        // Claimed here, synchronously. Read inside the coroutine, two taps both saw false
        // and started two downloads into the same .part file.
        if (_state.value.downloading) return
        _state.update { it.copy(downloading = true) }
        // The one download in an app that never touches mobile data must not touch it.
        if (isMetered()) {
            // Waiting for Wi-Fi, and nothing else. Marking this as a failure drew the
            // escape on the same tap, so a forced update could be skipped in two taps on a
            // phone that was simply not on Wi-Fi.
            _state.update { it.copy(downloading = false, waitingForWifi = true) }
            return
        }
        scope.launch {
            _state.update {
                it.copy(
                    downloading = true,
                    downloadedBytes = 0L,
                    failed = false,
                    waitingForWifi = false,
                )
            }

            val directory = File(context.cacheDir, UPDATES).apply { mkdirs() }
            val partial = File(directory, "app-${info.versionCode}.part")
            val target = File(directory, "app-${info.versionCode}.apk")

            var meteredMid = false
            runCatching {
                partial.delete()
                updates.download(info.path, partial, { meteredMid }) { bytes ->
                    // Nothing watched the network after the tap, so a download that started
                    // on Wi-Fi and continued on mobile spent the family's data.
                    if (!meteredMid && isMetered()) meteredMid = true
                    _state.update { it.copy(downloadedBytes = bytes) }
                }
                if (info.checksum.isNotBlank() && sha256(partial) != info.checksum) {
                    throw ChecksumException()
                }
                if (target.exists()) target.delete()
                if (!partial.renameTo(target)) {
                    partial.copyTo(target, overwrite = true)
                    partial.delete()
                }
            }.onSuccess {
                if (meteredMid) {
                    // The connection turned metered: the file is dropped rather than
                    // installed, and the screen says what it is waiting for.
                    partial.delete()
                    target.delete()
                    _state.update {
                        it.copy(downloading = false, ready = false, failed = false, waitingForWifi = true)
                    }
                    return@onSuccess
                }
                // A newer build published mid-transfer would otherwise leave this screen
                // offering the older file as ready.
                if (!target.exists() || target.length() <= 0L) {
                // The system cleared the cache: a ready flag over a missing file left an
                // install button that could only throw.
                _state.update { it.copy(downloading = false, ready = false, failed = true) }
                return@onSuccess
            }
            val stillWanted = _state.value.available?.versionCode == info.versionCode
                apk = if (stillWanted) target else null
                if (!stillWanted) target.delete()
                _state.update {
                    it.copy(
                        downloading = false,
                        ready = stillWanted,
                        waitingForWifi = false,
                        needsPermission = !canInstall(),
                    )
                }
            }.onFailure {
                // No half file survives a failure: the next check starts from nothing.
                partial.delete()
                _state.update {
                    it.copy(downloading = false, ready = false, failed = !meteredMid, waitingForWifi = meteredMid)
                }
            }
        }
    }

    /**
     * Installs the downloaded build. False when the person has to allow installs first.
     *
     * Through a PackageInstaller session, not an ACTION_VIEW intent: an intent for an APK
     * can be answered by any app that claims that type, and a family's update should never
     * be handed to whatever is listening. The system reports the outcome to
     * InstallResultReceiver, and the session itself refuses an archive whose signature does
     * not match the installed app.
     */
    fun install(): Boolean {
        // Ready, not merely present: ready is what the download sets once the file is
        // complete and its checksum matched, and a file without it is a partial download.
        if (!_state.value.ready) return false
        // A version match: with no described build there is nothing to attribute an
        // attempt or a failure to, and the record would name version 0.
        if ((_state.value.available?.versionCode ?: 0) <= 0) return false
        val file = apk ?: return false
        if (!canInstall()) {
            _state.update { it.copy(needsPermission = true) }
            return false
        }
        val installer = context.packageManager.packageInstaller
        val params = android.content.pm.PackageInstaller.SessionParams(
            android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL,
        ).apply {
            // The package the APK really installs over, which is the one this document
            // belongs to. A session named after the wrong package is refused by the
            // installer, which is what the child's phone hit on every update.
            setAppPackageName(
                _state.value.available?.packageName?.takeIf { it.isNotBlank() }
                    ?: context.packageName,
            )
        }
        _state.update { it.copy(installAttempted = true) }
        // The failure record belongs to this build: without the version on it, one failed
        // install showed the escape for every later build too.
        com.tarek.tekanet.update.InstallState.attempted(
            context,
            _state.value.available?.versionCode ?: 0,
        )
        return runCatching {
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                session.use { session ->
                    context.contentResolver.openInputStream(
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
                    )?.use { input ->
                        session.openWrite("base.apk", 0, file.length()).use { output ->
                            input.copyTo(output)
                            session.fsync(output)
                        }
                    } ?: throw IllegalStateException("Cannot read the downloaded build")
                    val result = Intent(context, com.tarek.tekanet.update.InstallResultReceiver::class.java)
                        .setAction(com.tarek.tekanet.update.InstallResultReceiver.ACTION_INSTALL_RESULT)
                    val pending = android.app.PendingIntent.getBroadcast(
                        context,
                        sessionId,
                        result,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                            android.app.PendingIntent.FLAG_MUTABLE,
                    )
                    session.commit(pending.intentSender)
                }
                true
            } catch (error: Throwable) {
                // A session that throws after it was created leaves its staged copy in
                // /data/app/vmdl*.tmp for ever: abandon it before rethrowing.
                runCatching { session.abandon() }
                throw error
            }
        }.onFailure {
            // The session is abandoned in the failure path below; a staged copy left behind
            // stays in /data/app/vmdl*.tmp for ever.
            _state.update { state -> state.copy(installFailed = true) }
        }.getOrDefault(false)
    }

    /** The settings screen that grants "install unknown apps" to this app. */
    fun openInstallSettings() {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /**
     * Leaves the gate up for this launch only.
     *
     * Offered when the update could not be fetched or verified: a phone that cannot get
     * the build must still be usable, and the gate comes back on the next start.
     */
    fun bypassGate() {
        // Remembered with the version it escaped, and with an end. The foreground services
        // keep this process alive for days, so a bypass with no expiry meant one escape
        // covered a forced publish for as long as the phone stayed up.
        _state.update {
            it.copy(
                required = false,
                bypassed = true,
                bypassedVersionCode = it.available?.versionCode ?: 0,
                bypassedUntilMillis = android.os.SystemClock.elapsedRealtime() + BYPASS_MILLIS,
            )
        }
    }

    /**
     * Called when the screen comes back.
     *
     * It used to refresh the permission only, which is why a download that succeeded and
     * an install that did nothing left the phone on the gate with a button that reopened
     * the same installer: nothing ever noticed the install had failed.
     */
    @Suppress("DEPRECATION")
    fun refreshPermission() {
        val info = _state.value.available
        val installed = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode.toLong()
        }.getOrNull() ?: 0L
        _state.update {
            it.copy(
                needsPermission = !canInstall(),
                // The escape ends on its own: the gate comes back while the phone is still
                // behind a forced build, without needing a restart.
                required = if (
                    it.bypassed &&
                    android.os.SystemClock.elapsedRealtime() >= it.bypassedUntilMillis &&
                    info != null &&
                    installed < info.versionCode &&
                    it.minVersionCode > BuildConfig.VERSION_CODE
                ) {
                    true
                } else {
                    it.required
                },
                bypassed = it.bypassed &&
                    android.os.SystemClock.elapsedRealtime() < it.bypassedUntilMillis,
                // The cache can be cleared while the app is away, and a ready flag over a
                // missing file is an install button that can only throw.
                ready = it.ready && apk?.exists() == true,
                // Only after the installer was actually opened, and only for the build
                // that was attempted: a download nobody had tried to install looked like a
                // failed install on the first resume, and the gate offered the escape.
                installFailed = (it.installAttempted && it.ready && info != null &&
                    installed < info.versionCode) ||
                    com.tarek.tekanet.update.InstallState.lastFailed(context, info?.versionCode ?: 0),
                waitingForWifi = it.waitingForWifi && isMetered(),
            )
        }
    }

    /**
     * True while the only connection is one this app must not download over.
     *
     * No active network at all is not metered: it is a phone that cannot download anything,
     * and it used to sit on "waiting for Wi-Fi" for ever with no way out.
     */
    private fun isMetered(): Boolean = runCatching {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
            ?: return@runCatching false
        manager.activeNetwork != null && manager.isActiveNetworkMetered
    }.getOrDefault(false)

    private fun canInstall(): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)

    /**
     * Deletes what is already installed and anything older than a day, so the cache never
     * grows by a build per version. Called at start, which is when a just-installed build
     * first runs and its own file is no longer needed.
     */
    private fun prune() {
        val directory = File(context.cacheDir, UPDATES)
        // The trusted clock, not the phone's: a date set a day ahead pruned the build that
        // had just been downloaded.
        val cutoff = com.tarek.tekanet.core.TrustedClock.now() - DAY_MILLIS
        runCatching {
            directory.listFiles().orEmpty().forEach { file ->
                val installed = file.name.removeSuffix(".apk")
                    .removePrefix("app-")
                    .toIntOrNull()
                    ?.let { it <= BuildConfig.VERSION_CODE }
                    ?: false
                if (installed || file.lastModified() < cutoff) file.delete()
            }
        }
    }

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
        // APK_MIME lives in UpdateRepository, which is the only place that sets it.
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        /** How long one escape lasts: long enough to be usable, short enough to be a gate. */
        const val BYPASS_MILLIS = 10 * 60 * 1000L

        /** The minimum version the family last set, as the server last reported it. */
        const val KEY_MIN_VERSION_CODE = "updateMinVersionCode"
    }
}

/** The downloaded file is not the build that was published. */
class ChecksumException : IllegalStateException("The downloaded file does not match its checksum")
