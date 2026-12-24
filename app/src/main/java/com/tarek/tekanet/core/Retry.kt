package com.tarek.tekanet.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen

/**
 * Keeps a snapshot listener alive across a network blip.
 *
 * A Firestore listener closes on its first error and never reopens. Every stream a screen
 * reads is wrapped in this, so one dropped connection cannot freeze a screen on its last
 * list for the life of the process.
 *
 * Two exceptions are not retried: cancellation, which is not a failure, and a permission
 * denial, which will never succeed by waiting.
 */
fun <T> Flow<T>.retryWithBackoff(maxDelayMillis: Long = 60_000L): Flow<T> =
    retryWhen { cause, attempt ->
        if (cause is CancellationException) return@retryWhen false
        val denied = (cause as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        if (denied) return@retryWhen false
        val step = 2_000L shl attempt.coerceAtMost(5L).toInt()
        delay(step.coerceAtMost(maxDelayMillis))
        true
    }
