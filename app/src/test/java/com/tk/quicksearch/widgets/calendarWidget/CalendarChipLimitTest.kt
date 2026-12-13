package com.tk.quicksearch.widgets.calendarWidget

import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarChipLimitTest {
    @Test
    fun `a few busy days keep every slot`() {
        assertEquals(6, limitChipSlots(35, List(5) { 10 }, slots = 6))
    }

    @Test
    fun `a six-week month of busy days still shows one chip a day`() {
        assertEquals(1, limitChipSlots(42, List(42) { 10 }, slots = 6))
    }

    @Test
    fun `no events keeps the slots that fit`() {
        assertEquals(3, limitChipSlots(42, emptyList(), slots = 3))
    }
}
