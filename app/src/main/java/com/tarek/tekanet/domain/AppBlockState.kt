package com.tarek.tekanet.domain

/**
 * Who cut an app off the network.
 *
 * The distinction is part of the model, not something a screen works out for itself: an
 * app the parent blocked cannot be unblocked from the child's phone, and an app the child
 * blocked is his to undo. Both are enforced the same way; only the owner of the decision
 * differs.
 */
data class AppBlockState(
    val parentBlocked: Set<String> = emptySet(),
    val childBlocked: Set<String> = emptySet(),
) {
    /** Everything the tunnel must drop. */
    val effective: Set<String> get() = parentBlocked + childBlocked

    fun isBlocked(packageName: String): Boolean = packageName in parentBlocked || packageName in childBlocked

    /** True when the child may not change this app's state at all. */
    fun lockedByParent(packageName: String): Boolean = packageName in parentBlocked
}

/** The parent's blocks that are really enforced: none while the blocking area is switched off. */
fun com.tarek.tekanet.data.model.DeviceSettings.watchesBackground(): Boolean =
    backgroundBlocked.isNotEmpty() &&
        com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(this, com.tarek.tekanet.domain.features.FeatureId.BLOCKING)

fun com.tarek.tekanet.data.model.DeviceSettings.enforcedBlocks(): Set<String> =
    if (com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(this, com.tarek.tekanet.domain.features.FeatureId.BLOCKING)
    ) {
        blockedApps.toSet()
    } else {
        emptySet()
    }
