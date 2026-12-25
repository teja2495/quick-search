package com.tk.quicksearch.search.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppColumnsTest {
    @Test
    fun rangeFollowsTheWindowWidthExceptOnPhonesInLandscape() {
        fun range(width: Int, smallest: Int) = AppColumnsRange.forWindow(widthDp = width, smallestWidthDp = smallest)

        assertEquals(AppColumnsRange.NARROW, range(411, 411))
        assertEquals(AppColumnsRange.NARROW, range(479, 479))
        assertEquals(AppColumnsRange.WIDE, range(480, 480))
        assertEquals(AppColumnsRange.WIDE, range(599, 599))
        assertEquals(AppColumnsRange.MEDIUM, range(673, 673))
        assertEquals(AppColumnsRange.MEDIUM, range(839, 673))
        assertEquals(AppColumnsRange.EXPANDED, range(840, 673))
        assertEquals(AppColumnsRange.EXPANDED, range(1280, 800))
        // Phones in landscape keep the portrait range.
        assertEquals(AppColumnsRange.NARROW, range(915, 411))
        assertEquals(AppColumnsRange.WIDE, range(1000, 500))
        // A Configuration without a size reports 0.
        assertEquals(AppColumnsRange.NARROW, range(0, 0))
    }

    @Test
    fun everyDefaultIsOneOfItsOptions() {
        AppColumnsRange.entries.forEach { assertEquals(true, it.defaultColumns in it.options) }
    }

    @Test
    fun rangesAreSavedSeparatelyAndTheOldValueBecomesTheNarrowChoice() {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putInt(KEY, 5).apply()
        assertEquals(listOf(5, 5, 7, 9), prefs.getAppColumns(KEY).values())

        prefs.edit().putAppColumns(KEY, prefs.getAppColumns(KEY).with(AppColumnsRange.MEDIUM, 6)).apply()
        assertEquals(listOf(5, 5, 6, 9), prefs.getAppColumns(KEY).values())
        assertFalse(prefs.contains(KEY + AppColumnsRange.WIDE.keySuffix))

        prefs.edit().removeAppColumns(KEY).apply()
        assertEquals(AppColumns.Default, prefs.getAppColumns(KEY))
    }

    @Test
    fun outOfRangeSavedValuesUseTheNearestOption() {
        assertEquals(listOf(5, 6, 8, 10), AppColumns.read(KEY) { 99 }.values())
        assertEquals(listOf(4, 5, 6, 8), AppColumns.read(KEY) { 0 }.values())
    }

    @Test
    fun leavingCompactLayoutKeepsRangesChangedWhileItWasOn() {
        val prior = AppColumns.Default.with(AppColumnsRange.MEDIUM, 6)
        val changedInCompact = AppColumns.Densest.with(AppColumnsRange.EXPANDED, 8)

        assertEquals(listOf(5, 6, 8, 10), AppColumns.Densest.values())
        assertEquals(listOf(4, 5, 6, 8), changedInCompact.restoredFromDensest(prior).values())
    }

    private fun AppColumns.values() = AppColumnsRange.entries.map { this[it] }

    private companion object {
        const val KEY = "columns"
    }
}
