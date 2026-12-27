package com.tarek.tekanet.domain.selfcheck

import com.tarek.tekanet.data.model.DeviceSettings

/**
 * The settings a live run writes down before it changes anything.
 *
 * A string, because it lives in the preference store's marker and has to survive the
 * process being killed mid-run. It carries this phone's own block list as well: on a child
 * the run changes that list and never the document, and restoring the document's list there
 * erased every app the child had cut himself and turned the parent's blocks into local ones.
 *
 * No '|' anywhere: the preference store splits its file on it.
 */
data class LiveBaseline(
    val blockedApps: List<String>,
    /** This phone's own list on a child; null on a parent, which has none. */
    val childBlocks: Set<String>?,
    val perAppDataLimitsMb: Map<String, Int>,
    val perAppDataLimitsEnabled: Boolean,
    val monitoringEnabled: Boolean,
    val syncEnabled: Boolean,
) {

    /**
     * The document with these fields back as they were, every other field left alone.
     *
     * Only what the run changed is written: a restore is not a licence to put an old copy
     * of the whole document back over whatever the parent changed meanwhile.
     */
    fun applyTo(current: DeviceSettings): DeviceSettings = current.copy(
        blockedApps = blockedApps,
        perAppDataLimitsMb = perAppDataLimitsMb,
        perAppDataLimitsEnabled = perAppDataLimitsEnabled,
        monitoringEnabled = monitoringEnabled,
        syncEnabled = syncEnabled,
    )

    fun encode(): String = listOfNotNull(
        "blocked=" + blockedApps.joinToString(","),
        childBlocks?.let { "child=" + it.joinToString(",") },
        "mon=" + if (monitoringEnabled) "1" else "0",
        "sync=" + if (syncEnabled) "1" else "0",
        "capOn=" + if (perAppDataLimitsEnabled) "1" else "0",
        "caps=" + perAppDataLimitsMb.entries.joinToString(",") { "${it.key}:${it.value}" },
    ).joinToString(";")

    companion object {

        fun of(settings: DeviceSettings, childBlocks: Set<String>?): LiveBaseline = LiveBaseline(
            blockedApps = settings.blockedApps,
            childBlocks = childBlocks,
            perAppDataLimitsMb = settings.perAppDataLimitsMb,
            perAppDataLimitsEnabled = settings.perAppDataLimitsEnabled,
            monitoringEnabled = settings.monitoringEnabled,
            syncEnabled = settings.syncEnabled,
        )

        /**
         * Null when the string is not one of ours.
         *
         * A marker that cannot be read is not a restore: applying half of it would write a
         * document nobody wrote down. The three flags every version of this marker carries
         * are the test, so a marker from a build before the child's list was recorded still
         * decodes, with [childBlocks] null.
         */
        fun decode(raw: String): LiveBaseline? {
            if (raw.isBlank()) return null
            val parts = raw.split(';').mapNotNull { part ->
                val at = part.indexOf('=')
                if (at <= 0) null else part.substring(0, at) to part.substring(at + 1)
            }.toMap()
            if ("mon" !in parts || "sync" !in parts || "capOn" !in parts) return null
            return LiveBaseline(
                blockedApps = parts["blocked"].orEmpty().split(',').filter { it.isNotBlank() },
                childBlocks = parts["child"]?.let { value ->
                    value.split(',').filter { it.isNotBlank() }.toSet()
                },
                perAppDataLimitsMb = parts["caps"].orEmpty().split(',').mapNotNull { entry ->
                    val at = entry.indexOf(':')
                    if (at <= 0) {
                        null
                    } else {
                        entry.substring(at + 1).toIntOrNull()?.let { entry.substring(0, at) to it }
                    }
                }.toMap(),
                perAppDataLimitsEnabled = parts["capOn"] == "1",
                monitoringEnabled = parts["mon"] != "0",
                syncEnabled = parts["sync"] != "0",
            )
        }
    }
}
