package com.tk.quicksearch.search.data.preferences

import java.util.concurrent.TimeUnit

/**
 * An app's latest launch, and how many fall in the counting window. Counted from launches in Quick
 * Search, or from the system's app usage when the user picked System as the source.
 */
data class AppLaunchStats(
    val lastLaunchedAt: Long,
    val recentLaunchCount: Int,
)

/**
 * Launch times of apps opened from Quick Search, the default source for Recents and Most Used. Each
 * app keeps its launches within [WINDOW_MS], newest first, plus always its latest launch so an app
 * not opened for a while still has a last-used time.
 */
internal object AppLaunchHistory {
    val WINDOW_MS: Long = TimeUnit.DAYS.toMillis(14)
    private const val MAX_ENTRIES_PER_APP = 500

    fun decode(raw: String?): List<Long> =
        raw?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()

    fun encode(launchTimes: List<Long>): String = launchTimes.joinToString(",")

    /** [existing] with a launch at [launchedAt] added, pruned to what [stats] can still use. */
    fun record(
        existing: List<Long>,
        launchedAt: Long,
    ): List<Long> {
        val windowStart = launchedAt - WINDOW_MS
        val newestFirst = (existing + launchedAt).sortedDescending()
        return newestFirst
            .filterIndexed { index, time -> index == 0 || time >= windowStart }
            .take(MAX_ENTRIES_PER_APP)
    }

    fun stats(
        launchTimes: List<Long>,
        nowMs: Long,
    ): AppLaunchStats? {
        val last = launchTimes.maxOrNull() ?: return null
        val windowStart = nowMs - WINDOW_MS
        return AppLaunchStats(
            lastLaunchedAt = last,
            recentLaunchCount = launchTimes.count { it >= windowStart },
        )
    }
}
