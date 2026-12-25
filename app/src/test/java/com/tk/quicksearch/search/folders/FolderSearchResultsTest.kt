package com.tk.quicksearch.search.folders

import com.tk.quicksearch.search.apps.AppSearchAlgorithm
import com.tk.quicksearch.search.apps.FuzzyAppSearchStrategy
import com.tk.quicksearch.search.fuzzy.FuzzySearchConfig
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.searchScreen.TopMatchInputs
import com.tk.quicksearch.search.searchScreen.TopMatchItem
import com.tk.quicksearch.search.searchScreen.buildTopMatches
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderSearchResultsTest {
    private val apps = listOf("a", "b", "c", "d").mapIndexed { index, name -> app(name, launchCount = index) }

    private fun app(
        name: String,
        label: String = name,
        launchCount: Int = 0,
    ) = AppInfo(
        appName = label,
        packageName = name,
        lastUsedTime = launchCount.toLong(),
        totalTimeInForeground = 0L,
        launchCount = launchCount,
        firstInstallTime = 0L,
        isSystemApp = false,
    )

    private fun folder(
        id: String,
        name: String,
        vararg members: String,
    ) = AppFolder(id = id, name = name, memberKeys = members.map { "APP:$it" })

    private fun results(
        pinned: List<AppFolder> = emptyList(),
        allApps: List<AppFolder> = emptyList(),
        hidden: Set<String> = emptySet(),
    ) = FolderSearchResults.from(SearchableFolders(pinned, allApps, hidden), apps)

    private fun FolderSearchResults.shownIds() =
        withoutDuplicates(entries).map { folderIdFromGridKey(it.packageName) }

    @Test
    fun foldersFromBothPlacesBecomeAppEntries() {
        val results = results(listOf(folder("p", "Work", "a", "b")), listOf(folder("q", "Games", "c", "d")))

        assertEquals(listOf("Work", "Games"), results.entries.map { it.appName })
        assertTrue(results.entries.all { it.isFolderResult() })
        assertEquals(listOf("p", "q"), results.shownIds())
    }

    @Test
    fun sameFolderInBothPlacesShowsOnlyThePinnedOne() {
        val results = results(listOf(folder("p", "Work", "a", "b")), listOf(folder("q", "Work", "b", "a")))

        assertEquals(listOf("p"), results.shownIds())
    }

    @Test
    fun sameNameWithSomeOfTheSameAppsIsTheSameFolder() {
        val results = results(listOf(folder("p", "Work", "a", "b")), listOf(folder("q", "work ", "b", "c")))

        assertEquals(listOf("p"), results.shownIds())
    }

    @Test
    fun sameNameWithDifferentAppsStaysSeparate() {
        val results = results(listOf(folder("p", "Work", "a", "b")), listOf(folder("q", "Work", "c", "d")))

        assertEquals(listOf("p", "q"), results.shownIds())
    }

    @Test
    fun allAppsFolderShowsWhenItsPinnedTwinDidNotMatch() {
        val results = results(listOf(folder("p", "Work", "a", "b")), listOf(folder("q", "Office", "a", "b")))
        val onlyOffice = results.entries.filter { it.appName == "Office" }

        assertEquals(onlyOffice, results.withoutDuplicates(onlyOffice))
    }

    @Test
    fun skipsUnnamedWidgetPanelAndUnavailableFolders() {
        val results =
            results(
                pinned =
                    listOf(
                        folder("unnamed", " ", "a", "b"),
                        folder("panel", "Panel", "a", "b").copy(inWidgetsPanel = true),
                        folder("gone", "Gone", "a", "uninstalled"),
                    ),
                allApps = listOf(folder("hidden", "Hidden", "a", "b")),
                hidden = setOf("b"),
            )

        assertTrue(results.entries.isEmpty())
    }

    @Test
    fun folderRanksWithAppsByMatchAndMostUsedMember() {
        val folder = results(listOf(folder("p", "Photo tools", "a", "d"))).entries.single()
        val photos = app("photos", "Photos", launchCount = 1)
        val contains = app("other", "My Photo Box", launchCount = 50)

        assertEquals(3, folder.launchCount)
        val matches =
            AppSearchAlgorithm.findMatches(
                query = "photo",
                source = listOf(contains, photos, folder),
                limit = 10,
                fuzzySearchStrategy = FuzzyAppSearchStrategy(FuzzySearchConfig.DEFAULT_APP_CONFIG),
                appNicknames = emptyMap(),
                secondaryRankingSignal = SecondaryRankingSignal.MOST_OPENED,
            )
        assertEquals(setOf(folder, photos), matches.take(2).toSet())
        assertEquals(contains, matches.last())
    }

    @Test
    fun matchedFolderIsPartOfTheAppsInTopMatches() {
        val folder = results(listOf(folder("p", "Work", "a", "b"))).entries.single()
        val inputs =
            TopMatchInputs(
                displayApps = listOf(folder),
                appShortcuts = emptyList(),
                contacts = emptyList(),
                files = emptyList(),
                settings = emptyList(),
                appSettings = emptyList(),
                calendarEvents = emptyList(),
                reminders = emptyList(),
                bookmarks = emptyList(),
                noted = emptyList(),
                pm = emptyList(),
                notes = emptyList(),
                recencyIndex = RecentResultRankingUtils.buildRecencyIndex(emptyList()),
                getAppNickname = null,
                getShortcutNickname = null,
                getContactNickname = { null },
                getFileNickname = { null },
                getSettingNickname = null,
                getEventNickname = null,
            )

        val match =
            buildTopMatches(
                query = "work",
                inputs = inputs,
                limit = 3,
                topMatchesSectionOrder = listOf(SearchSection.APPS),
                disabledTopMatchesSections = emptySet(),
                secondaryRankingSignal = SecondaryRankingSignal.RECENCY,
                otherSearchItemIds = emptyList(),
                filterStaleCandidates = true,
            ).single()

        assertEquals(listOf(folder), (match as TopMatchItem.AppGrid).apps)
    }
}
