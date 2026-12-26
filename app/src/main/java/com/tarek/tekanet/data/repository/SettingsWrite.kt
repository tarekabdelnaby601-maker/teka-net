package com.tarek.tekanet.data.repository

import com.tarek.tekanet.data.model.DeviceSettings

/**
 * The fields one settings save sends to the document.
 *
 * Pure, and out of the repository so a test can hold the rule without a Firestore
 * document: only what this screen touched, at this screen's values, against the document as
 * the write itself reads it. A screen that has been open for minutes must not write its
 * stale copy of every key another screen changed in between.
 */
internal object SettingsWrite {

    /**
     * [base] is the document at write time. Null means it could not be read: then nothing
     * is known to be unchanged, and every key the caller holds is written rather than
     * guessing which ones moved.
     */
    fun fieldsToWrite(
        settings: DeviceSettings,
        base: DeviceSettings?,
        changedKeys: Set<String>?,
    ): Map<String, Any?> = if (changedKeys != null) {
        settings.changedFrom(base ?: DeviceSettings()).filterKeys { it in changedKeys }
    } else if (base == null) {
        settings.changedFrom(DeviceSettings())
    } else {
        settings.changedFrom(base)
    }
}
