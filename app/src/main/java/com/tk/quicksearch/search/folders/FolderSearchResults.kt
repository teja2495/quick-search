package com.tk.quicksearch.search.folders

import com.tk.quicksearch.search.models.AppInfo

/** The user's folders that search can match, from the Pinned tab and from the All Apps drawer. */
internal data class SearchableFolders(
    val pinned: List<AppFolder>,
    val allApps: List<AppFolder>,
    val allAppsHiddenKeys: Set<String> = emptySet(),
)

/**
 * Folders as app results. A matched folder travels through the app results as an app-shaped entry
 * whose package name is the folder's [AppFolder.gridKey], so it is ranked, settled, highlighted and
 * submitted exactly like an app. Only the grid and the click handler tell it apart, with
 * [isFolderResult].
 */
internal class FolderSearchResults private constructor(
    /** One entry per searchable folder. */
    val entries: List<AppInfo>,
    /** All Apps folder key to the keys of the Pinned folders that are the same folder. */
    private val pinnedTwins: Map<String, Set<String>>,
) {
    /** How many extra matches to ask for so [withoutDuplicates] can still fill the grid. */
    val duplicateCount: Int get() = pinnedTwins.size

    /** Drops an All Apps folder when the same Pinned folder also matched. */
    fun withoutDuplicates(matches: List<AppInfo>): List<AppInfo> {
        if (pinnedTwins.isEmpty()) return matches
        val matchedKeys = matches.mapNotNullTo(HashSet()) { it.packageName.takeIf(::isFolderGridKey) }
        return matches.filterNot { match ->
            pinnedTwins[match.packageName]?.any { it in matchedKeys } == true
        }
    }

    companion object {
        val EMPTY = FolderSearchResults(emptyList(), emptyMap())

        /** [apps] is the full app catalog, which decides which folder members are available. */
        fun from(
            folders: SearchableFolders,
            apps: List<AppInfo>,
        ): FolderSearchResults {
            val pinned = folders.pinned.homeFolders().filter { it.name.isNotBlank() }
            val allApps = folders.allApps.filter { it.name.isNotBlank() }
            if (pinned.isEmpty() && allApps.isEmpty()) return EMPTY

            val appsByMemberKey = apps.associateBy { appFolderMemberKey(it) }
            val drawerAppsByMemberKey =
                if (folders.allAppsHiddenKeys.isEmpty()) {
                    appsByMemberKey
                } else {
                    appsByMemberKey.filterValues { it.launchCountKey() !in folders.allAppsHiddenKeys }
                }
            val pinnedFolders = pinned.mapNotNull { searchable(it, appsByMemberKey) }
            val allAppsFolders = allApps.mapNotNull { searchable(it, drawerAppsByMemberKey) }
            val twins =
                allAppsFolders.mapNotNull { folder ->
                    pinnedFolders
                        .filter { it.isSameFolderAs(folder) }
                        .mapTo(HashSet()) { it.entry.packageName }
                        .takeIf { it.isNotEmpty() }
                        ?.let { folder.entry.packageName to it }
                }.toMap()
            return FolderSearchResults((pinnedFolders + allAppsFolders).map { it.entry }, twins)
        }

        private fun searchable(
            folder: AppFolder,
            appsByMemberKey: Map<String, AppInfo>,
        ): SearchableFolder? {
            // Shortcuts count as available: unavailable ones are pruned from Pinned folders.
            val memberKeys =
                folder.memberKeys.filterTo(HashSet()) { isShortcutMemberKey(it) || it in appsByMemberKey }
            if (memberKeys.size < MIN_APP_FOLDER_MEMBER_COUNT) return null
            val memberApps = memberKeys.mapNotNull(appsByMemberKey::get)
            return SearchableFolder(
                entry =
                    AppInfo(
                        appName = folder.name.trim(),
                        packageName = folder.gridKey,
                        // Equal matches are ordered by use, so a folder ranks by its most used app.
                        lastUsedTime = memberApps.maxOfOrNull { it.lastUsedTime } ?: 0L,
                        totalTimeInForeground = 0L,
                        launchCount = memberApps.maxOfOrNull { it.launchCount } ?: 0,
                        firstInstallTime = 0L,
                        isSystemApp = false,
                    ),
                memberKeys = memberKeys,
            )
        }
    }

    private class SearchableFolder(
        val entry: AppInfo,
        val memberKeys: Set<String>,
    ) {
        /** Same contents, or the same name with some of the same contents. */
        fun isSameFolderAs(other: SearchableFolder): Boolean =
            memberKeys == other.memberKeys ||
                (entry.appName.equals(other.entry.appName, ignoreCase = true) &&
                    memberKeys.any { it in other.memberKeys })
    }
}

/** Whether this app result stands for a folder rather than an installed app. */
internal fun AppInfo.isFolderResult(): Boolean = isFolderGridKey(packageName)
