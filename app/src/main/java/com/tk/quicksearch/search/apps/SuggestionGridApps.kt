package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.models.AppInfo

internal fun fillSuggestionGridApps(
        primaryApps: List<AppInfo>,
        fallbackApps: List<AppInfo>,
        minItems: Int,
): List<AppInfo> {
    if (primaryApps.size >= minItems) return primaryApps

    val seen = LinkedHashSet<String>(primaryApps.size + fallbackApps.size)
    val result = ArrayList<AppInfo>(minItems)
    primaryApps.forEach { app ->
        if (seen.add(app.launchCountKey())) {
            result.add(app)
        }
    }
    fallbackApps.forEach { app ->
        if (result.size >= minItems) return@forEach
        if (seen.add(app.launchCountKey())) {
            result.add(app)
        }
    }
    return result
}

internal fun replaceSuggestionAppsWithPinned(
        pinnedApps: List<AppInfo>,
        suggestedApps: List<AppInfo>,
        slotCount: Int,
): List<AppInfo> {
    val seen = LinkedHashSet<String>(slotCount)
    return (pinnedApps + suggestedApps)
            .asSequence()
            .filter { seen.add(it.launchCountKey()) }
            .take(slotCount)
            .toList()
}
