package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.DeviceSettings

/**
 * Why one app is blocked for the rest of today.
 *
 * The reason is kept with the block so the child phone can say *why* ("يوتيوب خلص الـ
 * 2 جيجا") instead of just going quiet, and so the parent alert carries the same words.
 */
data class AppBlock(val packageName: String, val limitMb: Int)

/**
 * The per-app data cap, decided from today's Wi-Fi usage.
 *
 * Pure, and recomputed from the phone's own counter on every check, so the block resets
 * by itself at the local day boundary and a restart cannot lose it. The caller owns the
 * "already told the child" bookkeeping.
 */
object AppLimits {

    private const val BYTES_PER_MB = 1_000_000L

    fun blocked(
        settings: DeviceSettings,
        bytesByPackage: Map<String, Long>,
    ): Map<String, AppBlock> {
        if (!settings.perAppDataLimitsEnabled) return emptyMap()
        if (!com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.APP_CAP)
        ) {
            return emptyMap()
        }

        val blocked = mutableMapOf<String, AppBlock>()
        settings.perAppDataLimitsMb.forEach { (packageName, limitMb) ->
            if (limitMb <= 0) return@forEach
            val used = bytesByPackage[packageName] ?: 0L
            if (used >= limitMb.toLong() * BYTES_PER_MB) {
                blocked[packageName] = AppBlock(packageName, limitMb)
            }
        }
        return blocked
    }

    /** "2 جيجا", the half of the sentence that says what ran out. */
    fun describe(block: AppBlock): com.tarek.tekanet.core.UiText =
        if (block.limitMb >= 1000 && block.limitMb % 1000 == 0) {
            com.tarek.tekanet.core.UiText.Res(
                com.tarek.tekanet.R.string.app_limit_gb,
                listOf((block.limitMb / 1000).toString()),
            )
        } else {
            com.tarek.tekanet.core.UiText.Res(
                com.tarek.tekanet.R.string.app_limit_mb,
                listOf(block.limitMb.toString()),
            )
        }
}
