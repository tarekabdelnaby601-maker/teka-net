package com.tarek.tekanet.data.repository

import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.local.PinHasher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class PinRepository @Inject constructor(
    private val prefs: AppPreferences,
) {
    suspend fun setPin(pin: String) {
        // 120,000 PBKDF2 rounds is about a tenth of a second: never on the main thread,
        // or the lock screen stutters every time a parent types a code.
        val salt = PinHasher.newSalt()
        val hash = withContext(Dispatchers.Default) { PinHasher.hash(pin, salt) }
        prefs.savePin(hash = hash, salt = salt)
        // The ladder starts over with the code: left alone, one mistyped digit after a
        // recovery locked the parent out and the next lockout could start at eight minutes.
        runCatching {
            prefs.setMarker("pinFailedAttempts", "0")
            prefs.setMarker("pinLockedUntil", "0")
            prefs.setMarker("pinLockoutCount", "0")
        }
    }

    suspend fun verify(pin: String): Boolean {
        val record = prefs.pin() ?: return false
        return withContext(Dispatchers.Default) {
            PinHasher.verify(pin = pin, saltBase64 = record.salt, expectedHash = record.hash)
        }
    }

    suspend fun hasPin(): Boolean = prefs.pin() != null

    // ---- the app's own lock ---------------------------------------------------------
    //
    // A different lock from the parent's code, on different keys. The code guards the
    // parent's screens inside the app; this guards the app itself, before anything is
    // drawn. Turning this on or off never touches the code, and clearing the code never
    // touches this.

    suspend fun hasAppLock(): Boolean = prefs.appLock() != null

    /** Saves the password he chose and opens the session he just unlocked. */
    suspend fun setAppLock(password: String) {
        val salt = PinHasher.newSalt()
        val hash = withContext(Dispatchers.Default) { PinHasher.hash(password, salt) }
        prefs.saveAppLock(hash = hash, salt = salt)
    }

    suspend fun verifyAppLock(password: String): Boolean {
        val record = prefs.appLock() ?: return false
        return withContext(Dispatchers.Default) {
            PinHasher.verify(pin = password, saltBase64 = record.salt, expectedHash = record.hash)
        }
    }

    /** Off means off: the password goes with the switch, so nothing is left to forget. */
    suspend fun clearAppLock() {
        prefs.removeAppLock()
    }

    /** The forgotten-code path: the stored code is dropped and the dashboard opens. */
    suspend fun clearPin() {
        prefs.removePin()
        // No code means no ladder: the count from the old code must not carry into the new.
        runCatching {
            prefs.setMarker("pinFailedAttempts", "0")
            prefs.setMarker("pinLockedUntil", "0")
            prefs.setMarker("pinLockoutCount", "0")
        }
    }
}
