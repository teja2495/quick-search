package com.tk.quicksearch.search.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoOpenQueryTrackerTest {
    @Test
    fun typingMarksTheQueryUntilItIsConsumed() {
        val tracker = AutoOpenQueryTracker()
        tracker.onTyped("ma", "map")
        assertEquals(AutoOpenQuery("map", isSpoken = false), tracker.pendingQuery)
        tracker.consume()
        assertNull(tracker.pendingQuery)
    }

    @Test
    fun deletingOrClearingCancelsThePendingQuery() {
        val tracker = AutoOpenQueryTracker()
        tracker.onTyped("ma", "map")
        tracker.onTyped("map", "ma")
        assertNull(tracker.pendingQuery)
        tracker.onTyped("ma", "")
        assertNull(tracker.pendingQuery)
    }

    @Test
    fun replacingTheQueryCountsAsTyping() {
        val tracker = AutoOpenQueryTracker()
        tracker.onTyped("gmial", "gmail")
        assertEquals(AutoOpenQuery("gmail", isSpoken = false), tracker.pendingQuery)
    }

    @Test
    fun spokenQueriesAreMarkedAndTypingReplacesThem() {
        val tracker = AutoOpenQueryTracker()
        tracker.onSpoken("open maps")
        assertEquals(AutoOpenQuery("open maps", isSpoken = true), tracker.pendingQuery)
        tracker.onTyped("open maps", "open maps n")
        assertEquals(AutoOpenQuery("open maps n", isSpoken = false), tracker.pendingQuery)
    }
}
