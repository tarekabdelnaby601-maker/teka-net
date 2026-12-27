package com.tarek.tekanet.core

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Thrown when the build has no Firebase configuration (no google-services.json). */
class BackendUnavailableException : IllegalStateException("Firebase is not configured for this build")

/**
 * Hands out Firebase singletons lazily.
 *
 * The project has to build and run before the Firebase project exists, so nothing
 * may touch Firebase during construction. Every access goes through here and fails
 * with [BackendUnavailableException], which the UI turns into one clear message.
 */
@Singleton
class FirebaseProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val isConfigured: Boolean by lazy { FirebaseApp.getApps(context).isNotEmpty() }

    private val authInstance: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val firestoreInstance: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private val storageInstance: FirebaseStorage by lazy { FirebaseStorage.getInstance() }

    fun auth(): FirebaseAuth {
        requireConfigured()
        return authInstance
    }

    fun firestore(): FirebaseFirestore {
        requireConfigured()
        return firestoreInstance
    }

    fun storage(): FirebaseStorage {
        requireConfigured()
        return storageInstance
    }

    private fun requireConfigured() {
        if (!isConfigured) throw BackendUnavailableException()
    }
}
