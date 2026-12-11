package com.tk.quicksearch.search.data.preferences

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLaunchHistoryTest {
    private val day = TimeUnit.DAYS.toMillis(1)
    private val now = 100 * day

    @Test
    fun countsOnlyLaunchesInLastTwoWeeks() {
        val launches = listOf(now - day, now - 13 * day, now - 15 * day, now - 30 * day)

        val stats = AppLaunchHistory.stats(launches, now)

        assertEquals(AppLaunchStats(lastLaunchedAt = now - day, recentLaunchCount = 2), stats)
    }

    @Test
    fun oldAppKeepsLastLaunchForRecentsWithoutCounting() {
        val stats = AppLaunchHistory.stats(listOf(now - 20 * day), now)

        assertEquals(AppLaunchStats(lastLaunchedAt = now - 20 * day, recentLaunchCount = 0), stats)
    }

    @Test
    fun recordPrunesLaunchesOutsideWindowAndKeepsNewestFirst() {
        val recorded = AppLaunchHistory.record(listOf(now - 20 * day, now - 2 * day), launchedAt = now)

        assertEquals(listOf(now, now - 2 * day), recorded)
    }

    @Test
    fun encodedHistoryRoundTrips() {
        val launches = listOf(now, now - day)

        assertEquals(launches, AppLaunchHistory.decode(AppLaunchHistory.encode(launches)))
        assertEquals(emptyList<Long>(), AppLaunchHistory.decode(null))
        assertNull(AppLaunchHistory.stats(emptyList(), now))
    }
}
