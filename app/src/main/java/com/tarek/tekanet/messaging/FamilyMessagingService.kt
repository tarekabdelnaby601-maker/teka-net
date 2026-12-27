package com.tarek.tekanet.messaging

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.tarek.tekanet.data.repository.DeviceSync
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Phase 1 only keeps this phone's FCM token current. Command delivery arrives in a
 * later phase; the service is registered now so the token exists when it does.
 */
@AndroidEntryPoint
class FamilyMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var deviceSync: DeviceSync

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch { runCatching { deviceSync.syncNow() } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // No notification channels in phase 1; nothing to show yet.
    }
}
