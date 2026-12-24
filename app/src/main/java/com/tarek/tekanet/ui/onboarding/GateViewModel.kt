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
    data object Account : GateDestination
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
    auth: com.tarek.tekanet.data.remote.AuthRepository,
) : ViewModel() {

    val destination: StateFlow<GateDestination> = combine(
        sessionRepository.session,
        unlockState.unlocked,
        auth.email,
    ) { session, unlocked, email ->
        when {
            // A parent phone with no email is one cleared cache away from losing the
            // family. The account step comes first and has no way past it.
            session.isParent && email.isNullOrBlank() -> GateDestination.Account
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
