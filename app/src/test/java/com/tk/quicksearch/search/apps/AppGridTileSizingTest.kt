package com.tk.quicksearch.search.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

class AppGridTileSizingTest {
    @Test
    fun `every column count fits and stays centered at any width and density`() {
        for (dpi in 120..640) {
            val density = dpi / 160f
            val spacing = 12f * density
            for (widthDp in 280..1000 step 7) {
                val width = (widthDp * density).roundToInt()
                for (columns in 1..10) {
                    val sizing = appGridTileSizing(width, columns, spacing)
                    val case = "dpi=$dpi width=$width columns=$columns $sizing"
                    val gaps = columns - 1
                    // What FlowRow checks before it wraps a tile.
                    val fitWidth = sizing.tileWidthPx * columns + ceil(spacing).toInt() * gaps
                    assertTrue(case, fitWidth <= width)

                    val placedWidth = sizing.tileWidthPx * columns + spacing.roundToInt() * gaps
                    val endGap = width - placedWidth - sizing.centeringOffsetPx
                    assertTrue(case, abs(endGap - sizing.centeringOffsetPx) <= 1)
                }
            }
        }
    }

    /** Issue 594: a 720px screen at 202 dpi with 16dp side padding wrapped the fifth app. */
    @Test
    fun `five columns fit on a 720px screen at 202 dpi`() {
        val sizing = appGridTileSizing(gridWidthPx = 680, columns = 5, spacingPx = 12f * 202 / 160f)

        assertEquals(AppGridTileSizing(tileWidthPx = 123, spacingPx = 15, centeringOffsetPx = 2), sizing)
    }

    @Test
    fun `single column uses the full width`() {
        assertEquals(680, appGridTileSizing(gridWidthPx = 680, columns = 1, spacingPx = 15.15f).tileWidthPx)
    }
}
