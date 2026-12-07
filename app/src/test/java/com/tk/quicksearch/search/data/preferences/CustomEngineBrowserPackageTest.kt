package com.tk.quicksearch.search.data.preferences

import com.tk.quicksearch.searchEngines.IN_APP_BROWSER_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomEngineBrowserPackageTest {
    private fun roundTrip(browserPackage: String?): String? =
        SearchEnginePreferences.decodeCustomEngineBrowserPackage(
            SearchEnginePreferences.encodeCustomEngineBrowserPackage(browserPackage),
        )

    @Test
    fun defaultBrowserSurvivesRoundTrip() {
        assertNull(roundTrip(null))
    }

    @Test
    fun inAppAndSpecificBrowsersSurviveRoundTrip() {
        assertEquals(IN_APP_BROWSER_PACKAGE, roundTrip(IN_APP_BROWSER_PACKAGE))
        assertEquals("com.android.chrome", roundTrip("com.android.chrome"))
    }

    @Test
    fun storedBlankValueMeansDefaultBrowser() {
        assertNull(SearchEnginePreferences.decodeCustomEngineBrowserPackage(""))
    }
}
