package com.tarek.tekanet.data.repository

import javax.inject.Inject
import javax.inject.Singleton

/**
 * True while a system picker is open on top of the parent's screen.
 *
 * The picker pauses the activity, the parent's re-lock fires on pause, and the graph pops
 * to the lock screen, which takes the screen that is waiting for the result out of
 * composition. The result then arrives at nobody: the picked APK was lost and the parent
 * landed on the code screen with no explanation. The lock waits for the picker to close.
 */
@Singleton
class PickerHold @Inject constructor() {

    @Volatile
    var open: Boolean = false
}
