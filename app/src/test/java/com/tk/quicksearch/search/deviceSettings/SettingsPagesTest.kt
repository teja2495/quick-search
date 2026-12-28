package com.tk.quicksearch.search.deviceSettings

import com.tk.quicksearch.search.utils.SearchQueryContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPagesTest {

    @Test
    fun actionsAreUniqueAndRepeatedIdsDescribeTheSamePage() {
        assertEquals(settingsPages.size, settingsPages.map { it.action }.distinct().size)
        settingsPages.groupBy { it.id }.values.forEach { pages ->
            assertEquals(1, pages.map { it.copy(action = "") }.distinct().size)
        }
    }

    @Test
    fun commonWordsFindTheMatchingPage() {
        assertFinds("font size", "text_display_size")
        assertFinds("speech", "text_to_speech")
        assertFinds("dark mode", "dark_theme")
        assertFinds("subtitles", "captions")
        assertFinds("unknown sources", "unknown_apps")
        assertFinds("esim", "sims")
        assertFinds("split screen", "multi_window")
    }

    private fun assertFinds(query: String, id: String) {
        val results =
            DeviceSettingsSearchAlgorithm.search(
                fullList =
                    settingsPages.distinctBy { it.id }.map {
                        DeviceSetting(
                            id = it.id,
                            title = it.id.replace('_', ' '),
                            keywords = it.keywords,
                            action = it.action,
                        )
                    },
                queryContext = SearchQueryContext.fromRawQuery(query),
                excludedIds = emptySet(),
                matchingNicknameIds = emptySet(),
                nicknameCache = emptyMap(),
                recentSettingScores = emptyMap(),
                resultLimit = DEVICE_SETTINGS_RESULT_LIMIT,
                enableFuzzyMatching = false,
                isLowRamDevice = false,
            )
        assertTrue("$query found ${results.map { it.id }}", results.firstOrNull()?.id == id)
    }
}
