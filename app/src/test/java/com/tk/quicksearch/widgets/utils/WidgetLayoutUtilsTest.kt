package com.tk.quicksearch.widgets.utils

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetLayoutUtilsTest {
    private val gap = 2.dp

    @Test
    fun `buttons wrap into as many rows as needed without a height limit`() {
        // (256 + 2) / (48 + 2) = 5 columns.
        val grid = WidgetLayoutUtils.customButtonsGrid(count = 6, availableWidth = 256.dp, gap = gap)

        assertEquals(5, grid.columns)
        assertEquals(2, grid.rows)
        assertEquals((58 + 48).dp, grid.barHeight)
    }

    @Test
    fun `a single row makes a 58dp bar`() {
        val grid = WidgetLayoutUtils.customButtonsGrid(count = 3, availableWidth = 256.dp, gap = gap)

        assertEquals(1, grid.rows)
        assertEquals(58.dp, grid.barHeight)
    }

    @Test
    fun `rows stop at what the widget height fits`() {
        val oneRow = WidgetLayoutUtils.customButtonsGrid(count = 12, availableWidth = 256.dp, gap = gap, availableHeight = 90.dp)
        val twoRows = WidgetLayoutUtils.customButtonsGrid(count = 12, availableWidth = 256.dp, gap = gap, availableHeight = 120.dp)

        assertEquals(1, oneRow.rows)
        assertEquals(5, oneRow.capacity)
        assertEquals(2, twoRows.rows)
    }

    @Test
    fun `a wider widget fits six buttons in one row`() {
        val grid = WidgetLayoutUtils.customButtonsGrid(count = 6, availableWidth = 298.dp, gap = gap, availableHeight = 58.dp)

        assertEquals(6, grid.columns)
        assertEquals(1, grid.rows)
    }

    @Test
    fun `large icons keep cells tight so two rows fit one launcher row`() {
        // The 200% icon (40dp) in a 117dp tall widget, as on a One UI 4x1 placement.
        val cell = WidgetLayoutUtils.customButtonCellSize(40.dp)
        val grid = WidgetLayoutUtils.customButtonsGrid(count = 8, availableWidth = 377.dp, gap = gap, availableHeight = 117.dp, cellSize = cell)

        assertEquals(48.dp, cell)
        assertEquals(2, grid.rows)
        assertEquals(106.dp, grid.barHeight)
    }

    @Test
    fun `bar padding gives way before a row is dropped`() {
        val cell = 56.dp
        val grid = WidgetLayoutUtils.customButtonsGrid(count = 12, availableWidth = 256.dp, gap = gap, availableHeight = 117.dp, cellSize = cell)

        assertEquals(4, grid.columns)
        assertEquals(2, grid.rows)
        assertEquals(117.dp, grid.barHeight)
    }

    @Test
    fun `small icons keep the minimum touch target`() {
        assertEquals(48.dp, WidgetLayoutUtils.customButtonCellSize(16.dp))
    }

    @Test
    fun `the mic takes one of the search bar's side containers`() {
        // (360 - 12 - 60) / 68 = 4 containers.
        assertEquals(4, searchCapacity(width = 360, showMic = false))
        assertEquals(3, searchCapacity(width = 360, showMic = true))
    }

    @Test
    fun `search bar side containers stay within Glance's child limit`() {
        assertEquals(9, searchCapacity(width = 1200, showMic = false))
        assertEquals(8, searchCapacity(width = 1200, showMic = true))
    }

    private fun searchCapacity(width: Int, showMic: Boolean): Int =
        WidgetLayoutUtils.searchShortcutCapacity(
            widgetWidth = width.dp,
            innerWidth = width.dp,
            showLabel = false,
            showSearchIcon = true,
            iconSize = 22.dp,
            showMic = showMic,
        )
}
