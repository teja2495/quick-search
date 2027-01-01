package com.tk.quicksearch.search.searchScreen.components

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickActionPillRowTest {
    @Test
    fun pillsKeepNaturalWidthsWhenTheyFit() {
        assertEquals(listOf(70, 72, 94, 48), fitWidths(listOf(70, 72, 94, 48), listOf(38, 40, 62, 0), 347))
    }

    @Test
    fun everyLabelShrinksByTheSameFraction() {
        // Labels keep 90 of 120: 3/4 each, on top of 30 of icon and padding per pill.
        assertEquals(listOf(45, 60, 75), fitWidths(listOf(50, 70, 90), listOf(20, 40, 60), 180))
    }

    @Test
    fun iconOnlyPillsKeepTheirWidth() {
        assertEquals(listOf(48, 80), fitWidths(listOf(48, 130), listOf(0, 100), 128))
    }
}
