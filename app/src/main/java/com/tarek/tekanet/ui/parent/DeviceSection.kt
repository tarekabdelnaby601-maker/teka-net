package com.tarek.tekanet.ui.parent

/** The areas of one device's controls, each on its own page behind the hub. */
enum class DeviceSection(val key: String) {
    QUOTA("quota"),
    BLOCKING("blocking"),
    PERMISSIONS("permissions");

    companion object {
        fun fromKey(value: String?): DeviceSection =
            entries.firstOrNull { it.key == value } ?: QUOTA
    }
}
