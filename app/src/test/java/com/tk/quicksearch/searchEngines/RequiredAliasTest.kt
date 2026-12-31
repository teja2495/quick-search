package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.settings.toolsSettings.ToolSettingsRegistry
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.notificationSummary.NotificationSummarySetting
import com.tk.quicksearch.tools.placeFinder.PlaceFinderSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequiredAliasTest {
    private val summaryId = AliasHandler.NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID

    @Test
    fun extensionsAndNotificationSummaryNeedAnAlias() {
        assertEquals(summaryId, AliasHandler.requiredAliasIdFor(NotificationSummarySetting))
        ExtensionType.entries.forEach {
            assertEquals(it.aliasFeatureId, AliasHandler.requiredAliasIdFor(it.setting))
        }
        assertNull(AliasHandler.requiredAliasIdFor(PlaceFinderSetting))
        assertNull(AliasHandler.requiredAliasIdFor(null))
    }

    @Test
    fun aToolIsMissingItsAliasUntilOneIsSet() {
        assertTrue(AliasHandler.isRequiredAliasMissing(NotificationSummarySetting, emptyMap()))
        assertTrue(AliasHandler.isRequiredAliasMissing(NotificationSummarySetting, mapOf(summaryId to "")))
        assertFalse(AliasHandler.isRequiredAliasMissing(NotificationSummarySetting, mapOf(summaryId to "nsm")))
        assertFalse(AliasHandler.isRequiredAliasMissing(PlaceFinderSetting, emptyMap()))
    }

    @Test
    fun theDefaultAliasIsSuggestedUnlessTaken() {
        assertEquals("nsm", AliasHandler.defaultRequiredAlias(summaryId, emptyMap()))
        assertEquals("", AliasHandler.defaultRequiredAlias(summaryId, mapOf("google" to "nsm")))
        assertEquals("", AliasHandler.defaultRequiredAlias(ExtensionType.entries.first().aliasFeatureId, emptyMap()))
    }

    @Test
    fun onlyNotificationSummaryNeedsAnAliasInTheToolsList() {
        assertEquals(
            listOf(summaryId),
            ToolSettingsRegistry.definitions.filter { it.aliasRequired }.map { it.aliasFeatureId },
        )
    }
}
