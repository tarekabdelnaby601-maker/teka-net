package com.tarek.tekanet.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.repository.ParentUnlockState
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
        sessionRepository.session,
        unlockState.unlocked,
    ) { session, unlocked ->
        when {
            // No account step, by his word: the app opens straight in on a plain screen,
            // and the address that keeps the family recoverable is set in settings when he
            // gets to it. A parent with no address is not stopped at the door.
            session.isParent && unlocked -> GateDestination.ParentHome
            session.isParent -> GateDestination.ParentLock
            session.isChild -> GateDestination.ChildHome
            else -> GateDestination.Onboarding
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GateDestination.Loading,
    )
}
