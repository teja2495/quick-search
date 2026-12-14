package com.tk.quicksearch.search.data

import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import com.tk.quicksearch.search.data.preferences.PriorAppUsage
import com.tk.quicksearch.search.utils.PermissionUtils
import java.util.concurrent.TimeUnit

/**
 * Reads the system usage that ranked Recents and Most Used before Quick Search kept its own launch
 * history. Only used once, to seed that history. Runs slow system queries; call it off the main thread.
 */
internal object PriorAppUsageReader {
    private val USAGE_WINDOW_MS = TimeUnit.DAYS.toMillis(30)

    /** Usage per package in Quick Search's own profile; empty without Usage Access. */
    fun read(context: Context): Map<String, PriorAppUsage> {
        if (!PermissionUtils.hasUsageStatsPermission(context)) return emptyMap()
        val manager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()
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
                .mapValues { (_, stats) -> PriorAppUsage(stats.lastTimeUsed, stats.launchCount()) }
        }.getOrDefault(emptyMap())
    }

    /** The system launch count isn't in the public SDK, so it can be missing (0). */
    private fun UsageStats.launchCount(): Int =
        runCatching { UsageStats::class.java.getMethod("getAppLaunchCount").invoke(this) as? Int }
            .getOrNull() ?: 0
}
