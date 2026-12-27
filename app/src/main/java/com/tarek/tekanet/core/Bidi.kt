package com.tarek.tekanet.core

/**
 * Bidi isolation for Latin text inside Arabic sentences.
 *
 * "Teka net" is Latin in an Arabic UI. Dropped into the middle of an Arabic line
 * without isolation, the neutrals around it (the space, the colon, the dash) can flip
 * and the name jumps to the wrong end of the sentence. FSI ... PDI marks the run as
 * "this is a foreign phrase" so the surrounding Arabic stays in its own order.
 *
 * The app label itself is left plain: a standalone label is never reordered.
 */
object Bidi {
    private const val FIRST_STRONG_ISOLATE = '\u2068'
    private const val POP_DIRECTIONAL_ISOLATE = '\u2069'

    fun isolate(value: String): String = "$FIRST_STRONG_ISOLATE$value$POP_DIRECTIONAL_ISOLATE"
}
