package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.searchEngines.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoOpenSearchTargetTest {
    private val google = SearchTarget.Engine(SearchEngine.GOOGLE)
    private val targets = listOf(google, SearchTarget.Engine(SearchEngine.CHATGPT))
    private val enabled =
        mapOf(BooleanSettings.AUTO_OPEN_TOP_RESULT_SEARCH_ENGINE.setting.preferenceKey to true)

    @Test
    fun picksTheFirstEngineWhenNothingWasFound() {
        assertEquals(google, autoOpenSearchTarget(SearchUiState(query = "zxcv", booleanSettings = enabled), targets))
    }

    @Test
    fun staysOffByDefault() {
        assertNull(autoOpenSearchTarget(SearchUiState(query = "zxcv"), targets))
    }

    @Test
    fun doesNotSearchWhileAResultIsShown() {
        val app =
            AppInfo(
                appName = "Maps",
                packageName = "com.example.maps",
                lastUsedTime = 1L,
                totalTimeInForeground = 1L,
                firstInstallTime = 1L,
                isSystemApp = false,
                hasLaunchIntent = true,
            )
        val state = SearchUiState(query = "map", searchResults = listOf(app), booleanSettings = enabled)
        assertNull(autoOpenSearchTarget(state, targets))
    }

    @Test
    fun doesNothingWithoutAQueryOrAnEngine() {
        assertNull(autoOpenSearchTarget(SearchUiState(query = " ", booleanSettings = enabled), targets))
        assertNull(autoOpenSearchTarget(SearchUiState(query = "zxcv", booleanSettings = enabled), emptyList()))
    }
}
