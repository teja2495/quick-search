package com.tk.quicksearch.search.core.intentHelpers

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build

/**
 * Some browsers register several activities for [Intent.ACTION_WEB_SEARCH] (Vivaldi has three), so a
 * package-scoped intent makes Android show an "Open with" chooser, or reuse a remembered choice that
 * opens the browser without searching. This picks the activity that actually runs the search.
 */
internal object BrowserWebSearchTarget {
    /** Activities known to run the query with the browser's own default search engine. */
    private val SEARCHING_ACTIVITIES =
        setOf(
            "org.vivaldi.browser.common.SearchInVivaldiActivity",
        )

    /** Activities that accept the intent but only show a search box instead of searching. */
    private val NON_SEARCHING_ACTIVITIES =
        setOf(
            "org.chromium.chrome.browser.searchwidget.SearchActivity",
        )

    /** Sets an explicit component on [intent] when its package has more than one web search activity. */
    fun pinSearchActivity(
        context: Context,
        intent: Intent,
    ) {
        val packageName = intent.`package` ?: return
        val matches =
            queryActivities(context.packageManager, intent)
                .mapNotNull { it.activityInfo }
                .filter { it.packageName == packageName && it.exported }
        if (matches.size <= 1) return

        val chosen =
            matches.firstOrNull { it.name in SEARCHING_ACTIVITIES }
                ?: matches.firstOrNull { it.name !in NON_SEARCHING_ACTIVITIES }
                ?: return
        intent.component = ComponentName(chosen.packageName, chosen.name)
    }

    private fun queryActivities(
        packageManager: PackageManager,
        intent: Intent,
    ): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
}
