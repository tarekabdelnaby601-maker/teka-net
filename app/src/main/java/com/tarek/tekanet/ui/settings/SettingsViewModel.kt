package com.tarek.tekanet.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.repository.EmailLinkPurpose
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.service.MonitoringScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The settings panel: the account, the role, the app's own lock and the way into the rest.
 *
 * Everything here is this phone's own state. The family's documents belong to the
 * dashboard; nothing on this screen writes them.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val sessionRepository: SessionRepository,
    private val scheduler: MonitoringScheduler,
    private val pinRepository: com.tarek.tekanet.data.repository.PinRepository,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
    private val emailLinks: com.tarek.tekanet.data.repository.EmailLinkReceiver,
    private val familyRepository: com.tarek.tekanet.data.remote.FamilyRepository,
    private val appLockState: com.tarek.tekanet.data.repository.AppLockState,
) : ViewModel() {

    data class UiState(
        val familyName: String = "",
        val isParent: Boolean = false,
        /** The address on this account, or null while it is still anonymous. */
        val email: String? = null,
        val busy: Boolean = false,
        val error: UiText? = null,
        /** What just happened, in one line, under the card it happened in. */
        val notice: UiText? = null,
        val verificationSent: Boolean = false,
        /** The app's own lock on open. Off until he sets a password. */
        val appLockOn: Boolean = false,
        /** A pairing reset was confirmed and done: the screen restarts. */
        val resetDone: Boolean = false,
        /** The address being typed in the email card. */
        val emailDraft: String = "",
        /** An address a link mail was sent to and is still waiting on. */
        val pendingAddress: String? = null,
        /** False on a build with no Firebase config: the card says why, it does not fail. */
        val canSendLinks: Boolean = false,
        /** The one line under the email card after a send. */
        val emailNotice: UiText? = null,
        /** This phone's own name, as the family sees it. */
        val deviceName: String = "",
        /** The name being typed in the rename card. */
        val deviceDraft: String = "",
        /** One line after a rename: saved here, or saved here but not yet on the others. */
        val deviceNotice: UiText? = null,
    ) {
        val linked: Boolean get() = !email.isNullOrBlank()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val session = runCatching { sessionRepository.current() }.getOrNull()
            _state.update {
                it.copy(
                    familyName = session?.familyName.orEmpty(),
                    isParent = session?.isParent == true,
                    email = auth.currentEmail,
                    appLockOn = runCatching { pinRepository.hasAppLock() }.getOrDefault(false),
                    canSendLinks = auth.canSendLinks(),
                    deviceName = session?.deviceLabel.orEmpty(),
                    deviceDraft = session?.deviceLabel.orEmpty(),
                )
            }
            // The address arrives minutes later, from a mail opened in another app, so the
            // card follows the account rather than reading it once.
            auth.email.collect { address ->
                _state.update { it.copy(email = address) }
            }
        }
        viewModelScope.launch {
            emailLinks.pending()?.let { (purpose, address) ->
                if (purpose == com.tarek.tekanet.data.repository.EmailLinkReceiver.Purpose.LINK) {
                    _state.update { it.copy(pendingAddress = address) }
                }
            }
        }
    }

    fun setEmailDraft(value: String) = _state.update {
        it.copy(emailDraft = value, emailNotice = null, error = null)
    }

    /**
     * Sends the link mail, to link an address or to replace the one there.
     *
     * No password field anywhere: the mail is the proof, and opening it on this phone is
     * what puts the address on this account. Linking keeps the uid the family belongs to;
     * a change goes through the new address first, so a typo cannot strand the family on
     * an address nobody can read.
     */
    fun sendEmailLink() {
        val current = _state.value
        val address = current.emailDraft.trim()
        if (!looksLikeAddress(address) || current.busy) return
        if (!current.canSendLinks) {
            _state.update { it.copy(emailNotice = UiText.Res(R.string.settings_email_no_firebase)) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, emailNotice = null) }
            if (current.linked) {
                // Changing the address is a different Firebase operation, and this app has
                // no path that completes it: the link came back as a sign-in link and was
                // refused. Sending it from here was a button that always ended in failure.
                _state.update {
                    it.copy(emailNotice = UiText.Res(R.string.settings_email_change_on_web))
                }
                return@launch
            }
            val sending = runCatching { auth.sendLinkMail(address) }
            if (sending.isSuccess) {
                runCatching { emailLinks.remember(EmailLinkPurpose.LINK, address) }
            }
            _state.update {
                it.copy(
                    busy = false,
                    emailDraft = if (sending.isSuccess) "" else it.emailDraft,
                    pendingAddress = if (sending.isSuccess) address else it.pendingAddress,
                    emailNotice = sending.fold(
                        onSuccess = { UiText.Res(R.string.settings_email_link_sent) },
                        // The real reason, not "try again": the usual one is a console
                        // switch, and he cannot guess that from a generic line.
                        onFailure = { emailLinks.describe(it) },
                    ),
                )
            }
        }
    }

    /** A mail link pasted by hand, for phones that opened it in the browser. */
    fun openPastedLink(link: String) {
        viewModelScope.launch {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(link.trim()),
            )
            val ours = runCatching { emailLinks.handle(intent) }.getOrDefault(false)
            if (!ours) {
                _state.update { it.copy(emailNotice = UiText.Res(R.string.email_link_refused)) }
            }
        }
    }

    /** Drops a waiting line he no longer wants to see. */
    fun forgetPendingEmail() {
        viewModelScope.launch {
            runCatching { emailLinks.forget() }
            _state.update { it.copy(pendingAddress = null) }
        }
    }

    private fun looksLikeAddress(value: String): Boolean =
        value.contains('@') && value.substringAfter('@').contains('.') && !value.contains(' ')

    /**
     * Forgets this phone's role and pairing and returns it to the first-run state.
     *
     * Only local state: the family, its devices and its documents are untouched, and a
     * phone that is set up again joins the same family with a new code. It is here because
     * a phone that came back with the wrong role had no way out except reinstalling.
     */
    fun resetRole() {
        viewModelScope.launch {
            // The role is checked here, before anything is written, not only by the
            // screen that shows the row: this wipes the phone's pairing, and a child's
            // phone reaching this panel must not be able to do it.
            val parent = runCatching { sessionRepository.current().isParent }.getOrDefault(false)
            if (!parent) {
                _state.update { it.copy(error = UiText.Res(R.string.settings_parent_only)) }
                return@launch
            }
            _state.update { it.copy(busy = true, error = null) }
            runCatching { scheduler.stop() }
            runCatching { sessionRepository.clearLocalState() }
            _state.update { it.copy(busy = false, resetDone = true) }
        }
    }

    /** Turns the app's own lock on, with a password he sets here. */
    fun setDeviceDraft(value: String) = _state.update { it.copy(deviceDraft = value) }

    /**
     * Renames this phone.
     *
     * The stored label is written first, so the name changes on this phone even with no
     * connection; the family document follows. A failed document write says so instead of
     * leaving him with a name only his own phone knows.
     */
    fun renameDevice() {
        val name = _state.value.deviceDraft.trim()
        if (name.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, deviceNotice = null) }
            runCatching { preferences.setDeviceLabel(name) }
            val session = runCatching { sessionRepository.current() }.getOrNull()
            val familyId = session?.familyId.orEmpty()
            val deviceId = session?.deviceId.orEmpty()
            val saved = if (familyId.isBlank() || deviceId.isBlank()) {
                false
            } else {
                runCatching { familyRepository.renameDevice(familyId, deviceId, name) }
                    .getOrDefault(false)
            }
            _state.update {
                it.copy(
                    busy = false,
                    deviceName = name,
                    deviceNotice = com.tarek.tekanet.core.UiText.Res(
                        if (saved) R.string.device_rename_saved else R.string.device_rename_local_only,
                    ),
                )
            }
        }
    }

    fun setAppLock(password: String) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            val saved = runCatching {
                pinRepository.setAppLock(password)
                // The session he is in is already his: without this the gate saw a password
                // appear and covered the settings he had just used.
                appLockState.unlock()
            }
            _state.update {
                it.copy(
                    busy = false,
                    appLockOn = saved.isSuccess,
                    error = if (saved.isSuccess) null else UiText.Res(R.string.settings_lock_save_failed),
                )
            }
        }
    }

    /** Turns it off, and drops the password with it. */
    fun clearAppLock() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            runCatching { pinRepository.clearAppLock() }
            _state.update { it.copy(busy = false, appLockOn = false) }
        }
    }

    companion object {
        /** The app lock's own floor: six characters or digits. */
        const val MIN_PASSWORD = 6
    }
}
