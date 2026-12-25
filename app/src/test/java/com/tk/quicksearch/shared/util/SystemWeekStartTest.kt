package com.tk.quicksearch.shared.util

import java.time.DayOfWeek
import java.time.temporal.WeekFields
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemWeekStartTest {
    private fun weekStart(
        display: String,
        system: String,
    ): DayOfWeek =
        WeekFields.of(Locale.forLanguageTag(display).withWeekStartOf(Locale.forLanguageTag(system))).firstDayOfWeek

    @Test
    fun languageWithoutRegionUsesSystemRegion() {
        assertEquals(DayOfWeek.MONDAY, weekStart("en", "de-DE"))
        assertEquals(DayOfWeek.SUNDAY, weekStart("de", "en-US"))
    }

    @Test
    fun languageWithRegionKeepsItButUsesSystemWeekStart() {
        assertEquals(DayOfWeek.MONDAY, weekStart("pt-BR", "de-DE"))
        val locale = Locale.forLanguageTag("pt-BR").withWeekStartOf(Locale.forLanguageTag("de-DE"))
        assertEquals("BR", locale.country)
    }

    @Test
    fun regionalPreferenceWinsOverRegion() {
        assertEquals(DayOfWeek.MONDAY, weekStart("en-US", "en-US-u-fw-mon"))
        assertEquals(DayOfWeek.SATURDAY, weekStart("en", "de-DE-u-fw-sat"))
    }
}
