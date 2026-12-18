package com.tk.quicksearch.search.searchScreen.components

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickActionPillRowTest {
    @Test
    fun pillsKeepNaturalWidthsWhenTheyFit() {
        assertEquals(listOf(70, 72, 94, 48), fitWidths(listOf(70, 72, 94, 48), 347))
    }

    @Test
    fun widestPillsGiveUpWidthFirst() {
        // 60 is shared after the 40 pill takes all it needs: 160 / 2 = 80 each.
        assertEquals(listOf(40, 80, 80), fitWidths(listOf(40, 100, 120), 200))
    }

    @Test
    fun equalSharesWhenEveryPillIsTooWide() {
        assertEquals(listOf(50, 50), fitWidths(listOf(100, 120), 100))
    }
}
