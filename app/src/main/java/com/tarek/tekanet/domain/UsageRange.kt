package com.tarek.tekanet.domain

/**
 * The five ranges the usage panel shows.
 *
 * In the domain rather than next to the chips: the view model picks the range and the
 * screen draws it, and a type that both of them hold does not belong in either one's file.
 */
enum class UsageRange { DAY, WEEK, MONTH, YEAR, FROM }
