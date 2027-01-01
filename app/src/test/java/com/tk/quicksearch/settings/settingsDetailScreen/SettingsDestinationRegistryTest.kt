package com.tk.quicksearch.settings.settingsDetailScreen

import com.tk.quicksearch.app.navigation.SettingsNavigationMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDestinationRegistryTest {

    @Test
    fun searchablePageIdsAreStableAndUnique() {
        val ids = SettingsDetailType.entries.mapNotNull { it.searchShortcut?.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals("app_settings_gemini_api", SettingsDetailType.GEMINI_API_CONFIG.searchShortcut?.id)
        assertEquals("app_settings_bookmarks_list", SettingsDetailType.BOOKMARKS.searchShortcut?.id)
    }

    @Test
    fun resolveBackDestinationUsesExpectedFallbacks() {
        assertEquals(
            SettingsDetailType.SEARCH_RESULTS,
            SettingsDetailType.APP_SHORTCUTS.resolveBackDestination(sourceDetailType = null),
        )
        assertEquals(
            SettingsDetailType.TOOLS,
            SettingsDetailType.UNIT_CONVERTER_INFO.resolveBackDestination(sourceDetailType = null),
        )
        assertNull(SettingsDetailType.TOOLS.resolveBackDestination(sourceDetailType = null))
    }

    @Test
    fun toolsReturnsToSearchResultsOnlyWhenOpenedFromIt() {
        val tools = SettingsDetailType.TOOLS
        assertEquals(SettingsDetailType.SEARCH_RESULTS, tools.resolveBackDestination(SettingsDetailType.SEARCH_RESULTS))
        assertNull(tools.resolveBackDestination(SettingsDetailType.CUSTOM_TOOL_EDITOR))
    }

    @Test
    fun privacyPolicyReturnsToThePageThatOpenedIt() {
        val policy = SettingsDetailType.PRIVACY_POLICY
        assertEquals(SettingsDetailType.PERMISSIONS, policy.resolveBackDestination(SettingsDetailType.PERMISSIONS))
        assertNull(policy.resolveBackDestination(sourceDetailType = null))

        SettingsNavigationMemory.markOpenedFromSearch(policy)
        assertTrue(SettingsNavigationMemory.returnsToSearch(policy, sourceDetailType = null))
        SettingsNavigationMemory.markOpenedFromSearch(null)
        assertFalse(SettingsNavigationMemory.returnsToSearch(policy, sourceDetailType = null))
    }

    @Test
    fun openSourceLicenseReturnsToAbout() {
        val license = SettingsDetailType.OPEN_SOURCE_LICENSE
        assertEquals(SettingsDetailType.ABOUT, license.resolveBackDestination(sourceDetailType = null))
        assertEquals(SettingsDetailType.ABOUT, license.resolveBackDestination(SettingsDetailType.ABOUT))
        assertNull(SettingsDetailType.ABOUT.resolveBackDestination(license))
    }

    @Test
    fun geminiApiConfigPrefersSourceDestinationWhenProvided() {
        assertEquals(
            SettingsDetailType.TOOLS,
            SettingsDetailType.GEMINI_API_CONFIG.resolveBackDestination(
                sourceDetailType = SettingsDetailType.TOOLS,
            ),
        )
        assertNull(
            SettingsDetailType.GEMINI_API_CONFIG.resolveBackDestination(sourceDetailType = null),
        )
    }
}
