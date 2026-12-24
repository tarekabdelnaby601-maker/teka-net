package com.tarek.tekanet.data.remote

import com.google.firebase.auth.EmailAuthProvider
import com.tarek.tekanet.core.FirebaseProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/**
 * Who this phone is signed in as.
 *
 * The parent's phone signs in with an email and a password; that is the only way back into
 * the family after changing phones, clearing data or reinstalling. A child's phone stays
 * anonymous and joins with the pairing code: a child never needs an account.
 *
 * Ownership follows the uid, and the rules key everything on it, so an anonymous parent
 * who adds an email is *linked*, not replaced: the uid, the family and every device under
 * it survive. Creating a second account would orphan the family, which is the failure this
 * whole class exists to prevent.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val firebase: FirebaseProvider,
) {
    /**
     * The signed-in uid, signing in anonymously if this phone never has.
     *
     * Serialized: it used to be check-then-act, so the first sync of a fresh install could
     * fire two sign-ins and the second one won, leaving the first caller working against
     * a session that no longer existed - a silent no-op for whatever it was writing.
     */
    suspend fun ensureSignedIn(): String = signInMutex.withLock {
        val auth = firebase.auth()
        auth.currentUser?.let { return@withLock it.uid }
        val result = auth.signInAnonymously().await()
        refreshEmail()
        result.user?.uid ?: throw IllegalStateException("Anonymous sign-in returned no user")
    }

    private val signInMutex = kotlinx.coroutines.sync.Mutex()

    val currentUid: String?
        get() = if (firebase.isConfigured) firebase.auth().currentUser?.uid else null

    /** Whether the address on this account has been confirmed by its owner. */
    val currentEmailVerified: Boolean
        get() = if (firebase.isConfigured) firebase.auth().currentUser?.isEmailVerified == true else false

    /** The email this phone is signed in with, or null while it is still anonymous. */
    val currentEmail: String?
        get() = if (firebase.isConfigured) firebase.auth().currentUser?.email else null

    private val _email = kotlinx.coroutines.flow.MutableStateFlow(currentEmail)

    /** Observed by the gate: a parent phone with no email cannot go past the account step. */
    val email: kotlinx.coroutines.flow.StateFlow<String?> = _email

    private fun refreshEmail() {
        _email.value = currentEmail
    }

    /**
     * Adds an email and password to the account this phone already has.
     *
     * This is the migration path, and it is the one that matters: a parent who already has
     * a family is signed in anonymously, and linking keeps that uid, so the family, its
     * devices, its alerts and its published updates all stay his. A new account would leave
     * every one of them behind, owned by a uid nobody can sign in as again.
     */
    suspend fun linkEmail(email: String, password: String) = signInMutex.withLock {
        val auth = firebase.auth()
        val user = auth.currentUser ?: throw IllegalStateException("No account to link")
        val credential = EmailAuthProvider.getCredential(email.trim(), password)
        val linked = user.linkWithCredential(credential).await().user
            ?: throw IllegalStateException("Linking returned no user")
        refreshEmail()
        // Verification on link: a mistyped address is the only way back into the family, and
        // unverified a reinstall is permanent loss. Best effort - a mail that fails to send
        // must not fail the link that already happened.
        runCatching { linked?.sendEmailVerification()?.await() }
        linked
    }

    /** A brand new account, for a parent phone that has no family yet. */
    suspend fun createEmailAccount(email: String, password: String) = signInMutex.withLock {
        val auth = firebase.auth()
        val created = auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            ?: throw IllegalStateException("Sign-up returned no user")
        refreshEmail()
        runCatching { created?.sendEmailVerification()?.await() }
        created
    }

    /** Signing in on a phone that has lost its session: the recovery path. */
    suspend fun signInWithEmail(email: String, password: String) = signInMutex.withLock {
        val auth = firebase.auth()
        val user = auth.signInWithEmailAndPassword(email.trim(), password).await().user
            ?: throw IllegalStateException("Sign-in returned no user")
        refreshEmail()
        user
    }

    /** A reset link by email, never a magic link: those depend on app links and fail quietly. */
    /** Firebase's own verification mail to the signed-in address. */
    suspend fun sendVerificationEmail() = signInMutex.withLock {
        val user = firebase.auth().currentUser ?: return@withLock
        runCatching { user.sendEmailVerification().await() }
    }

    /**
     * Changes the address on this account, after re-authenticating with the password.
     *
     * Firebase requires a recent sign-in for this, and the address is what gets the parent
     * back into the family: without a change path, a typo owned a family nobody could
     * recover.
     */
    suspend fun changeEmail(newEmail: String, password: String) = signInMutex.withLock {
        val user = firebase.auth().currentUser
            ?: throw IllegalStateException("no signed-in account")
        val current = user.email.orEmpty()
        if (current.isBlank()) throw IllegalStateException("no email on this account")
        val credential = com.google.firebase.auth.EmailAuthProvider
            .getCredential(current, password)
        user.reauthenticate(credential).await()
        user.updateEmail(newEmail).await()
        runCatching { user.sendEmailVerification().await() }
    }

    suspend fun sendPasswordReset(email: String) {
        firebase.auth().sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun signOut() {
        runCatching { firebase.auth().signOut() }
        refreshEmail()
    }
}
