package com.tk.quicksearch.search.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class AppGridRtlDragTest {
    @Test
    fun `screen delta is unchanged in LTR`() {
        assertEquals(42f, screenToGridDeltaX(42f, isRtl = false))
        assertEquals(-42f, screenToGridDeltaX(-42f, isRtl = false))
    }

    @Test
    fun `screen delta is mirrored in RTL`() {
        // Dragging right on screen moves toward the grid's start edge in RTL.
        assertEquals(-42f, screenToGridDeltaX(42f, isRtl = true))
        assertEquals(42f, screenToGridDeltaX(-42f, isRtl = true))
    }

    @Test
    fun `delta conversion is its own inverse`() {
        assertEquals(17f, screenToGridDeltaX(screenToGridDeltaX(17f, isRtl = true), isRtl = true))
    }

    @Test
    fun `grid position maps to layout position`() {
        assertEquals(30f, gridToLayoutX(30f, gridWidth = 500f, isRtl = false))
        assertEquals(470f, gridToLayoutX(30f, gridWidth = 500f, isRtl = true))
    }

    @Test
    fun `dragging the first RTL item left reaches the next column`() {
        // Five 80px items with 20px spacing; in RTL column 0 sits at the right edge.
        val cellWidth = 100f
        val itemWidth = 80f
        val columnCenter = itemWidth / 2f
        // The finger drags the first item one cell to the left on screen.
        val gridCenterX = columnCenter + screenToGridDeltaX(-cellWidth, isRtl = true)
        assertEquals(1, (gridCenterX / cellWidth).toInt())
        // In LTR the same leftward drag stays clamped at column 0.
        val ltrCenterX = columnCenter + screenToGridDeltaX(-cellWidth, isRtl = false)
        assertEquals(0, (ltrCenterX / cellWidth).toInt().coerceAtLeast(0))
    }
}
