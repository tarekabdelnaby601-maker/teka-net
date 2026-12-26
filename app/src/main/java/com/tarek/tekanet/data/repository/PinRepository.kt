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

    // Passwords were removed at the owner's request: no stored code locks anything.
    suspend fun hasPin(): Boolean = false

    /**
     * The parent's code, with the same ladder the lock screen keeps.
     *
     * The preview switch and the way back out of it are the same lock as the lock screen: a
     * phone left on either screen accepted four digits as fast as they could be typed,
     * because those two paths called [verify] straight. The counters are the lock screen's
     * own keys, so the two cannot be walked separately.
     */
    suspend fun verifyThrottled(
        pin: String,
        now: Long = com.tarek.tekanet.core.TrustedClock.now(),
    ): AppLockVerdict {
        if (!hasPin()) return AppLockVerdict.Correct
        val blockedUntil = prefs.marker(KEY_PIN_LOCKED_UNTIL)?.toLongOrNull() ?: 0L
        if (now < blockedUntil) return AppLockVerdict.Blocked(blockedUntil - now)
        if (verify(pin)) {
            prefs.setMarker(KEY_PIN_ATTEMPTS, "0")
            prefs.setMarker(KEY_PIN_LOCKED_UNTIL, "0")
            return AppLockVerdict.Correct
        }
        val attempts = (prefs.marker(KEY_PIN_ATTEMPTS)?.toIntOrNull() ?: 0) + 1
        if (attempts < com.tarek.tekanet.domain.Lockout.MAX_ATTEMPTS) {
            prefs.setMarker(KEY_PIN_ATTEMPTS, attempts.toString())
            return AppLockVerdict.Wrong(0L, attempts)
        }
        // The count starts over and the wait doubles each lockout, up to eight minutes.
        val lockouts = (prefs.marker(KEY_PIN_LOCKOUTS)?.toIntOrNull() ?: 0) + 1
        prefs.setMarker(KEY_PIN_LOCKOUTS, lockouts.toString())
        val seconds = com.tarek.tekanet.domain.Lockout.lockoutSeconds(lockouts).toLong()
        prefs.setMarker(KEY_PIN_ATTEMPTS, "0")
        prefs.setMarker(KEY_PIN_LOCKED_UNTIL, (now + seconds * 1000L).toString())
        return AppLockVerdict.Blocked(seconds * 1000L)
    }

    // ---- the app's own lock ---------------------------------------------------------
    //
    // A different lock from the parent's code, on different keys. The code guards the
    // parent's screens inside the app; this guards the app itself, before anything is
    // drawn. Turning this on or off never touches the code, and clearing the code never
    // touches this.

    suspend fun hasAppLock(): Boolean = false

    /** The same answer as [hasAppLock], followed instead of read once. */
    val appLockEnabled: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)

    /** Saves the password he chose and opens the session he just unlocked. */
    suspend fun setAppLock(password: String) {
        val salt = PinHasher.newSalt()
        val hash = withContext(Dispatchers.Default) { PinHasher.hash(password, salt) }
        prefs.saveAppLock(hash = hash, salt = salt)
        // The ladder starts over with the password. Left alone, six wrong guesses before a
        // reset gave the first wrong guess on the new one a full minute of lockout.
        prefs.clearAppLockFailures()
    }

    suspend fun verifyAppLock(password: String): Boolean {
        val record = prefs.appLock() ?: return false
        return withContext(Dispatchers.Default) {
            PinHasher.verify(pin = password, saltBase64 = record.salt, expectedHash = record.hash)
        }
    }


    /**
     * Checks the app lock's password, with the same ladder the parent's code has.
     *
     * Without it a phone in someone else's hands could try passwords as fast as it could
     * type them. The delay doubles per failure and is capped, and it is stored, so killing
     * the app does not reset it.
     */
    suspend fun verifyAppLockThrottled(password: String, now: Long = com.tarek.tekanet.core.TrustedClock.now()): AppLockVerdict {
        val blockedUntil = prefs.appLockBlockedUntil()
        if (now < blockedUntil) return AppLockVerdict.Blocked(blockedUntil - now)
        val correct = verifyAppLock(password)
        if (correct) {
            prefs.clearAppLockFailures()
            return AppLockVerdict.Correct
        }
        val failures = prefs.appLockFailures() + 1
        val wait = com.tarek.tekanet.domain.Lockout.waitMillis(failures)
        prefs.noteAppLockFailure(failures, now + wait)
        return AppLockVerdict.Wrong(wait, failures)
    }

    /** Seconds to wait after [failures] wrong passwords: none, then doubling to a minute. */
    fun appLockDelaySeconds(failures: Int): Long =
        com.tarek.tekanet.domain.Lockout.waitMillis(failures) / 1000L

    sealed interface AppLockVerdict {
        data object Correct : AppLockVerdict
        /** [waitMillis] until the next try, and how many have failed in a row. */
        data class Wrong(val waitMillis: Long, val failures: Int) : AppLockVerdict
        data class Blocked(val waitMillis: Long) : AppLockVerdict
    }

    /** Off means off: the password goes with the switch, so nothing is left to forget. */
    suspend fun clearAppLock() {
        prefs.removeAppLock()
        // No password means no ladder: the count from the old one must not carry into the
        // next password either.
        prefs.clearAppLockFailures()
    }

    private companion object {
        /** The lock screen's own keys, so both paths share one ladder. */
        const val KEY_PIN_ATTEMPTS = "pinFailedAttempts"
        const val KEY_PIN_LOCKED_UNTIL = "pinLockedUntil"
        const val KEY_PIN_LOCKOUTS = "pinLockoutCount"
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
