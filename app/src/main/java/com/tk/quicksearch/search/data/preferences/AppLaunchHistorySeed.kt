package com.tk.quicksearch.search.data.preferences

/** How an app was used before Quick Search kept its own launch history. */
internal data class PriorAppUsage(
    val lastUsedAt: Long,
    val launchCount: Int,
)

// TODO: Temporary migration. Remove once most users have updated past 5.5: delete this file, its test,
//  PriorAppUsageReader, seedLaunchHistoryIfNeeded (AppPreferences, UserAppPreferencesCore) and its
//  call in AppSearchManager.loadLaunchStats. Keep skipping the "__migrated_*" flags in
//  AppPreferences.readLaunchHistory, since they stay in users' saved history.
/**
 * Fills the launch history of an existing user from the usage data that ranked Recents and Most
 * Used before, so neither starts out blank.
 *
 * System launch counts are far higher than launches from Quick Search alone, so the most used apps
 * get launches by rank rather than by count: [MAX_SEEDED_LAUNCHES] for the first, one fewer for each
 * after it. They are spread over the counting window, so they expire gradually and real launches
 * take over within [AppLaunchHistory.WINDOW_MS].
 */
internal object AppLaunchHistorySeed {
    const val MAX_SEEDED_LAUNCHES = 20
    private const val ORDER_SPACING_MS = 60_000L

    /** [existing] launch times per app key with launches standing in for [prior] usage merged in. */
    fun merge(
        existing: Map<String, List<Long>>,
        prior: Map<String, PriorAppUsage>,
        nowMs: Long,
    ): Map<String, List<Long>> {
        val windowStart = nowMs - AppLaunchHistory.WINDOW_MS
        val usable = prior.filterValues { it.lastUsedAt in 1..nowMs }
        val seeded = usable.mapValuesTo(LinkedHashMap()) { listOf(it.value.lastUsedAt) }
        usable.entries
            .filter { it.value.launchCount > 0 && it.value.lastUsedAt > windowStart }
            .sortedWith(
                compareByDescending<Map.Entry<String, PriorAppUsage>> { it.value.launchCount }
                    .thenByDescending { it.value.lastUsedAt },
            ).take(MAX_SEEDED_LAUNCHES)
            .forEachIndexed { rank, (key, usage) ->
                val launches = MAX_SEEDED_LAUNCHES - rank
                val span = usage.lastUsedAt - windowStart
                // The latest seeded launch is the real last-used time, which keeps Recents in order.
                seeded[key] = List(launches) { index -> usage.lastUsedAt - span * index / launches }
            }
        return seeded.mapValues { (key, times) -> (existing[key].orEmpty() + times).sortedDescending() }
    }

    /**
     * Prior usage for users without Usage Access, from the recently launched list and the all-time
     * launch counts. Neither has times, so apps are placed in order just before [anchorMs].
     */
    fun fromLocalData(
        recentKeys: List<String>,
        launchCounts: Map<String, Int>,
        anchorMs: Long,
    ): Map<String, PriorAppUsage> {
        val byCount = launchCounts.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { it.key }
        return (recentKeys + byCount)
            .distinct()
            .withIndex()
            .associate { (index, key) ->
                key to PriorAppUsage(anchorMs - (index + 1) * ORDER_SPACING_MS, launchCounts[key] ?: 0)
            }
    }
}
