package com.tk.quicksearch.search.apps.speedBump

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedBumpPauseHistoryTest {
    private val today = LocalDate.of(2026, 3, 10)

    @Test
    fun `first three pauses are immediate and later ones wait`() {
        assertEquals(
            listOf(0L, 0L, 0L, 30_000L, 30_000L),
            (0..4).map(SpeedBumpPauseHistory::waitMillis),
        )
    }

    @Test
    fun `count only applies to the day it was stored`() {
        val stored = SpeedBumpPauseHistory.encode(today, 2)
        assertEquals(2, SpeedBumpPauseHistory.countOn(today, stored))
        assertEquals(0, SpeedBumpPauseHistory.countOn(today.plusDays(1), stored))
    }

    @Test
    fun `missing or malformed history counts as no pauses`() {
        listOf(null, "", "abc", "1:2:3", "${today.toEpochDay()}:x").forEach {
            assertEquals(0, SpeedBumpPauseHistory.countOn(today, it))
        }
    }
}
