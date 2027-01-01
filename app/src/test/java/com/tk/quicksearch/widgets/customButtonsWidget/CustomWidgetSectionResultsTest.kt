package com.tk.quicksearch.widgets.customButtonsWidget

import org.junit.Assert.assertEquals
import org.junit.Test

class CustomWidgetSectionResultsTest {
    @Test
    fun recentItemsComeFirstAndOthersKeepTheirOrder() {
        val items = listOf("a", "b", "c", "d")

        assertEquals(listOf("d", "b", "a", "c"), items.recentFirst(listOf("d", "missing", "b", "d")) { it })
        assertEquals(items, items.recentFirst(emptyList()) { it })
    }
}
