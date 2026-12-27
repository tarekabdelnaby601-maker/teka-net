package com.tarek.tekanet.data.repository

import android.net.Uri
import com.tarek.tekanet.data.model.UpdateInfo
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Publishes a picked APK on a scope of the app's, not a screen's.
 *
 * The parent's code lock is drawn on the next pause and clears the screen's view model with
 * it, so an upload started on viewModelScope was cancelled by the lock that arrived right
 * after the picker. The outcome is held here too, for whichever screen is alive when it
 * lands: the one that published, or the dashboard that opened after the lock.
 */
@Singleton
class PublishRunner @Inject constructor(
    private val apkPublisher: ApkPublisher,
) {

    /** What the last publish did: [error] null means it was uploaded. */
    data class Outcome(val info: UpdateInfo?, val error: Throwable?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _outcome = MutableStateFlow<Outcome?>(null)

    /** Read by the screen that shows it, and cleared the moment it is shown. */
    val outcome: StateFlow<Outcome?> = _outcome.asStateFlow()

    private val _publishing = MutableStateFlow(false)

    /**
     * An upload is running.
     *
     * Here, not in the screen's state: the code lock clears that state, and the parent was
     * left with no sign that his file was still going up.
     */
    val publishing: StateFlow<Boolean> = _publishing.asStateFlow()

    fun publish(familyId: String, uri: Uri, forced: Boolean) {
        _publishing.value = true
        scope.launch {
            try {
                val result = runCatching { apkPublisher.publish(familyId, uri, forced = forced) }
                _outcome.value = Outcome(result.getOrNull(), result.exceptionOrNull())
            } finally {
                _publishing.value = false
            }
        }
    }

    /**
     * Claims an outcome for one screen, so two live view models cannot both show it.
     *
     * False when another screen already took it: the dashboard sits in the back stack while
     * the update screen is open, and both collect the same emission.
     */
    fun consume(outcome: Outcome): Boolean = _outcome.compareAndSet(outcome, null)
}
