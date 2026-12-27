package com.tarek.tekanet.core

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.tarek.tekanet.R
import com.tarek.tekanet.data.remote.PairingException
import com.tarek.tekanet.data.repository.ForeignSignatureException
import com.tarek.tekanet.data.repository.StaleBuildException
import com.tarek.tekanet.data.repository.NotOurAppException

/** Maps a failure from the data layer to one sentence the user can act on. */
fun Throwable.toUiText(): UiText = when (this) {
    is BackendUnavailableException -> UiText.Res(R.string.error_backend_missing)
    is NotOurAppException -> UiText.Res(R.string.error_update_not_ours)
    is ForeignSignatureException -> UiText.Res(R.string.error_update_foreign_signature)
    is StaleBuildException -> UiText.Res(R.string.error_update_stale_build)
    is FirebaseNetworkException -> UiText.Res(R.string.error_network)
    is PairingException -> when (this) {
        PairingException.Invalid -> UiText.Res(R.string.error_pair_invalid)
        PairingException.Expired -> UiText.Res(R.string.error_pair_expired)
        PairingException.AlreadyUsed -> UiText.Res(R.string.error_pair_used)
        PairingException.Malformed -> UiText.Res(R.string.join_error_length)
    }
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> UiText.Res(R.string.error_permission)
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        -> UiText.Res(R.string.error_network)
        else -> UiText.Res(R.string.error_generic)
    }
    else -> UiText.Res(R.string.error_generic)
}
