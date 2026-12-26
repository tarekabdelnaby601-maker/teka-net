package com.tarek.tekanet.domain

import android.content.Context

/**
 * The day and month names the app writes dates with.
 *
 * They live in strings.xml and are installed once, from the Application, so no Arabic text
 * sits in the code that builds a label. The defaults below are the same words: they exist so
 * a unit test, which has no Context and no resources, still reads a real label instead of a
 * blank one.
 */
object DateNames {

    /** Sunday first, the order [java.util.Calendar.DAY_OF_WEEK] uses minus one. */
    private val DEFAULT_DAYS = listOf(
        "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت",
    )

    private val DEFAULT_MONTHS = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )

    @Volatile
    private var installedDays: List<String>? = null

    @Volatile
    private var installedMonths: List<String>? = null

    val days: List<String> get() = installedDays ?: DEFAULT_DAYS

    val months: List<String> get() = installedMonths ?: DEFAULT_MONTHS

    /** Called once from the Application, before any screen builds a label. */
    fun install(context: Context) {
        runCatching {
            installedDays = context.resources
                .getStringArray(com.tarek.tekanet.R.array.date_days).toList()
            installedMonths = context.resources
                .getStringArray(com.tarek.tekanet.R.array.date_months).toList()
        }
    }
}
