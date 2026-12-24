package com.tarek.tekanet.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Why the whole device's internet is off, when it is.
 *
 * NONE means no device-wide cut: the tunnel may still be up for a single app, and that
 * is not the same thing. PARENT is the parent's switch, QUOTA is the month's data
 * running out, RULES is a limit, a schedule or a mode that leaves nothing allowed.
 */
enum class CutReason { NONE, PARENT, QUOTA, RULES }

/** Whether the saving-mode VPN is up right now, shared across the app. */
@Singleton
class VpnState @Inject constructor() {

    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private val _cutReason = MutableStateFlow(CutReason.NONE)
    val cutReason: StateFlow<CutReason> = _cutReason.asStateFlow()

    /**
     * What the running tunnel was really built from, published by the service.
     *
     * The controller used to record a config as applied the moment startService returned,
     * but the service can decline to change anything: a failed establish with a tunnel
     * already up, or an unreadable package list. The dedupe then matched that config for
     * ever and one transient failure froze the previous cut. [valid] is false whenever no
     * tunnel is holding anything.
     */
    data class Applied(
        val valid: Boolean = false,
        val excluded: Set<String> = emptySet(),
        val blocked: Set<String> = emptySet(),
        val cutAll: Boolean = false,
        /** The allow-list the service turned into a full cut because none of it is installed. */
        val fallbackFor: Set<String> = emptySet(),
    )

    /** A block list with no installed app: applied, with no tunnel. Survives closing the tunnel. */
    @Volatile
    var idleBlocked: Set<String>? = null

    private val _applied = MutableStateFlow(Applied())
    val applied: StateFlow<Applied> = _applied.asStateFlow()

    fun setApplied(applied: Applied) {
        _applied.value = applied
    }

    fun setActive(active: Boolean) {
        _isActive.value = active
    }

    fun setCutReason(reason: CutReason) {
        _cutReason.value = reason
    }

}
