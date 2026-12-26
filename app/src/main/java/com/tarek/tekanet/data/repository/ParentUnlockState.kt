package com.tarek.tekanet.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the parent dashboard is unlocked for this process.
 *
 * Deliberately in memory only: closing the app (or the process being killed) locks the
 * dashboard again, so the PIN is asked on every cold start.
 */
@Singleton
class ParentUnlockState @Inject constructor() {

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    /**
     * Whether this phone has a code at all, from the one place that reads it.
     *
     * Null means "not read yet", which is not "no code": the gate waits and the graph
     * keeps locking while the answer is unknown, because opening the dashboard on a failed
     * read is the one wrong answer.
     */
    private val _hasCode = MutableStateFlow<Boolean?>(null)
    val hasCode: StateFlow<Boolean?> = _hasCode.asStateFlow()

    fun setHasCode(hasCode: Boolean) {
        _hasCode.value = hasCode
    }

    fun unlock() {
        _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
    }
}
