package com.tarek.tekanet.update

import android.content.Context

/**
 * Whether the last install attempt failed.
 *
 * The gate has to know: a phone whose installer refused the build must not sit on the gate
 * for ever with nothing to try. The flag is in memory, because it describes this process's
 * attempt, and a restart into the new build clears it by definition.
 */
object InstallState {

    @Volatile
    private var failedFlag: Boolean = false

    @Volatile
    private var message: String = ""

    /** The build the current attempt is for: a failure only describes that build. */
    @Volatile
    private var attemptedVersion: Int = 0

    fun attempted(context: Context, versionCode: Int) {
        attemptedVersion = versionCode
        failedFlag = false
        message = ""
        // Written down: a self-update kills this process before the installer reports, and
        // the receiver then runs in a new one where nothing remembers what was attempted.
        runCatching {
            context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
                .putInt(KEY_ATTEMPTED, versionCode)
                .putBoolean(KEY_FAILED, false)
                .apply()
        }
    }

    fun failed(context: Context, failed: Boolean, reason: String = "") {
        failedFlag = failed
        message = reason
        runCatching {
            context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_FAILED, failed)
                .apply()
        }
    }

    fun lastFailed(context: Context, versionCode: Int): Boolean {
        val prefs = runCatching {
            context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        }.getOrNull()
        if (attemptedVersion == 0) {
            attemptedVersion = prefs?.getInt(KEY_ATTEMPTED, 0) ?: 0
        }
        if (!failedFlag && prefs?.getBoolean(KEY_FAILED, false) == true) failedFlag = true
        return failedFlag && versionCode != 0 && attemptedVersion == versionCode
    }

    private const val STORE = "install_state"
    private const val KEY_ATTEMPTED = "attemptedVersion"
    private const val KEY_FAILED = "failed"

    fun lastMessage(): String = message
}
