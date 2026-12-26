package com.tarek.tekanet.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.repository.ParentUnlockState
import com.tarek.tekanet.data.repository.PinRepository
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn

sealed interface GateDestination {
    data object Loading : GateDestination
    data object Onboarding : GateDestination
    data object ParentLock : GateDestination
    data object ParentHome : GateDestination
    data object ChildHome : GateDestination
}

/**
 * Decides where a launch lands. The role lives on the device, so a child phone can
 * never be routed into the parent dashboard.
 */
@HiltViewModel
class GateViewModel @Inject constructor(
    sessionRepository: SessionRepository,
    unlockState: ParentUnlockState,
    pinRepository: PinRepository,
) : ViewModel() {

    /**
     * Whether this phone has a code at all.
     *
     * The lock screen is optional: the parent asked for a dashboard with no password and a
     * switch to turn one on. Read once, at launch: this is the launch decision, and a code
     * set later in settings is the settings screen's business.
     */
    init {
        viewModelScope.launch {
            // A failed read is not "no code". Retried, and then it lands on the lock screen
            // rather than a spinner for ever: the lock asks for the code and offers the
            // forgotten-code path, which is a way out; a loading screen with no button is not.
            var attempt = 0
            while (attempt < READ_ATTEMPTS) {
                val hasCode = runCatching { pinRepository.hasPin() }.getOrNull()
                if (hasCode != null) {
                    unlockState.setHasCode(hasCode)
                    return@launch
                }
                attempt += 1
                kotlinx.coroutines.delay(400L * attempt)
            }
            unlockState.setHasCode(true)
        }
    }

    private companion object {
        const val READ_ATTEMPTS = 3
    }

    val destination: StateFlow<GateDestination> = combine(
        // A stored session that cannot be read used to leave the gate on Loading for ever:
        // the screen sat on a spinner with nothing to tap. An unreadable session is the
        // first-run state, so it goes where a first run goes.
        sessionRepository.session.catch { emit(com.tarek.tekanet.data.model.LocalSession()) },
        unlockState.unlocked,
        unlockState.hasCode,
    ) { session, unlocked, code ->
        // Only the parent's route depends on the code. Waiting for it on a child's phone sat
        // on the spinner for six seconds over a question that phone never asks.
        val needsCode = session.isParent && !session.familyId.isNullOrBlank()
        when {
            !needsCode -> gateDestination(session, unlocked, hasCode = true)
            // Unknown is not "no code": the gate waits rather than opening the dashboard.
            code == null -> GateDestination.Loading
            else -> gateDestination(session, unlocked, code)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GateDestination.Loading,
    )
}


/**
 * Where a launch lands, as a pure decision.
 *
 * Paired, not merely roled: a phone that kept a role but lost its family - a join that
 * stopped halfway, a family reset from the parent's side, cleared storage - used to be sent
 * to the child's home, which has no way to enter a pairing code and nothing to show. That is
 * a phone with no family, so it goes to the first-run screen, where the code entry is.
 */
fun gateDestination(
    session: com.tarek.tekanet.data.model.LocalSession,
    unlocked: Boolean,
    /**
     * Whether a code is set on this phone. The lock screen is optional: with no code there
     * is nothing to ask for, and asking anyway turned "خلي لوحة البداية بدون باسورد" into a
     * screen that demanded a code before the dashboard would open.
     */
    hasCode: Boolean = true,
): GateDestination = when {
    session.isParent && !session.familyId.isNullOrBlank() && (unlocked || !hasCode) ->
        GateDestination.ParentHome
    session.isParent && !session.familyId.isNullOrBlank() -> GateDestination.ParentLock
    session.isChild && !session.familyId.isNullOrBlank() -> GateDestination.ChildHome
    else -> GateDestination.Onboarding
}
