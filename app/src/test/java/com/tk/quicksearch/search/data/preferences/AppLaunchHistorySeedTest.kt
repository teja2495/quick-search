package com.tk.quicksearch.search.data.preferences

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class AppLaunchHistorySeedTest {
    private val hour = TimeUnit.HOURS.toMillis(1)
    private val day = TimeUnit.DAYS.toMillis(1)
    private val now = 100 * day

    private val prior =
        mapOf(
            "chat" to PriorAppUsage(lastUsedAt = now - 2 * hour, launchCount = 900),
            "mail" to PriorAppUsage(lastUsedAt = now - hour, launchCount = 300),
            "maps" to PriorAppUsage(lastUsedAt = now - 3 * day, launchCount = 12),
            "old" to PriorAppUsage(lastUsedAt = now - 20 * day, launchCount = 50),
            "never" to PriorAppUsage(lastUsedAt = 0L, launchCount = 0),
        )

    @Test
    fun seedKeepsRecentsAndMostUsedOrder() {
        val history = AppLaunchHistorySeed.merge(emptyMap(), prior, now)

        assertEquals(listOf("mail", "chat", "maps", "old"), recents(history, now))
        assertEquals(listOf("chat", "mail", "maps"), mostUsed(history, now))
        assertEquals(20, AppLaunchHistory.stats(history.getValue("chat"), now)?.recentLaunchCount)
    }

    @Test
    fun seedFadesAndRealLaunchesTakeOver() {
        val history = AppLaunchHistorySeed.merge(emptyMap(), prior, now).toMutableMap()
        val weekLater = now + 7 * day
        repeat(12) { history["new"] = AppLaunchHistory.record(history["new"].orEmpty(), now + it * hour) }

        assertEquals("new", mostUsed(history, weekLater).first())
        // About half of the seeded launches are left, so the old favorites are still listed.
        assertEquals(setOf("chat", "mail", "maps"), mostUsed(history, weekLater).drop(1).toSet())
        assertEquals(emptyList<String>(), mostUsed(history - "new", now + 15 * day))
    }

    @Test
    fun recordedLaunchesAreKept() {
        val recorded = listOf(now - 60_000L, now - 2 * day)

        val history = AppLaunchHistorySeed.merge(mapOf("maps" to recorded, "own" to recorded), prior, now)

        assertEquals("maps", recents(history, now).first())
        assertEquals(true, history.getValue("maps").containsAll(recorded))
        // Apps without prior usage are left untouched.
        assertEquals(null, history["own"])
    }

    @Test
    fun localDataKeepsRecentOrderAndCountsWithoutUsageAccess() {
        val local =
            AppLaunchHistorySeed.fromLocalData(
                recentKeys = listOf("a", "b", "c"),
                launchCounts = mapOf("b" to 5, "c" to 9, "d" to 7),
                anchorMs = now,
            )
        val history = AppLaunchHistorySeed.merge(emptyMap(), local, now)

        assertEquals(listOf("a", "b", "c", "d"), recents(history, now))
        // "a" has no launch count, but being a recent app stands for one launch.
        assertEquals(listOf("c", "d", "b", "a"), mostUsed(history, now))
    }

    private fun stats(
        history: Map<String, List<Long>>,
        at: Long,
    ) = history.mapNotNull { (key, times) -> AppLaunchHistory.stats(times, at)?.let { key to it } }

    private fun recents(
        history: Map<String, List<Long>>,
        at: Long,
    ) = stats(history, at).sortedByDescending { it.second.lastLaunchedAt }.map { it.first }

    private fun mostUsed(
        history: Map<String, List<Long>>,
        at: Long,
    ) = stats(history, at)
        .filter { it.second.recentLaunchCount > 0 }
        .sortedWith(
            compareByDescending<Pair<String, AppLaunchStats>> { it.second.recentLaunchCount }
                .thenByDescending { it.second.lastLaunchedAt },
        ).map { it.first }
}
