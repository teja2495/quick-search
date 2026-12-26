package com.tk.quicksearch.widgets.screenTimeWidget

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTimeWidgetLayoutTest {
    @Test
    fun `tall wide widget lists the apps under a large total`() {
        val layout = layout(width = 358, height = 232)

        assertFalse(layout.sideBySide)
        assertTrue(layout.showTitle)
        assertTrue(layout.showNames)
        assertEquals(3, layout.rowCount)
        assertEquals(ScreenTimeWidgetDimens.LARGE_TOTAL_FONT_SIZE, layout.maxTotalFontSize)
    }

    @Test
    fun `two rows on Home list all three named apps under one line`() {
        for (scale in listOf(1f, 1.08f, 1.15f)) {
            val layout = resolveScreenTimeWidgetLayout(352.dp, 168.dp, scale, appCount = 3)

            assertTrue("at $scale", layout.inlineTotal)
            assertFalse(layout.sideBySide)
            assertTrue(layout.showNames)
            assertEquals(3, layout.rowCount)
            assertEquals(ScreenTimeRowStyle.LARGE.fontSize, layout.rowStyle.fontSize)
        }
    }

    @Test
    fun `short wide widget puts all three apps beside the total`() {
        val layout = layout(width = 358, height = 100)

        assertTrue(layout.sideBySide)
        assertTrue(layout.showNames)
        assertEquals(3, layout.rowCount)
    }

    @Test
    fun `shortest widget shows only the total`() {
        val wide = layout(width = 352, height = 80)
        assertEquals(0, wide.rowCount)
        assertFalse(wide.sideBySide)
        assertTrue(wide.inlineTotal)

        val medium = layout(width = 250, height = 80)
        assertEquals(0, medium.rowCount)
        assertFalse(medium.inlineTotal)
        assertFalse(medium.showTitle)
    }

    @Test
    fun `short widget without room for names keeps icons and times`() {
        val layout = layout(width = 250, height = 130)

        assertTrue(layout.sideBySide)
        assertFalse(layout.showNames)
        assertEquals(3, layout.rowCount)
    }

    @Test
    fun `narrow widget drops names, and the title until it fits`() {
        val square = layout(width = 171, height = 171)
        assertFalse(square.sideBySide)
        assertFalse(square.showNames)
        assertFalse(square.showTitle)
        assertEquals(3, square.rowCount)

        assertTrue(layout(width = 171, height = 220).showTitle)
    }

    @Test
    fun `without apps the title always shows`() {
        assertTrue(layout(width = 110, height = 80, apps = 0).showTitle)
        assertFalse(layout(width = 358, height = 100, apps = 0).sideBySide)
    }

    @Test
    fun `content never outgrows the widget`() {
        for (width in 110..400 step 10) {
            for (height in 80..400 step 5) {
                for (scale in listOf(0.8f, 1f, 1.3f)) {
                    val layout = resolveScreenTimeWidgetLayout(width.dp, height.dp, scale, appCount = 3)
                    val textScale = scale.coerceAtLeast(1f)
                    val summary =
                        when {
                            layout.sideBySide -> 0.dp
                            layout.rowStyle == ScreenTimeRowStyle.LARGE -> ScreenTimeWidgetDimens.LARGE_TOTAL_HEIGHT
                            else -> ScreenTimeWidgetDimens.TOTAL_HEIGHT
                        } + if (!layout.sideBySide && !layout.inlineTotal && layout.showTitle) ScreenTimeWidgetDimens.TITLE_HEIGHT else 0.dp
                    val used = summary * textScale + layout.gap + layout.rowHeight * layout.rowCount
                    val available = height.dp - ScreenTimeWidgetDimens.CONTENT_PADDING * 2
                    assertTrue("$width x $height at $scale: $used > $available", used <= available + 0.01.dp)
                }
            }
        }
    }

    @Test
    fun `card fills a normal slot and stops growing in a tall one`() {
        assertEquals(232.dp, screenTimeCardHeight(232.dp, textScale = 1f))
        assertEquals(ScreenTimeWidgetDimens.MAX_CARD_HEIGHT, screenTimeCardHeight(546.dp, textScale = 1f))
        assertEquals(ScreenTimeWidgetDimens.MAX_CARD_HEIGHT, screenTimeCardHeight(546.dp, textScale = 0.8f))
    }

    private fun layout(
        width: Int,
        height: Int,
        apps: Int = 3,
    ) = resolveScreenTimeWidgetLayout(width.dp, height.dp, textScale = 1f, appCount = apps)
}
