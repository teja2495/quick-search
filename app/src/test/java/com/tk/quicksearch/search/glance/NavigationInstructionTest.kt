package com.tk.quicksearch.search.glance

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class NavigationInstructionTest {
    @Test
    fun turnsShowTheirArrow() {
        assertSame(NavigationArrows.TurnRight, parseNavigationInstruction("250 ft · Turn right onto Main St").icon)
        assertSame(NavigationArrows.SlightLeft, parseNavigationInstruction("1 mi · Keep left toward I-95").icon)
    }

    @Test
    fun textWithoutATurnShowsNoArrow() {
        listOf(
            "Continue on Wright St",
            "Head north",
            "0.5 mi · Main St",
            "1 mi · Take exit 5 toward Main St",
            "Rerouting",
        ).forEach { assertNull(it, parseNavigationInstruction(it).icon) }
    }
}
