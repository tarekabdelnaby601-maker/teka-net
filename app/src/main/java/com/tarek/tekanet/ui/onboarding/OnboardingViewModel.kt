package com.tarek.tekanet.ui.onboarding

import androidx.lifecycle.ViewModel
import com.tarek.tekanet.core.FirebaseProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    firebase: FirebaseProvider,
) : ViewModel() {
    val backendConfigured: Boolean = firebase.isConfigured
}
