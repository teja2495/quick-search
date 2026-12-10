package com.tk.quicksearch.search.appSettings

import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.search.utils.SearchQueryContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsSearchAlgorithmTest {

    @Test
    fun deterministicMatchesStayAheadOfFuzzyOnlyMatches() {
        val fuzzyOnly =
            setting(
                id = "fuzzy",
                title = "Serch results",
            )
        val exact =
            setting(
                id = "exact",
                title = "Search",
            )

        val results =
            AppSettingsSearchAlgorithm.search(
                fullList = listOf(fuzzyOnly, exact),
                queryContext = SearchQueryContext.fromRawQuery("search"),
                recentSettingScores = emptyMap(),
                resultLimit = 10,
                enableFuzzyMatching = true,
                isLowRamDevice = false,
            )

        assertEquals(2, results.size)
        assertEquals("Search", results[0].title)
        assertEquals("Serch results", results[1].title)
    }

    @Test
    fun veryShortQueriesDoNotAddFuzzyOnlyNoise() {
        val noMatch =
            setting(
                id = "1",
                title = "Quantum toggle",
            )

        val results =
            AppSettingsSearchAlgorithm.search(
                fullList = listOf(noMatch),
                queryContext = SearchQueryContext.fromRawQuery("qq"),
                recentSettingScores = emptyMap(),
                resultLimit = 10,
                enableFuzzyMatching = true,
                isLowRamDevice = false,
            )

        assertTrue(results.isEmpty())
    }

    @Test
    fun fuzzyMatchesAreCappedToResultLimit() {
        val exact =
            setting(
                id = "e",
                title = "Search",
            )
        val fuzzyRows =
            (1..30).map { i ->
                setting(
                    id = "f$i",
                    title = "Serch option $i",
                )
            }

        val results =
            AppSettingsSearchAlgorithm.search(
                fullList = listOf(exact) + fuzzyRows,
                queryContext = SearchQueryContext.fromRawQuery("search"),
                recentSettingScores = emptyMap(),
                resultLimit = 5,
                enableFuzzyMatching = true,
                isLowRamDevice = false,
            )

        assertEquals(5, results.size)
        assertEquals("Search", results[0].title)
    }

    @Test
    fun preparedSearchEvaluatesVisibilityOnlyForMatchingRowsWhenFuzzyIsOff() {
        val checkedRules = mutableListOf<AppSettingVisibilityRule>()
        val matchingHidden =
            PreparedAppSettingData(
                setting =
                    setting(
                        id = "hidden_match",
                        title = "Assistant voice mode",
                    ),
                visibilityRule = AppSettingVisibilityRule.ASSISTANT_VOICE_MODE,
            )
        val nonMatchingConditional =
            PreparedAppSettingData(
                setting =
                    setting(
                        id = "unrelated_conditional",
                        title = "Excluded items",
                    ),
                visibilityRule = AppSettingVisibilityRule.EXCLUDED_ITEMS,
            )
        val matchingVisible =
            PreparedAppSettingData(
                setting =
                    setting(
                        id = "visible_match",
                        title = "Assistant shortcut",
                    ),
                visibilityRule = AppSettingVisibilityRule.ALWAYS_VISIBLE,
            )

        val results =
            AppSettingsSearchAlgorithm.searchPrepared(
                preparedCatalog = listOf(matchingHidden, nonMatchingConditional, matchingVisible),
                queryContext = SearchQueryContext.fromRawQuery("assistant"),
                enableFuzzyMatching = false,
                isVisible = { rule ->
                    checkedRules.add(rule)
                    rule != AppSettingVisibilityRule.ASSISTANT_VOICE_MODE
                },
            )

        assertEquals(listOf("visible_match"), results.map { it.id })
        assertTrue(AppSettingVisibilityRule.ASSISTANT_VOICE_MODE in checkedRules)
        assertTrue(AppSettingVisibilityRule.EXCLUDED_ITEMS !in checkedRules)
    }

    @Test
    fun preparedSearchMatchesKeywordAndRanksTitleAheadOfKeyword() {
        val keywordMatch =
            AppSettingResult(
                id = "kw",
                title = "Appearance",
                description = "Customize look",
                keywords = listOf("dark", "amoled"),
                action = AppSettingResultAction.NAVIGATE,
                destination = AppSettingsTarget.Page(SettingsDetailType.APPEARANCE),
                toggleKey = null,
            )
        val titleMatch =
            AppSettingResult(
                id = "title",
                title = "Dark theme",
                description = null,
                keywords = emptyList(),
                action = AppSettingResultAction.NAVIGATE,
                destination = AppSettingsTarget.Page(SettingsDetailType.APPEARANCE),
                toggleKey = null,
            )

        val prepared = AppSettingsSearchAlgorithm.prepareCatalog(listOf(keywordMatch, titleMatch))
        val results =
            AppSettingsSearchAlgorithm.searchPrepared(
                preparedCatalog = prepared,
                queryContext = SearchQueryContext.fromRawQuery("dark"),
                enableFuzzyMatching = false,
            )

        assertEquals(listOf("title", "kw"), results.map { it.id })
    }

    private fun setting(
        id: String,
        title: String,
    ): AppSettingResult =
        AppSettingResult(
            id = id,
            title = title,
            description = null,
            keywords = emptyList(),
            action = AppSettingResultAction.NAVIGATE,
            destination = AppSettingsTarget.Page(SettingsDetailType.SEARCH_RESULTS),
            toggleKey = null,
        )
}
