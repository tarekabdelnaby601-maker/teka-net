package com.tarek.tekanet.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.repository.ParentUnlockState
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
) : ViewModel() {

    val destination: StateFlow<GateDestination> = combine(
        // A stored session that cannot be read used to leave the gate on Loading for ever:
        // the screen sat on a spinner with nothing to tap. An unreadable session is the
        // first-run state, so it goes where a first run goes.
        sessionRepository.session.catch { emit(com.tarek.tekanet.data.model.LocalSession()) },
        unlockState.unlocked,
    ) { session, unlocked ->
        gateDestination(session, unlocked)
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
): GateDestination = when {
    session.isParent && !session.familyId.isNullOrBlank() && unlocked -> GateDestination.ParentHome
    session.isParent && !session.familyId.isNullOrBlank() -> GateDestination.ParentLock
    session.isChild && !session.familyId.isNullOrBlank() -> GateDestination.ChildHome
    else -> GateDestination.Onboarding
}
