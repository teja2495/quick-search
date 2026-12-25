package com.tk.quicksearch.shared.util

import java.time.DayOfWeek
import java.time.temporal.WeekFields
import java.util.Locale

private const val FIRST_DAY_KEYWORD = "fw"

/**
 * This display language with [systemLocale]'s first day of the week. The languages picked in the app
 * mostly have no region ("en"), which would otherwise start every week on that language's default day.
 */
internal fun Locale.withWeekStartOf(systemLocale: Locale): Locale =
    runCatching {
        val builder = Locale.Builder().setLocale(this)
        // Older Android versions ignore the first day keyword and only look at the region.
        if (country.isEmpty() && systemLocale.country.isNotEmpty()) builder.setRegion(systemLocale.country)
        builder.setUnicodeLocaleKeyword(FIRST_DAY_KEYWORD, systemLocale.weekStart().name.take(3).lowercase(Locale.ROOT)).build()
    }.getOrDefault(this)

/** The day set in Android's regional preferences, carried by the locale, or else its region's. */
private fun Locale.weekStart(): DayOfWeek {
    val chosen = getUnicodeLocaleType(FIRST_DAY_KEYWORD)
    return DayOfWeek.entries.firstOrNull { it.name.take(3).equals(chosen, ignoreCase = true) }
        ?: WeekFields.of(this).firstDayOfWeek
}
