package com.tarek.tekanet.core

import android.content.Intent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Carries a pairing code from a scanned QR (tekanet://pair?code=123456) into the
 * join screen. The code is only prefilled; the person still taps "ربط".
 */
@Singleton
class DeepLinkRelay @Inject constructor() {

    private val _code = MutableStateFlow<String?>(null)
    val code: StateFlow<String?> = _code.asStateFlow()

    fun consume(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != AppConstants.PAIRING_DEEP_LINK_SCHEME) return
        if (data.host != AppConstants.PAIRING_DEEP_LINK_HOST) return
        val digits = data.getQueryParameter("code").orEmpty().filter { it.isDigit() }
        if (digits.length == AppConstants.PAIRING_CODE_LENGTH) _code.value = digits
    }

    fun clear() {
        _code.value = null
    }
}
