package com.tk.quicksearch.search.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCategorySectionLayoutTest {
    private val metrics =
        AppCategorySectionMetrics(
            collapsedHeadingHeight = 56f,
            expandedHeadingHeight = 48f,
            rowSpacing = 4f,
            sectionGap = 12f,
        )

    private fun layout(progress: Float, rows: Int = 3) = AppCategorySectionLayout(progress, rows, 90f, metrics)

    /** Total height of a section's grid items, with the grid's spacing between them. */
    private fun AppCategorySectionLayout.sectionBottom() = footerTop + footerHeight

    @Test
    fun collapsedSectionIsOneHeadingCard() {
        val layout = layout(0f)
        assertEquals(0, layout.visibleRowCount)
        assertEquals(0f, layout.contentTop, 0f)
        assertEquals(56f, layout.contentBottom, 0f)
        assertEquals(56f, layout.headingHeight, 0f)
        assertEquals(68f, layout.sectionBottom(), 0f)
    }

    @Test
    fun expandedSectionFitsEveryRow() {
        val layout = layout(1f)
        assertEquals(3, layout.visibleRowCount)
        assertEquals(52f, layout.contentTop, 0f)
        assertEquals(layout.contentTop, layout.rowTop(0), 0f)
        assertEquals(90f, layout.revealedRowHeight(2), 0f)
        assertEquals(layout.rowTop(2) + 90f, layout.contentBottom, 0f)
        assertEquals(0f, layout.contentOffset, 0f)
    }

    @Test
    fun sectionGrowsSmoothlyAsRowsJoin() {
        listOf(1, 3, 24).forEach { rows ->
            var previous = layout(0f, rows)
            for (step in 1..1000) {
                val next = layout(step / 1000f, rows)
                assertEquals(next.contentBottom + 12f, next.sectionBottom(), 0.01f)
                assertTrue(next.footerHeight >= 0f)
                assertTrue(next.visibleRowCount >= previous.visibleRowCount)
                assertTrue(next.contentBottom >= previous.contentBottom)
                previous = next
            }
        }
    }
}
