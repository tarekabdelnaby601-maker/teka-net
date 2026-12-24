package com.tarek.tekanet.ui.onboarding

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.ParentUnlockState
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The parent's account: the way back into the family after changing phones.
 *
 * Three things it must never do. It must never create a second account for a parent who
 * already has a family (linking keeps the uid, and the uid owns everything). It must never
 * fall back to anonymous when the email fails, because that is the orphaning it exists to
 * prevent. And it must never leave the parent guessing which of the two happened: an email
 * that is already used says so and offers signing in instead.
 */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val familyRepository: FamilyRepository,
    private val sessionRepository: SessionRepository,
    private val unlockState: ParentUnlockState,
    private val scheduler: com.tarek.tekanet.service.MonitoringScheduler,
) : ViewModel() {

    data class UiState(
        val email: String = "",
        val password: String = "",
        val busy: Boolean = false,
        val error: UiText? = null,
        /** The email is already used by another account: offer signing in instead. */
        val emailTaken: Boolean = false,
        val resetSent: Boolean = false,
        val done: Boolean = false,
        /** True when this phone already has a family: creating must link, not replace. */
        val hasFamily: Boolean = false,
        /** Signed in to an account with no family: the parent starts one from here. */
        val startFamily: Boolean = false,
        /** The second tap on sign-in, after being told this phone's family is dropped. */
        val confirmSignIn: Boolean = false,
        /** Whether a Firebase account exists here at all: no account means sign in first. */
        val hasAccount: Boolean = true,
        /** The address was changed on this account just now. */
        val emailChanged: Boolean = false,
        /** Sign-in said this address has no account: creating one is the next step. */
        val noSuchAccount: Boolean = false,
        /** The address is on the account but its owner has not confirmed it. */
        val emailUnverified: Boolean = false,
        /** Whether there is an address to change at all. */
        val emailLinked: Boolean = false,
        val verificationSent: Boolean = false,
    ) {
        val canSubmit: Boolean get() = email.contains("@") && password.length >= MIN_PASSWORD && !busy
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val session = runCatching { sessionRepository.current() }.getOrNull()
            _state.update {
                it.copy(
                    hasFamily = session?.familyId?.isNotBlank() == true && session?.isParent == true,
                    // A uid is not an account: an anonymous uid exists on every fresh
                    // install and after any visit to the join screen, so the primary button
                    // said "اعمل حساب" to a returning parent, and taking it created a second
                    // account and a second family while the real one was orphaned.
                    hasAccount = auth.currentEmail != null,
                    // Read, not assumed: a mistyped address is the only way back into the
                    // family, so an unconfirmed one is said out loud.
                    emailUnverified = auth.currentEmail != null && !auth.currentEmailVerified,
                    emailLinked = auth.currentEmail != null,
                    email = auth.currentEmail.orEmpty(),
                )
            }
        }
    }

    fun setEmail(value: String) = _state.update {
        it.copy(email = value.trim(), error = null, emailTaken = false)
    }

    fun setPassword(value: String) = _state.update { it.copy(password = value, error = null) }

    /** Create the account. Links to this phone's existing account when there is a family. */
    fun createAccount(): Unit = submit { state ->
        // Already signed in to an account that carries an address: this is the phone coming
        // back from a sign-in. Linking or creating here reported the address as taken when
        // it was simply the one already in use.
        if (!auth.currentEmail.isNullOrBlank()) {
            finish()
            return@submit
        }
        if (state.hasFamily) {
            auth.linkEmail(state.email, state.password)
            finish()
        } else {
            auth.createEmailAccount(state.email, state.password)
            finish()
        }
    }

    /** Sign in with an account that already exists: the recovery path. */
    fun signIn(): Unit = submit { state ->
        // A phone that already has a family can still sign in, but only after being told
        // what it costs: signing in replaces the anonymous account that owns this phone's
        // family. A hard refusal left the changed-phone case stuck for ever, because linking
        // fails when the address is already used and sign-in was the only way forward.
        if (state.hasFamily && !state.confirmSignIn) {
            _state.update {
                it.copy(
                    confirmSignIn = true,
                    // busy must go back down here: this screen has no back control and the
                    // gate sends a parent straight back to it, so a spinner left running
                    // locked the parent out of their own dashboard.
                    busy = false,
                    error = UiText.Res(com.tarek.tekanet.R.string.account_family_here),
                )
            }
            return@submit
        }
        auth.signInWithEmail(state.email, state.password)
        val family = try {
            familyRepository.findFamilyForCurrentUid()
        } catch (error: Throwable) {
            // The account switch has already happened. Left alone, the local session still
            // said "parent of family F" while the uid no longer owned it: every read was
            // denied and the gate never routed back, because it sees a parent with an
            // email. Cleared, the next launch asks for the account again.
            runCatching { sessionRepository.clearLocalState() }
            _state.update {
                it.copy(
                    busy = false,
                    error = com.tarek.tekanet.core.UiText.Res(R.string.account_lookup_failed),
                )
            }
            return@submit
        }
        if (family != null) {
            val label = Build.MODEL.orEmpty().ifBlank { "Android" }
            runCatching { familyRepository.registerParentDevice(family.id, family.name, label) }
            sessionRepository.completeParentSetup(
                familyId = family.id,
                familyName = family.name,
                deviceLabel = label,
            )
            unlockState.unlock()
            // This phone may have been a child until a moment ago: its service and tunnel
            // still held the old family until Firestore denied them, and that denial
            // cancelled the sync the new parent role needs.
            runCatching { scheduler.startForParent() }
            // A family was found for this account: this phone goes straight to the
            // dashboard, not to the pairing screen, which is for a family that is new.
            _state.update { it.copy(hasFamily = true) }
            finish()
        } else {
            // Signed in, but this account owns no family: he starts one from here, exactly
            // as a new parent does. Not the pairing screen, which refuses a session that
            // is not a parent and has no way back.
            // The local session and the PIN go first. Left behind, they still said "parent
            // of the old family", the create-family screen refused as already linked, and
            // the gate kept sending the phone to a dashboard whose every read is denied.
            runCatching { sessionRepository.clearLocalState() }
            _state.update { it.copy(done = true, startFamily = true, hasFamily = false) }
        }
    }

    /**
     * Changes the address on this account. The form's email is the new one, the password
     * is the current one, which Firebase needs to re-authenticate.
     */
    fun changeEmail() = submit { state ->
        if (!state.hasFamily) {
            _state.update { it.copy(error = UiText.Res(com.tarek.tekanet.R.string.account_no_account)) }
            return@submit
        }
        auth.changeEmail(state.email, state.password)
        _state.update { it.copy(emailChanged = true) }
    }

    /** Sends Firebase's own verification mail to the address on this account. */
    fun sendVerification() {
        viewModelScope.launch {
            runCatching { auth.sendVerificationEmail() }
                .onSuccess { _state.update { it.copy(verificationSent = true) } }
                .onFailure { error -> _state.update { it.copy(error = error.toUiText()) } }
        }
    }

    fun sendReset() {
        val email = _state.value.email
        if (!email.contains("@")) {
            _state.update { it.copy(error = UiText.Res(com.tarek.tekanet.R.string.account_need_email)) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, resetSent = false) }
            runCatching { auth.sendPasswordReset(email) }
                .onSuccess { _state.update { it.copy(busy = false, resetSent = true) } }
                .onFailure { error -> _state.update { it.copy(busy = false, error = error.toUiText()) } }
        }
    }

    private fun finish() {
        _state.update { it.copy(busy = false, done = true) }
    }

    private fun submit(action: suspend (UiState) -> Unit) {
        val state = _state.value
        if (!state.canSubmit) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, emailTaken = false) }
            runCatching { action(state) }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            busy = false,
                            emailTaken = error is FirebaseAuthUserCollisionException,
                            noSuchAccount = error is FirebaseAuthInvalidUserException,
                            error = accountError(error),
                        )
                    }
                }
            // Whatever the action did, including an early return, the screen must not be
            // left with a spinner and every control disabled.
            _state.update { it.copy(busy = false) }
        }
    }

    /** The failures a parent can act on, in his words rather than Firebase's. */
    private fun accountError(error: Throwable): UiText = when (error) {
        is FirebaseAuthUserCollisionException ->
            UiText.Res(com.tarek.tekanet.R.string.account_email_taken)
        is FirebaseAuthWeakPasswordException ->
            // The string takes the minimum: without it the parent read a literal %1$d.
            UiText.Res(com.tarek.tekanet.R.string.account_weak_password, listOf(MIN_PASSWORD))
        is FirebaseAuthInvalidCredentialsException ->
            UiText.Res(com.tarek.tekanet.R.string.account_wrong_password)
        is FirebaseAuthInvalidUserException ->
            UiText.Res(com.tarek.tekanet.R.string.account_no_account)
        else -> error.toUiText()
    }

    companion object {
        const val MIN_PASSWORD = 6
    }
}
