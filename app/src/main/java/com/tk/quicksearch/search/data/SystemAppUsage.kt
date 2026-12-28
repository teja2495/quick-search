package com.tk.quicksearch.search.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.tk.quicksearch.search.data.preferences.AppLaunchStats
import com.tk.quicksearch.search.utils.PermissionUtils
import java.util.concurrent.TimeUnit

/**
 * App usage recorded by Android, which ranks Recents and Most Used while the user picks System
 * as their source. Runs slow system queries; call it off the main thread.
 *
 * The 30-day aggregate is expensive for the system to compute, so it runs at most every few hours.
 * In between, only the usage events since the previous read are used, which keep last-used times
 * current; launch counts catch up at the next aggregate.
 */
internal class SystemAppUsage(private val context: Context) {
    private var cached: Map<String, AppLaunchStats> = emptyMap()
    private var lastAggregateElapsedMs = 0L
    private var lastReadWallMs = 0L

    /** Usage per package in Quick Search's own profile, or null when it can't be read. */
    @Synchronized
    fun read(): Map<String, AppLaunchStats>? {
        if (!PermissionUtils.hasUsageStatsPermission(context)) {
            cached = emptyMap()
            return null
        }
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val nowWallMs = System.currentTimeMillis()
        val canReadDelta =
            cached.isNotEmpty() &&
                nowElapsedMs - lastAggregateElapsedMs in 0 until AGGREGATE_INTERVAL_MS &&
                // Events are only kept for a few days, and a clock change breaks the window.
                nowWallMs - lastReadWallMs in 0 until MAX_DELTA_WINDOW_MS
        val delta = if (canReadDelta) readLastUsedSince(context, lastReadWallMs, nowWallMs) else null
        if (delta != null) {
            cached = withLastUsedTimes(cached, delta)
        } else {
            cached = readAggregate(context)
            lastAggregateElapsedMs = nowElapsedMs
        }
        lastReadWallMs = nowWallMs
        return cached.takeIf { it.isNotEmpty() }
    }

    companion object {
        private val USAGE_WINDOW_MS = TimeUnit.DAYS.toMillis(30)
        private val AGGREGATE_INTERVAL_MS = TimeUnit.HOURS.toMillis(3)
        private val MAX_DELTA_WINDOW_MS = TimeUnit.DAYS.toMillis(1)

        /** The last 30 days of usage per launchable package; empty without Usage Access. */
        fun readAggregate(context: Context): Map<String, AppLaunchStats> {
            if (!PermissionUtils.hasUsageStatsPermission(context)) return emptyMap()
            val manager = usageStatsManager(context) ?: return emptyMap()
            return runCatching {
                val now = System.currentTimeMillis()
                // Leaves out the system UI, keyboards and other packages that can't be suggested.
                val launchablePackages =
                    context.packageManager
                        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                        .mapTo(HashSet()) { it.activityInfo.packageName }
                manager
                    .queryAndAggregateUsageStats(now - USAGE_WINDOW_MS, now)
                    .filterKeys { it in launchablePackages && it != context.packageName }
                    .mapValues { (_, stats) -> AppLaunchStats(stats.lastTimeUsed, stats.launchCount()) }
            }.getOrDefault(emptyMap())
        }

        /** Latest foreground activity per package in the window, or null on failure. */
        private fun readLastUsedSince(
            context: Context,
            startWallMs: Long,
            endWallMs: Long,
        ): Map<String, Long>? {
            val events =
                runCatching { usageStatsManager(context)?.queryEvents(startWallMs, endWallMs) }.getOrNull()
                    ?: return null
            val lastUsed = HashMap<String, Long>()
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val isForegroundActivity =
                    event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                        event.eventType == UsageEvents.Event.ACTIVITY_PAUSED
                val packageName = event.packageName
                if (isForegroundActivity && packageName != null && packageName != context.packageName) {
                    lastUsed[packageName] = maxOf(lastUsed[packageName] ?: 0L, event.timeStamp)
                }
            }
            return lastUsed
        }

        private fun usageStatsManager(context: Context): UsageStatsManager? =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

        /** The system launch count isn't in the public SDK, so it can be missing (0). */
        private fun UsageStats.launchCount(): Int =
            runCatching { UsageStats::class.java.getMethod("getAppLaunchCount").invoke(this) as? Int }
                .getOrNull() ?: 0
    }
}

/** [stats] with newer last-used times from [lastUsedByPackage], adding packages not seen before. */
internal fun withLastUsedTimes(
    stats: Map<String, AppLaunchStats>,
    lastUsedByPackage: Map<String, Long>,
): Map<String, AppLaunchStats> {
    if (lastUsedByPackage.isEmpty()) return stats
    val updated = stats.toMutableMap()
    lastUsedByPackage.forEach { (packageName, lastUsed) ->
        val current = updated[packageName] ?: AppLaunchStats(lastLaunchedAt = 0L, recentLaunchCount = 0)
        if (lastUsed > current.lastLaunchedAt) updated[packageName] = current.copy(lastLaunchedAt = lastUsed)
    }
    return updated
}

/**
 * Ranks by [systemStats] instead of launches from Quick Search. Usage Access only reports Quick
 * Search's own profile, keyed by package name, so apps in other profiles ("package:userId" keys)
 * keep their [inAppStats]. Apps without a system launch count keep the in-app one.
 */
internal fun mergeSystemUsage(
    systemStats: Map<String, AppLaunchStats>,
    inAppStats: Map<String, AppLaunchStats>,
): Map<String, AppLaunchStats> =
    inAppStats.filterKeys { ':' in it } +
        systemStats.mapValues { (key, stats) ->
            if (stats.recentLaunchCount > 0) {
                stats
            } else {
                stats.copy(recentLaunchCount = inAppStats[key]?.recentLaunchCount ?: 0)
            }
        }
