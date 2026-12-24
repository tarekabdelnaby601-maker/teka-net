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

    /** What the screen shows once a link came back: one line, success or failure. */
    data class Outcome(val ok: Boolean, val message: String)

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
                message = "الرابط ده مش من التطبيق ده، أو اتفتح قبل كده. اطلب واحد جديد من الإعدادات.",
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
                        Outcome(true, "الإيميل $address اتربط. بقى ده طريق الرجوع للعيلة.")
                    },
                    onFailure = {
                        Outcome(false, "الرابط مش مقبول. جرّب تبعته تاني من الإعدادات.")
                    },
                )
            }
            Purpose.UNLOCK -> {
                // The mail proves he can read the address, which is the way back this lock
                // promised when it was switched on. The app's password goes with it.
                runCatching { pinRepository.clearAppLock() }
                lockState.unlock()
                forget()
                _outcome.value = Outcome(
                    ok = true,
                    message = "القفل اتشال. ظبط باسورد جديد من الإعدادات.",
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
    fun describe(error: Throwable): String {
        val code = (error as? com.google.firebase.auth.FirebaseAuthException)?.errorCode
            ?: error.cause?.let { (it as? com.google.firebase.auth.FirebaseAuthException)?.errorCode }
        return when (code) {
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "الإيميل مش مفعّل في إعدادات Firebase. لحد ما يتفعّل، الرسالة مش هتتبعت."
            "ERROR_INVALID_EMAIL" -> "العنوان مش صح."
            "ERROR_TOO_MANY_REQUESTS", "ERROR_QUOTA_EXCEEDED" ->
                "بعتنالك رسايل كتير. استنى شوية وجرّب تاني."
            "ERROR_NETWORK_REQUEST_FAILED" -> "النت مش واصل. اتأكد من الواي فاي وجرّب تاني."
            else -> "الرسالة مابعتتش (${error.javaClass.simpleName}: ${error.message ?: "بدون تفاصيل"})."
        }
    }

    fun dismiss() {
        _outcome.value = null
    }
}
