package com.tk.quicksearch.shared.featureFlags

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenFeaturesTapCounterTest {
    private val counter = HiddenFeaturesTapCounter()

    private fun taps(count: Int, startMs: Long = 0L): List<Boolean> =
        List(count) { counter.onTap(startMs + it * 100L) }

    @Test
    fun onlyTheLastRequiredTapCompletes() {
        val results = taps(HiddenFeaturesTapCounter.REQUIRED_TAPS)

        assertTrue(results.last())
        assertFalse(results.dropLast(1).any { it })
    }

    @Test
    fun aSlowTapStartsOver() {
        taps(HiddenFeaturesTapCounter.REQUIRED_TAPS - 1)

        val later = 10_000L
        assertFalse(taps(HiddenFeaturesTapCounter.REQUIRED_TAPS - 1, later).any { it })
        assertTrue(counter.onTap(later + 600L))
    }

    @Test
    fun aCompletedRunNeedsAFullNewRun() {
        taps(HiddenFeaturesTapCounter.REQUIRED_TAPS)

        assertFalse(counter.onTap(700L))
    }
}
