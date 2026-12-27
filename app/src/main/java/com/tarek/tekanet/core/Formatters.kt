package com.tarek.tekanet.core

import com.tarek.tekanet.R
import java.util.Locale

/**
 * Time formatting for the Arabic UI.
 *
 * Digits stay Latin everywhere (that is what phones in Egypt show for clocks and
 * codes). Values that could be mis-ordered inside an Arabic sentence are rendered
 * with an explicit LTR direction by the composable that shows them.
 */
object Formatters {

    /** "09:58" - minutes and seconds, zero padded. */
    fun countdown(remainingMillis: Long): String {
        val safe = remainingMillis.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    /** Human relative time, using Arabic plural rules. */
    fun relative(
        lastSeenMillis: Long,
        // The trusted clock: these values are stamped by the server, and a phone whose date
        // was moved printed "قبل 3 أيام" for something that happened a minute ago.
        nowMillis: Long = com.tarek.tekanet.core.TrustedClock.now(),
    ): UiText {
        val diff = (nowMillis - lastSeenMillis).coerceAtLeast(0L)
        return when {
            diff < 60_000L -> UiText.Res(R.string.just_now)
            diff < 3_600_000L -> UiText.Plural(R.plurals.minutes_ago, (diff / 60_000L).toInt())
            diff < 86_400_000L -> UiText.Plural(R.plurals.hours_ago, (diff / 3_600_000L).toInt())
            else -> UiText.Plural(R.plurals.days_ago, (diff / 86_400_000L).toInt())
        }
    }

    /** Splits a code into two equal groups so it reads easily on screen. */
    fun groupedCode(code: String): String {
        val half = AppConstants.PAIRING_CODE_LENGTH / 2
        return if (code.length == AppConstants.PAIRING_CODE_LENGTH) {
            "${code.take(half)} ${code.drop(half)}"
        } else {
            code
        }
    }
}
