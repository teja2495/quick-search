package com.tk.quicksearch.search.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedContactsGridOrderTest {
    @Test
    fun groupsContactsWhereTheFirstOneWas() {
        val order = listOf("file:a", "contact:1", "note:b", "contact:2")
        assertEquals(
            listOf("file:a", "contact:2", "contact:1", "note:b"),
            pinnedOrderWithContactsGrouped(order, listOf("contact:2", "contact:1")),
        )
    }

    @Test
    fun appendsContactsWhenOrderHasNone() {
        assertEquals(
            listOf("file:a", "contact:1"),
            pinnedOrderWithContactsGrouped(listOf("file:a"), listOf("contact:1")),
        )
    }

    @Test
    fun movingAContactMovesTheWholeGrid() {
        val order = listOf("file:a", "contact:1", "contact:2", "note:b")
        assertEquals(
            listOf("contact:1", "contact:2", "file:a", "note:b"),
            movePinnedOrderKey(order, "contact:2", moveUp = true),
        )
        assertEquals(
            listOf("file:a", "note:b", "contact:1", "contact:2"),
            movePinnedOrderKey(order, "contact:1", moveUp = false),
        )
    }

    @Test
    fun otherItemsStepOverTheGridAtOnce() {
        val order = listOf("file:a", "contact:1", "contact:2", "note:b")
        assertEquals(
            listOf("file:a", "note:b", "contact:1", "contact:2"),
            movePinnedOrderKey(order, "note:b", moveUp = true),
        )
        assertEquals(order, movePinnedOrderKey(order, "file:a", moveUp = true))
    }

    @Test
    fun ungroupedKeysMoveOneStepAtATime() {
        val order = listOf("file:a", "contact:1", "contact:2", "note:b")
        assertEquals(
            listOf("file:a", "contact:2", "contact:1", "note:b"),
            movePinnedOrderKey(order, "contact:2", moveUp = true, groupContacts = false),
        )
        assertEquals(
            listOf("file:a", "contact:1", "note:b", "contact:2"),
            movePinnedOrderKey(order, "note:b", moveUp = true, groupContacts = false),
        )
    }
}
