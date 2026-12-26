package com.tarek.tekanet.data.repository

import android.content.Intent
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.remote.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The link mails, and what opening one does.
 *
 * Two things use the same mail: putting an address on this phone's account, and clearing
 * the app's own lock when its password is forgotten. The purpose is written to the store
 * when the mail is sent, because the mail is opened minutes later - often in a new process
 * - and a link with no address and no purpose cannot be completed.
 *
 * Nothing here asks for a password. That is the point: he has one password in this app,
 * the lock he turns on himself, and no other.
 */
/** What a waiting link mail is for, outside this class. */
typealias EmailLinkPurpose = EmailLinkReceiver.Purpose

@Singleton
class EmailLinkReceiver @Inject constructor(
    private val auth: AuthRepository,
    private val preferences: AppPreferences,
    private val pinRepository: PinRepository,
    private val lockState: AppLockState,
) {

    enum class Purpose(val wire: String) {
        /** Put the address on this phone's account. */
        LINK("link"),

        /** Clear the app's own lock after a forgotten password. */
        UNLOCK("unlock"),
        ;

        companion object {
            fun fromWire(value: String?): Purpose? = entries.firstOrNull { it.wire == value }
        }
    }

    private companion object {
        /** How long a forgotten-password link stays good for: the same half hour as a code. */
        const val UNLOCK_LINK_TTL_MILLIS = 30 * 60 * 1000L
    }

    /** What the screen shows once a link came back: one line, success or failure. */
    /**
     * What to tell him about a link that came in.
     *
     * The words live in strings.xml, not in this file: the screen that shows them resolves
     * the resource, so the app's text is in one place and can be read in Arabic only.
     */
    data class Outcome(
        val ok: Boolean,
        @androidx.annotation.StringRes val messageRes: Int,
        val args: List<String> = emptyList(),
    ) {
        fun text(context: android.content.Context): String = if (args.isEmpty()) {
            context.getString(messageRes)
        } else {
            context.getString(messageRes, *args.toTypedArray())
        }
    }

    private val _outcome = MutableStateFlow<Outcome?>(null)
    val outcome: StateFlow<Outcome?> = _outcome.asStateFlow()

    /** The address a mail was just sent to, for the waiting line under the card. */
    suspend fun pending(): Pair<Purpose, String>? =
        preferences.emailLink()?.let { (purpose, address) ->
            Purpose.fromWire(purpose)?.let { it to address }
        }

    suspend fun remember(purpose: Purpose, address: String) {
        preferences.setEmailLink(purpose.wire, address.trim())
    }

    suspend fun forget() = preferences.clearEmailLink()

    /**
     * Handles an intent that came in from a mail.
     *
     * Returns true when the intent was a link mail, so the caller knows whether anything
     * happened. A link that is not ours is left alone rather than turned into an error on
     * a screen he did not ask for.
     */
    suspend fun handle(intent: Intent?): Boolean {
        val link = intent?.dataString ?: return false
        if (!auth.isEmailLink(link)) return false
        val pending = pending()
        if (pending == null) {
            _outcome.value = Outcome(
                ok = false,
                messageRes = com.tarek.tekanet.R.string.email_link_unknown,
            )
            return true
        }
        val (purpose, address) = pending
        when (purpose) {
            Purpose.LINK -> {
                val result = runCatching { auth.completeLink(address, link) }
                // Spent either way: a link that failed is one he has to ask for again, and
                // leaving it pending would make the next mail complete twice.
                forget()
                _outcome.value = result.fold(
                    onSuccess = {
                        Outcome(
                            ok = true,
                            messageRes = com.tarek.tekanet.R.string.email_link_linked,
                            args = listOf(address),
                        )
                    },
                    onFailure = {
                        Outcome(
                            ok = false,
                            messageRes = com.tarek.tekanet.R.string.email_link_send_failed,
                        )
                    },
                )
            }
            Purpose.UNLOCK -> {
                // The mail is the way back this lock promised, but only a mail Firebase
                // still accepts and that was sent to the address this phone asked for:
                // the local shape check proves nothing, and anyone holding the phone could
                // fire an intent at the app's link host and open the lock.
                val tooOld = runCatching {
                    val sentAt = preferences.emailLinkSentAt()
                    sentAt != null && com.tarek.tekanet.core.TrustedClock.now() - sentAt > UNLOCK_LINK_TTL_MILLIS
                }.getOrDefault(false)
                val verified = if (tooOld) {
                    null
                } else {
                    runCatching { auth.verifyLinkCode(link) }.getOrNull()
                }
                val matches = verified != null && verified.equals(address.trim(), ignoreCase = true)
                if (!matches) {
                    forget()
                    _outcome.value = Outcome(
                        ok = false,
                        messageRes = if (tooOld) {
                            com.tarek.tekanet.R.string.email_link_expired
                        } else {
                            com.tarek.tekanet.R.string.email_link_refused
                        },
                    )
                    return true
                }
                runCatching { pinRepository.clearAppLock() }
                lockState.unlock()
                forget()
                _outcome.value = Outcome(
                    ok = true,
                    messageRes = com.tarek.tekanet.R.string.email_link_unlocked,
                )
            }
        }
        return true
    }

    /**
     * What to tell him when a send fails, in his words.
     *
     * The one that matters is a project with the Email link method still switched off: it
     * answers operation-not-allowed, and a generic "try again" would send him chasing the
     * network for a switch only the Firebase console can turn on.
     */
    fun describe(error: Throwable): com.tarek.tekanet.core.UiText {
        val code = (error as? com.google.firebase.auth.FirebaseAuthException)?.errorCode
            ?: error.cause?.let { (it as? com.google.firebase.auth.FirebaseAuthException)?.errorCode }
        val res = when (code) {
            "ERROR_OPERATION_NOT_ALLOWED" -> com.tarek.tekanet.R.string.email_send_not_enabled
            "ERROR_INVALID_EMAIL" -> com.tarek.tekanet.R.string.email_send_bad_address
            "ERROR_TOO_MANY_REQUESTS", "ERROR_QUOTA_EXCEEDED" ->
                com.tarek.tekanet.R.string.email_send_too_many
            "ERROR_NETWORK_REQUEST_FAILED" -> com.tarek.tekanet.R.string.email_send_no_network
            // No class names or SDK text here: this line is read by the parent, and
            // "(FirebaseAuthException: ...)" is not an explanation.
            else -> com.tarek.tekanet.R.string.email_send_failed
        }
        return com.tarek.tekanet.core.UiText.Res(res)
    }

    fun dismiss() {
        _outcome.value = null
    }
}
