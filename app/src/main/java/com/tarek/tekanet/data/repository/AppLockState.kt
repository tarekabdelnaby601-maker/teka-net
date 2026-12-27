package com.tarek.tekanet.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the app's own lock has been opened for this session.
 *
 * A session is one process: the flag lives here, in memory, and starts false on every
 * launch, so turning the phone off and on asks for the password again. It is deliberately
 * not persisted - a stored "unlocked" is a lock that a force-stop and a relaunch clears,
 * which is the same as no lock at all.
 */
@Singleton
class AppLockState @Inject constructor() {

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    fun unlock() {
        _unlocked.value = true
    }

    /** The lock was turned off in settings: nothing left to ask for. */
    fun clear() {
        _unlocked.value = false
    }
}
