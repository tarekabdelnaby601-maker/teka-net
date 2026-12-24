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

    fun unlock() {
        _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
    }
}
