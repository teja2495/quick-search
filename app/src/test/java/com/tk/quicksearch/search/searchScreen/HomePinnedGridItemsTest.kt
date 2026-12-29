package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.folders.AppFolder
import com.tk.quicksearch.search.folders.appFolderMemberKey
import com.tk.quicksearch.search.models.AppInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePinnedGridItemsTest {
    private val apps = listOf(app("one"), app("two"))
    private val folder = AppFolder(id = "folder", memberKeys = apps.map { appFolderMemberKey(it) })

    // Every pinned app is in a folder, suggestions are off, and the All Apps button is off.
    private val folderOnlyHome =
        SearchUiState(allApps = apps, appFolders = listOf(folder), appSuggestionsEnabled = false, showAllAppsButton = false)

    @Test
    fun homeFolderCountsAsGridContent() {
        assertTrue(hasPinnedGridItemsBesidesApps(folderOnlyHome))
    }

    @Test
    fun widgetsPanelFolderDoesNotCount() {
        assertFalse(
            hasPinnedGridItemsBesidesApps(folderOnlyHome.copy(appFolders = listOf(folder.copy(inWidgetsPanel = true)))),
        )
    }

    @Test
    fun folderWithoutEnoughAvailableAppsDoesNotCount() {
        assertFalse(hasPinnedGridItemsBesidesApps(folderOnlyHome.copy(allApps = apps.take(1))))
    }

    private fun app(packageName: String) =
        AppInfo(
            appName = packageName,
            packageName = packageName,
            lastUsedTime = 0L,
            totalTimeInForeground = 0L,
            firstInstallTime = 0L,
            isSystemApp = false,
        )
}
