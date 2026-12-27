package com.tarek.tekanet.data.repository

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Something is up that the parent's code lock must not interrupt.
 *
 * Locking pops the whole graph, and the screen holding a picker's launcher or a system
 * dialog goes with it: the picked file came back to nobody, and the permission dialog
 * reappeared over the code screen. Two things hold the lock off, each with its own flag so
 * one cannot clear the other: a publish picker, and the notification permission dialog.
 * `MainActivity` locks again the moment the app resumes with either set, so the code is
 * never skipped for longer than the thing that held it.
 */
@Singleton
class PickerHold @Inject constructor() {

    /** A publish picker is open. */
    @Volatile
    var picker: Boolean = false

    /** The notification permission dialog is up. */
    @Volatile
    var dialog: Boolean = false

    val open: Boolean get() = picker || dialog

    fun clear() {
        picker = false
        dialog = false
    }
}
