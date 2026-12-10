package com.tk.quicksearch.search.deviceSettings

import com.tk.quicksearch.search.utils.SearchQueryContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSettingsSearchAlgorithmTest {

    @Test
    fun deterministicMatchesStayAheadOfFuzzyOnlyMatches() {
        val fuzzyOnly =
            DeviceSetting(
                id = "fuzzy",
                title = "Blutooth",
                description = null,
                keywords = emptyList(),
                action = "android.settings.SETTINGS",
            )
        val exact =
            DeviceSetting(
                id = "exact",
                title = "Bluetooth",
                description = null,
                keywords = emptyList(),
                action = "android.settings.SETTINGS",
            )

        val results =
            DeviceSettingsSearchAlgorithm.search(
                fullList = listOf(fuzzyOnly, exact),
                queryContext = SearchQueryContext.fromRawQuery("bluetooth"),
                excludedIds = emptySet(),
                matchingNicknameIds = emptySet(),
                nicknameCache = emptyMap(),
                recentSettingScores = emptyMap(),
                resultLimit = 10,
                enableFuzzyMatching = true,
                isLowRamDevice = false,
            )

        assertEquals(2, results.size)
        assertEquals("Bluetooth", results[0].title)
        assertEquals("Blutooth", results[1].title)
    }

    @Test
    fun excludedSettingsAreNotConsideredForFuzzyFillIn() {
        val excluded =
            DeviceSetting(
                id = "ex",
                title = "Blutooth",
                description = null,
                keywords = emptyList(),
                action = "android.settings.SETTINGS",
            )

        val results =
            DeviceSettingsSearchAlgorithm.search(
                fullList = listOf(excluded),
                queryContext = SearchQueryContext.fromRawQuery("bluetooth"),
                excludedIds = setOf("ex"),
                matchingNicknameIds = emptySet(),
                nicknameCache = emptyMap(),
                recentSettingScores = emptyMap(),
                resultLimit = 10,
                enableFuzzyMatching = true,
                isLowRamDevice = false,
            )

        assertTrue(results.isEmpty())
    }

    @Test
    fun veryShortQueriesSkipFuzzyFillIn() {
        val noDeterministicMatch =
            DeviceSetting(
                id = "1",
                title = "Quantum battery",
                description = null,
                keywords = emptyList(),
                action = "android.settings.SETTINGS",
            )

        val results =
            DeviceSettingsSearchAlgorithm.search(
                fullList = listOf(noDeterministicMatch),
                queryContext = SearchQueryContext.fromRawQuery("qq"),
                excludedIds = emptySet(),
                matchingNicknameIds = emptySet(),
                nicknameCache = emptyMap(),
                recentSettingScores = emptyMap(),
                resultLimit = 10,
                enableFuzzyMatching = true,
                isLowRamDevice = false,
            )

        assertTrue(results.isEmpty())
    }

    @Test
    fun preparedSearchRanksTitleAboveDescriptionAndKeywordsAndSupportsMultiAliasNicknames() {
        val keywordOnly =
            DeviceSetting(
                id = "kw",
                title = "Developer options",
                description = "Advanced",
                keywords = listOf("wireless", "adb"),
                action = "android.settings.SETTINGS",
            )
        val descOnly =
            DeviceSetting(
                id = "desc",
                title = "Network",
                description = "Wireless settings",
                keywords = emptyList(),
                action = "android.settings.SETTINGS",
            )
        val nicknameMatch =
            DeviceSetting(
                id = "nick",
                title = "Bluetooth",
                description = "Connections",
                keywords = emptyList(),
                action = "android.settings.SETTINGS",
            )
        val titleMatch =
            DeviceSetting(
                id = "title",
                title = "Wireless debugging",
                description = null,
                keywords = emptyList(),
                action = "android.settings.SETTINGS",
            )

        val prepared = DeviceSettingsSearchAlgorithm.prepareCatalog(listOf(keywordOnly, descOnly, nicknameMatch, titleMatch))
        val results =
            DeviceSettingsSearchAlgorithm.searchPrepared(
                preparedCatalog = prepared,
                queryContext = SearchQueryContext.fromRawQuery("wire"),
                excludedIds = emptySet(),
                matchingNicknameIds = setOf("nick"),
                nicknameCache = mapOf("nick" to "bt, wireless"),
                enableFuzzyMatching = false,
            )

        // Title starts with (1) -> Nickname starts with (2) -> Desc/Keywords starts with (1 + 2 = 3, alphabetical: Developer options before Network)
        assertEquals(listOf("title", "nick", "kw", "desc"), results.map { it.id })
    }

    @Test
    fun preparedSearchMatchesTriggerOnlySettingIds() {
        val setting =
            DeviceSetting(
                id = "wifi",
                title = "Wi-Fi",
                description = "Network",
                keywords = emptyList(),
                action = "android.settings.WIFI_SETTINGS",
            )
        val results =
            DeviceSettingsSearchAlgorithm.searchPrepared(
                preparedCatalog = DeviceSettingsSearchAlgorithm.prepareCatalog(listOf(setting)),
                queryContext = SearchQueryContext.fromRawQuery("net"),
                excludedIds = emptySet(),
                matchingNicknameIds = setOf("wifi"),
                nicknameCache = emptyMap(),
                enableFuzzyMatching = false,
            )

        assertEquals(listOf("wifi"), results.map { it.id })
    }
}
