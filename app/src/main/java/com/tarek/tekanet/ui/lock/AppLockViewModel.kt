package com.tarek.tekanet.ui.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.repository.AppLockState
import com.tarek.tekanet.data.repository.PinRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The app's own lock, asked before anything else is drawn.
 *
 * A wrong password is refused, and a correct one opens the app for the rest of the session
 * and nothing longer: the flag lives in memory, so a relaunch asks again.
 *
 * The way back is the linked email, and only the linked email. With no address on the
 * account there is no way back at all, which is why the card that turns this on says so
 * before it is switched on rather than after.
 */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val pinRepository: PinRepository,
    private val auth: AuthRepository,
    private val lockState: AppLockState,
    private val emailLinks: com.tarek.tekanet.data.repository.EmailLinkReceiver,
) : ViewModel() {

    data class UiState(
        val password: String = "",
        val checking: Boolean = false,
        val error: UiText? = null,
        /** The address that can open this lock again, when there is one. */
        val email: String? = null,
        /** The recovery form: a link mail to the linked address, not a password. */
        val recovering: Boolean = false,
        val recoverySent: Boolean = false,
        /** False when the build has no Firebase config, so the mail cannot go out. */
        val canSendLinks: Boolean = false,
        /** The link copied out of the mail, for phones that open it in a browser. */
        val pastedLink: String = "",
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        _state.update { it.copy(email = auth.currentEmail, canSendLinks = auth.canSendLinks()) }
    }

    fun onPasswordChange(value: String) = _state.update {
        it.copy(password = value, error = null)
    }

    fun submit() {
        val current = _state.value
        if (current.password.isBlank() || current.checking) return
        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            // The same ladder the parent's code has: the app lock had none, so a phone in
            // someone else's hands could try passwords as fast as it could type them.
            val verdict = runCatching { pinRepository.verifyAppLockThrottled(current.password) }
                .getOrNull()
            when (verdict) {
                is PinRepository.AppLockVerdict.Correct -> {
                    // The session flag is the only "open" there is: a second one in this
                    // state outlived the lock and left the screen blank after a return.
                    lockState.unlock()
                    _state.update { it.copy(checking = false, password = "") }
                }
                is PinRepository.AppLockVerdict.Blocked -> _state.update {
                    it.copy(
                        checking = false,
                        password = "",
                        error = UiText.Res(
                            R.string.lock_locked_out,
                            listOf((verdict.waitMillis / 1000L).toString()),
                        ),
                    )
                }
                else -> {
                    val wrong = verdict as? PinRepository.AppLockVerdict.Wrong
                    _state.update {
                        it.copy(
                            checking = false,
                            password = "",
                            error = if (wrong != null && wrong.waitMillis > 0L) {
                                UiText.Res(
                                    R.string.lock_locked_out,
                                    listOf((wrong.waitMillis / 1000L).toString()),
                                )
                            } else {
                                UiText.Res(R.string.app_lock_wrong)
                            },
                        )
                    }
                }
            }
        }
    }

    fun startRecovery() = _state.update { it.copy(recovering = true, error = null) }

    fun onPastedLinkChange(value: String) = _state.update {
        it.copy(pastedLink = value, error = null)
    }

    /**
     * Opens the link the parent copied out of the mail.
     *
     * On Android 12+ an https link to an unverified domain opens in the browser, so the
     * app never sees the code and a forgotten password had no way back. Pasting the link
     * here goes through the same checks the intent path does.
     */
    fun usePastedLink() {
        val link = _state.value.pastedLink.trim()
        if (link.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            val handled = runCatching {
                emailLinks.handle(
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link)),
                )
            }.getOrDefault(false)
            _state.update {
                it.copy(
                    checking = false,
                    pastedLink = "",
                    error = if (handled) null else UiText.Res(R.string.app_lock_link_rejected),
                )
            }
        }
    }

    /**
     * The way back through the linked address: a mail, not a password.
     *
     * Nothing is typed here but the tap. The mail goes to the address on the account, the
     * link comes back into this app, and the receiver drops this lock when it does. Holding
     * the phone is not enough, and no third password exists to remember or forget.
     */
    fun sendRecoveryLink() {
        val current = _state.value
        val email = current.email
        if (email.isNullOrBlank() || current.checking || current.recoverySent) return
        if (!current.canSendLinks) {
            _state.update { it.copy(error = UiText.Res(R.string.settings_email_no_firebase)) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            val sent = runCatching {
                emailLinks.remember(
                    com.tarek.tekanet.data.repository.EmailLinkReceiver.Purpose.UNLOCK,
                    email,
                )
                auth.sendLinkMail(email)
            }
            _state.update {
                it.copy(
                    checking = false,
                    recoverySent = sent.isSuccess,
                    error = sent.exceptionOrNull()?.let { emailLinks.describe(it) },
                )
            }
        }
    }

    companion object {
        const val MIN_PASSWORD = 6
    }
}
