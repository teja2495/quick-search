package com.tk.quicksearch.search.data

import com.tk.quicksearch.search.data.preferences.AppLaunchStats
import com.tk.quicksearch.search.models.AppInfo
import java.util.concurrent.TimeUnit

/**
 * Rate-limits the 30-day usage aggregate, which is expensive for the system to compute. It now only
 * supplies foreground time, which changes slowly, so it runs at most every few hours.
 */
internal class AppUsageRefreshTracker {
    private var lastFullRefreshElapsedMs = 0L

    @Synchronized
    fun shouldRunFullRefresh(nowElapsedMs: Long): Boolean =
        lastFullRefreshElapsedMs == 0L ||
            nowElapsedMs - lastFullRefreshElapsedMs !in 0 until FULL_REFRESH_INTERVAL_MS

    @Synchronized
    fun markFullRefresh(nowElapsedMs: Long) {
        lastFullRefreshElapsedMs = nowElapsedMs
    }

    private companion object {
        val FULL_REFRESH_INTERVAL_MS = TimeUnit.HOURS.toMillis(3)
    }
}

/**
 * Sets each app's last-used time and launch count from its launches in Quick Search, keyed by
 * [AppInfo.launchCountKey]. Usage Access only reports Quick Search's own profile, keyed by package
 * name, so apps in other profiles also drop the foreground time they'd otherwise inherit from a
 * personal copy of the same package.
 */
internal fun applyLaunchStats(
    apps: List<AppInfo>,
    launchStats: Map<String, AppLaunchStats>,
): List<AppInfo> =
    apps.map { app ->
        val stats = launchStats[app.launchCountKey()]
        val lastUsedTime = stats?.lastLaunchedAt ?: 0L
        val launchCount = stats?.recentLaunchCount ?: 0
        val totalTimeInForeground = if (app.userHandleId == null) app.totalTimeInForeground else 0L
        if (
            lastUsedTime == app.lastUsedTime &&
            launchCount == app.launchCount &&
            totalTimeInForeground == app.totalTimeInForeground
        ) {
            app
        } else {
            app.copy(
                lastUsedTime = lastUsedTime,
                launchCount = launchCount,
                totalTimeInForeground = totalTimeInForeground,
            )
        }
    }
