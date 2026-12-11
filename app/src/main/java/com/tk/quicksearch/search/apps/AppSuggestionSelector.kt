package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.models.AppInfo
import java.util.Calendar
import java.util.Locale

internal class AppSuggestionSelector(
    private val userPreferences: UserAppPreferences,
) {
    fun selectSuggestedApps(
        apps: List<AppInfo>,
        limit: Int,
        hasUsagePermission: Boolean,
    ): List<AppInfo> {
        // Archived apps need a restore before they can open, so they aren't useful suggestions.
        val apps = apps.filterNot { it.isArchived }
        if (apps.isEmpty() || limit <= 0) return emptyList()

        val (recentInstallStart, recentInstallEnd) = getRecentInstallWindow()
        val recentInstalls =
            extractRecentlyInstalledApps(apps, recentInstallStart, recentInstallEnd)

        val suggestions =
            if (hasUsagePermission) {
                sortByLastUsed(apps)
            } else {
                val appByKey = apps.associateBy { it.launchCountKey() }
                val recentlyOpened =
                    userPreferences
                        .getRecentAppLaunches()
                        .asSequence()
                        .mapNotNull { appByKey[it] }
                        .toList()
                val topRecent = recentlyOpened.firstOrNull()
                val recentInstallsExcludingTop =
                    recentInstalls.filterNot { it.launchCountKey() == topRecent?.launchCountKey() }
                val excludedPackages =
                    recentInstallsExcludingTop
                        .asSequence()
                        .map { it.launchCountKey() }
                        .toSet()
                        .let { packages ->
                            topRecent?.launchCountKey()?.let { packages + it } ?: packages
                        }
                val remainingRecents =
                    recentlyOpened.drop(1).filterNot { excludedPackages.contains(it.launchCountKey()) }

                buildList {
                    topRecent?.let { add(it) }
                    addAll(recentInstallsExcludingTop)
                    addAll(remainingRecents)
                }
            }

        if (suggestions.size >= limit) {
            return suggestions.take(limit)
        }

        val remainingSpots = limit - suggestions.size
        val suggestionPackageNames = suggestions.map { it.launchCountKey() }.toSet()
        val additionalApps =
            apps
                .filterNot { suggestionPackageNames.contains(it.launchCountKey()) }
                .sortedWith(
                    compareByDescending<AppInfo> { it.launchCount }
                        .thenBy { it.appName.lowercase(Locale.getDefault()) },
                )
                .take(remainingSpots)

        return suggestions + additionalApps
    }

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

    /** Apps installed within the window, newest first. */
    private fun extractRecentlyInstalledApps(
        apps: List<AppInfo>,
        windowStartMillis: Long,
        windowEndMillis: Long,
    ): List<AppInfo> =
        apps
            .filter { it.firstInstallTime in windowStartMillis until windowEndMillis }
            .sortedByDescending { it.firstInstallTime }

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
