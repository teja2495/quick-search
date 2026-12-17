package com.tk.quicksearch.widgetsPanel

import com.tk.quicksearch.search.core.ItemPriorityConfig.ItemType
import org.junit.Assert.assertEquals
import org.junit.Test

class HomePinnedWidgetsTest {
    private val order = listOf(ItemType.APPS_SECTION, ItemType.UPCOMING_ALARM, ItemType.NOTES_SECTION)

    private fun widget(
        id: Int,
        anchor: String,
        order: Int = 0,
    ) = PanelWidgetInfo(
        appWidgetId = id,
        providerPackage = "pkg",
        providerClassName = "cls",
        home = HomeWidgetPlacement(anchor = anchor, order = order, column = 0, columnSpan = 4, rowSpan = 2),
    )

    private fun List<HomeLayoutEntry>.keys(): List<Any> = map { it.key }

    @Test
    fun widgetsSitBeforeTheirAnchorAndUnknownAnchorsGoToTheEnd() {
        val entries =
            homeLayoutEntries(
                layoutOrder = order,
                isReversed = false,
                widgets =
                    listOf(
                        widget(2, ItemType.NOTES_SECTION.name, order = 1),
                        widget(1, ItemType.NOTES_SECTION.name, order = 0),
                        widget(3, "MISSING"),
                    ),
            )

        assertEquals(
            listOf(ItemType.APPS_SECTION, ItemType.UPCOMING_ALARM, 1, 2, ItemType.NOTES_SECTION, 3),
            entries.keys(),
        )
    }

    @Test
    fun widgetsCanSitNextToTheAppGridAndAtAGlance() {
        val entries =
            homeLayoutEntries(
                layoutOrder = order,
                isReversed = false,
                widgets =
                    listOf(
                        widget(3, ItemType.NOTES_SECTION.name, order = 0),
                        widget(2, ItemType.UPCOMING_ALARM.name, order = 0),
                        widget(1, ItemType.APPS_SECTION.name, order = 5),
                    ),
            )

        assertEquals(
            listOf(1, ItemType.APPS_SECTION, 2, ItemType.UPCOMING_ALARM, 3, ItemType.NOTES_SECTION),
            entries.keys(),
        )
    }

    @Test
    fun reversedLayoutKeepsWidgetsNextToTheSameItem() {
        val entries =
            homeLayoutEntries(
                layoutOrder = order.reversed(),
                isReversed = true,
                widgets = listOf(widget(1, ItemType.UPCOMING_ALARM.name)),
            )

        assertEquals(
            listOf(ItemType.NOTES_SECTION, ItemType.UPCOMING_ALARM, 1, ItemType.APPS_SECTION),
            entries.keys(),
        )
    }

    @Test
    fun movingAWidgetRewritesAnchorsForItsNewNeighbours() {
        val widgets =
            listOf(
                widget(1, ItemType.NOTES_SECTION.name, order = 0),
                widget(2, ItemType.NOTES_SECTION.name, order = 1),
            )
        val visual = homeLayoutEntries(order, isReversed = false, widgets = widgets)

        // Remaining: APPS, ALARM, 2, NOTES -> drop widget 1 at the end.
        val moved = moveHomeWidget(visual, widgetId = 1, targetIndex = 4, isReversed = false)

        val placements = moved.associate { it.appWidgetId to it.home!!.let { home -> home.anchor to home.order } }
        assertEquals(ItemType.NOTES_SECTION.name to 0, placements[2])
        assertEquals(HOME_WIDGET_ANCHOR_END to 0, placements[1])
    }

    @Test
    fun movingAWidgetInReversedLayoutUsesLogicalAnchors() {
        val widgets = listOf(widget(1, ItemType.NOTES_SECTION.name))
        val visual = homeLayoutEntries(order.reversed(), isReversed = true, widgets = widgets)

        // Remaining visual: NOTES, ALARM, APPS -> place widget visually above NOTES (top).
        val moved = moveHomeWidget(visual, widgetId = 1, targetIndex = 0, isReversed = true)

        assertEquals(HOME_WIDGET_ANCHOR_END, moved.single().home!!.anchor)
    }

    @Test
    fun movingAWidgetAboveOrBelowTheAppGridIsAllowed() {
        val widgets = listOf(widget(1, ItemType.NOTES_SECTION.name))

        // Remaining: APPS, ALARM, NOTES -> the top goes above the app grid, index 1 just below it.
        val visual = homeLayoutEntries(order, isReversed = false, widgets = widgets)
        assertEquals(
            ItemType.APPS_SECTION.name,
            moveHomeWidget(visual, widgetId = 1, targetIndex = 0, isReversed = false).single().home!!.anchor,
        )
        assertEquals(
            ItemType.UPCOMING_ALARM.name,
            moveHomeWidget(visual, widgetId = 1, targetIndex = 1, isReversed = false).single().home!!.anchor,
        )
        assertEquals(true, canMoveHomeWidgetTo(visual, widgetId = 1, targetIndex = 0, isReversed = false))

        // Reversed remaining: NOTES, ALARM, APPS -> the bottom goes below the app grid.
        val reversed = homeLayoutEntries(order.reversed(), isReversed = true, widgets = widgets)
        assertEquals(
            ItemType.APPS_SECTION.name,
            moveHomeWidget(reversed, widgetId = 1, targetIndex = 3, isReversed = true).single().home!!.anchor,
        )
        assertEquals(true, canMoveHomeWidgetTo(reversed, widgetId = 1, targetIndex = 2, isReversed = true))
    }
}
