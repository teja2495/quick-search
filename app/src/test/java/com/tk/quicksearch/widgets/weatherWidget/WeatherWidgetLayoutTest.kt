package com.tk.quicksearch.widgets.weatherWidget

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherWidgetLayoutTest {
    private val fullDay =
        WeatherWidgetParts(hourCount = 12, hasChance = true, hasOutlook = true, hasAlerts = true)

    private fun layout(
        width: Int,
        height: Int,
        textScale: Float = 1f,
        parts: WeatherWidgetParts = fullDay,
    ) = resolveWeatherWidgetLayout(width.dp, height.dp, textScale, parts)

    @Test
    fun `one cell shows the icon over the temperature`() {
        val layout = layout(width = 80, height = 90)
        assertEquals(WeatherWidgetArrangement.MINI, layout.arrangement)
        assertTrue(layout.showIcon)
        assertFalse(layout.showHighLow)
    }

    @Test
    fun `a square shows the condition and high and low but no hours`() {
        val layout = layout(width = 160, height = 150)
        assertEquals(WeatherWidgetArrangement.COMPACT, layout.arrangement)
        assertTrue(layout.showCondition)
        assertTrue(layout.showHighLow)
        assertEquals(0, layout.hourCount)
    }

    @Test
    fun `one wide row shows only the header`() {
        val layout = layout(width = 340, height = 80)
        assertEquals(WeatherWidgetArrangement.WIDE, layout.arrangement)
        assertTrue(layout.showCondition)
        assertTrue(layout.showHighLow)
        assertFalse(layout.showLocation)
        assertFalse(layout.showOutlook)
        assertEquals(0, layout.hourCount)
    }

    @Test
    fun `one tall row spaces the place from the header`() {
        val layout = layout(width = 334, height = 97)
        assertTrue(layout.showLocation)
        assertTrue(layout.locationGap >= 8.dp)
    }

    @Test
    fun `two wide rows add the hourly strip`() {
        val layout = layout(width = 320, height = 180)
        assertEquals(6, layout.hourCount)
        assertTrue(layout.showHourChance)
        assertFalse(layout.showAlerts)
    }

    @Test
    fun `two tall rows leave the outlook and alerts out rather than squeeze them in`() {
        listOf(0.7f, 0.8f, 0.85f, 0.9f, 1f).forEach { textScale ->
            val layout = layout(width = 334, height = 217, textScale = textScale)
            assertTrue(layout.hourCount > 0)
            assertTrue(layout.showLocation)
            assertFalse(layout.showOutlook)
            assertFalse(layout.showAlerts)
            assertFalse(layout.showAttribution)
        }
    }

    @Test
    fun `three rows show everything`() {
        val layout = layout(width = 334, height = 336)
        assertTrue(layout.showOutlook)
        assertTrue(layout.showAlerts)
        assertTrue(layout.showAttribution)
    }

    @Test
    fun `a tall wide widget shows the whole card`() {
        val layout = layout(width = 360, height = 330)
        assertTrue(layout.showLocation)
        assertTrue(layout.showOutlook)
        assertTrue(layout.showAlerts)
        assertTrue(layout.showAttribution)
        assertTrue(layout.hourCount > 0)
        assertEquals(WeatherWidgetHeaderStyle.LARGE, layout.headerStyle)
    }

    @Test
    fun `larger text shows fewer hours`() {
        assertTrue(layout(340, 260, textScale = 1.4f).hourCount < layout(340, 260).hourCount)
    }

    @Test
    fun `parts without data are left out`() {
        val layout =
            layout(
                width = 360,
                height = 400,
                parts = WeatherWidgetParts(hourCount = 2, hasChance = false, hasOutlook = false, hasAlerts = false),
            )
        assertFalse(layout.showOutlook)
        assertFalse(layout.showAlerts)
        assertEquals(0, layout.hourCount)
    }
}
