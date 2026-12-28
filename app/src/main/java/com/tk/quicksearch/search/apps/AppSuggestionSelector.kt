package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.models.AppInfo
import java.util.Calendar
import java.util.Locale

/**
 * Picks the app suggestion tabs. Recents and Most Used rank by [AppInfo.lastUsedTime] and
 * [AppInfo.launchCount], which come from launches in Quick Search or from Usage Access, as the user chose.
 */
internal class AppSuggestionSelector {
    fun selectRecentlyOpenedApps(
        apps: List<AppInfo>,
        limit: Int,
    ): List<AppInfo> =
        sortByLastUsed(apps)
            .filter { it.lastUsedTime > 0L }
            .take(limit)

    fun selectMostUsedApps(
        apps: List<AppInfo>,
        limit: Int,
    ): List<AppInfo> =
        apps
            .sortedWith(
                compareByDescending<AppInfo> { it.launchCount }
                    .thenByDescending { it.lastUsedTime }
                    .thenBy { it.appName.lowercase(Locale.getDefault()) },
            )
            .filter { it.launchCount > 0 }
            .take(limit)

    fun selectNewOrUpdatedApps(
        apps: List<AppInfo>,
        limit: Int,
    ): List<AppInfo> {
        if (apps.isEmpty() || limit <= 0) return emptyList()
        val (recentStart, recentEnd) = getRecentInstallWindow()
        return apps
            .filter { app ->
                app.firstInstallTime in recentStart until recentEnd ||
                    app.lastUpdateTime in recentStart until recentEnd
            }
            .sortedByDescending { app -> maxOf(app.firstInstallTime, app.lastUpdateTime) }
            .take(limit)
    }

    private fun sortByLastUsed(apps: List<AppInfo>): List<AppInfo> = apps.sortedByDescending { it.lastUsedTime }

    private fun getRecentInstallWindow(): Pair<Long, Long> {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        calendar.add(Calendar.DAY_OF_YEAR, 1)
        val startOfTomorrow = calendar.timeInMillis
        calendar.add(Calendar.DAY_OF_YEAR, -2)
        val startOfYesterday = calendar.timeInMillis
        return startOfYesterday to startOfTomorrow
    }
}
