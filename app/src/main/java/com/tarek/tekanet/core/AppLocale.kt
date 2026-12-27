package com.tarek.tekanet.core

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Arabic wording and layout whatever the phone's language is, Latin digits in every number.
 *
 * Applied in the Application as well as the Activity. Only the Activity was wrapped, so
 * every string built from the application context - the limit-stage notice, the VPN
 * notice, the app-blocked notice - followed the phone's locale instead: a percentage
 * printed in Arabic-Indic digits in the shade while the app showed 25, and an English
 * phone got the English plural in a notice written in Arabic.
 */
object AppLocale {

    private const val TAG = "ar-EG-u-nu-latn"

    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(TAG)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
