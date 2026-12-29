package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.core.SearchEnginesVisibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs each rule over every combination of the five layout settings, so a new rule can't miss one. */
class SearchLayoutSpecTest {
    private val booleans = listOf(false, true)

    /** All 32 settings combinations, in the plain Home state (no query, nothing expanded). */
    private val homeLayouts =
        booleans.flatMap { overlay ->
            booleans.flatMap { oneHanded ->
                booleans.flatMap { bottomBar ->
                    booleans.flatMap { compactEngines ->
                        booleans.map { compactLayout ->
                            SearchLayoutSpec(
                                isOverlay = overlay,
                                oneHandedMode = oneHanded,
                                bottomSearchBarEnabled = bottomBar,
                                compactEngines = compactEngines,
                                compactLayout = compactLayout,
                                showSearchField = true,
                                hasQuery = false,
                                isSectionExpanded = false,
                                isSearchHistoryExpanded = false,
                                showsToolResult = false,
                                showsAiAnswer = false,
                                hasSearchableAiAnswer = false,
                                hasEngineOrSectionAlias = false,
                            )
                        }
                    }
                }
            }
        }

    private val searchLayouts = homeLayouts.map { it.copy(hasQuery = true) }

    private fun SearchLayoutSpec.bottom(
        engines: SearchEnginesVisibility =
            if (compactEngines) SearchEnginesVisibility.Compact else SearchEnginesVisibility.Hidden,
        pills: Boolean = false,
        tool: Boolean = false,
        followUp: Boolean = false,
    ) = bottomArea(
        enginesState = engines,
        hasBarAction = tool || followUp || (isOverlay && pills),
        hasToolAction = tool,
        isFollowUpInputVisible = followUp,
        hasQuickActions = isOverlay && pills,
    )

    @Test
    fun coversEverySettingsCombination() {
        assertEquals(32, homeLayouts.toSet().size)
    }

    @Test
    fun resultsFollowOneHandedModeWhateverTheOtherSettings() {
        (homeLayouts + searchLayouts).forEach { assertEquals("$it", it.oneHandedMode, it.resultsAnchoredToBottom) }
    }

    @Test
    fun contentReadFromTheTopIsNeverAnchoredToTheBottom() {
        searchLayouts.forEach {
            assertFalse("$it", it.copy(isSectionExpanded = true).resultsAnchoredToBottom)
            assertFalse("$it", it.copy(isSearchHistoryExpanded = true).resultsAnchoredToBottom)
            assertFalse("$it", it.copy(showsToolResult = true).resultsAnchoredToBottom)
            assertFalse("$it", it.copy(showsAiAnswer = true).resultsAnchoredToBottom)
        }
    }

    @Test
    fun everyToolCountsAsAToolResult() {
        assertFalse(ToolResultVisibility().any)
        listOf(
            ToolResultVisibility(calculator = true),
            ToolResultVisibility(currencyConverter = true),
            ToolResultVisibility(worldClock = true),
            ToolResultVisibility(dictionary = true),
            ToolResultVisibility(weather = true),
            ToolResultVisibility(speedTest = true),
            ToolResultVisibility(placeFinder = true),
        ).forEach { assertTrue("$it", it.any) }
    }

    @Test
    fun searchBarIsInExactlyOnePlaceOrHidden() {
        homeLayouts.forEach {
            assertTrue("$it", it.barAtTop != it.barAtBottom)
            assertEquals("$it", it.bottomSearchBarEnabled, it.barAtBottom)
            val pinnedGlance = it.copy(showSearchField = false)
            assertFalse("$it", pinnedGlance.barAtTop || pinnedGlance.barAtBottom)
            assertFalse("$it", pinnedGlance.usesOverlaySplitLayout)
        }
    }

    @Test
    fun openKeyboardButtonNeedsTheBarAtTheTopAndNothingExpanded() {
        homeLayouts.forEach {
            assertEquals("$it", !it.bottomSearchBarEnabled, it.allowsOpenKeyboardButton)
            assertFalse("$it", it.copy(isSectionExpanded = true).allowsOpenKeyboardButton)
            assertFalse("$it", it.copy(isSearchHistoryExpanded = true).allowsOpenKeyboardButton)
        }
    }

    @Test
    fun onlyFullScreenHomeAnchoredOverABottomBarSlidesWithTheKeyboard() {
        val sliding = homeLayouts.filter { it.slidesWithKeyboard }
        assertTrue(sliding.isNotEmpty())
        sliding.forEach { assertTrue("$it", !it.isOverlay && it.barAtBottom && it.resultsAnchoredToBottom) }
        assertFalse(searchLayouts.any { it.slidesWithKeyboard })
    }

    @Test
    fun overlayDecisionsNeverLeakIntoTheFullScreenApp() {
        (homeLayouts + searchLayouts).filterNot { it.isOverlay }.forEach {
            assertFalse("$it", it.usesOverlaySplitLayout || it.overlayFloatsEnginePill || it.bottom(tool = true).openKeyboardOnBackdrop)
        }
        (homeLayouts + searchLayouts).filter { it.isOverlay }.forEach {
            assertTrue("$it", it.usesOverlaySplitLayout)
            assertEquals("$it", it.compactEngines, it.overlayFloatsEnginePill)
            assertFalse("$it", it.needsGapUnderResultCard || it.needsWallpaperTextContrast || it.slidesWithKeyboard)
            assertFalse("$it", it.engineStripPadsForKeyboard(isNumberPadOnScreen = false))
        }
    }

    @Test
    fun compactLayoutAndCompactEnginesAreIndependent() {
        searchLayouts.forEach {
            val otherCards = it.copy(compactLayout = !it.compactLayout)
            assertEquals("$it", it.bottom(), otherCards.bottom())
            assertEquals("$it", it.hasInlineEngines(false), otherCards.hasInlineEngines(false))
            val otherEngines = it.copy(compactEngines = !it.compactEngines)
            assertEquals("$it", it.needsWallpaperTextContrast, otherEngines.needsWallpaperTextContrast)
        }
    }

    @Test
    fun inlineEnginesShowForInlineStyleOrUrls() {
        searchLayouts.forEach {
            assertEquals("$it", !it.compactEngines, it.showsInlineEngines(false, queryLength = 2, resultsHidden = false))
            assertTrue("$it", it.showsInlineEngines(true, queryLength = 2, resultsHidden = false))
            assertFalse("$it", it.showsInlineEngines(false, queryLength = 1, resultsHidden = false))
            assertFalse("$it", it.showsInlineEngines(true, queryLength = 2, resultsHidden = true))
        }
        homeLayouts.forEach { assertFalse("$it", it.hasInlineEngines(isUrlQuery = true)) }
    }

    @Test
    fun inlineEnginesStayUnderAnAiAnswer() {
        searchLayouts.forEach {
            val answered = it.copy(showsAiAnswer = true, hasSearchableAiAnswer = true)
            assertEquals("$it", !it.compactEngines, answered.showsInlineEnginesUnderAiAnswer)
            assertFalse("$it", it.copy(showsAiAnswer = true).showsInlineEnginesUnderAiAnswer)
            assertFalse("$it", answered.copy(isSectionExpanded = true).showsInlineEnginesUnderAiAnswer)
        }
    }

    @Test
    fun bottomBarSharesACardWithCompactEnginesOrAnAction() {
        searchLayouts.forEach {
            assertEquals("$it", it.barAtBottom && it.compactEngines, it.bottom().barSharesCard)
            assertEquals("$it", it.barAtBottom, it.bottom(tool = true).barSharesCard)
            assertEquals("$it", it.barAtBottom, it.bottom(followUp = true).barSharesCard)
        }
    }

    @Test
    fun barLeavesTheCardWhenAnAliasOrExpandedContentTakesOver() {
        searchLayouts.forEach {
            listOf(
                it.copy(hasEngineOrSectionAlias = true),
                it.copy(isSectionExpanded = true),
                it.copy(isSearchHistoryExpanded = true),
            ).forEach { layout -> assertFalse("$layout", layout.bottom(tool = true).barSharesCard) }
        }
    }

    @Test
    fun onlyTheOverlayWithInlineEnginesGivesThePillsTheCardAlone() {
        searchLayouts.forEach {
            val expected = it.isOverlay && it.barAtBottom && !it.compactEngines
            assertEquals("$it", expected, it.bottom(pills = true).cardHoldsOnlyPills)
            assertFalse("$it", it.bottom(pills = true, tool = true).cardHoldsOnlyPills)
            assertFalse("$it", it.bottom(pills = true, followUp = true).cardHoldsOnlyPills)
        }
    }

    @Test
    fun pillsShareTheEngineSurfaceWheneverThereIsOne() {
        searchLayouts.forEach {
            assertEquals("$it", it.compactEngines, it.bottom().engineAreaHostsPills)
            assertTrue("$it", it.bottom(tool = true).engineAreaHostsPills)
            assertTrue("$it", it.bottom(followUp = true).engineAreaHostsPills)
            assertFalse("$it", it.copy(isSearchHistoryExpanded = true).bottom().engineAreaHostsPills)
        }
    }

    @Test
    fun actionsFloatOnlyInTheOverlayWithInlineEnginesAndATopBar() {
        searchLayouts.forEach {
            val expected = it.isOverlay && !it.compactEngines && !it.barAtBottom
            assertEquals("$it", expected, it.bottom(tool = true).actionsFloat)
            assertFalse("$it", it.bottom(tool = true, followUp = true).actionsFloat)
            assertEquals("$it", expected, it.bottom(pills = true).actionsFloat)
            // Open Keyboard on its own floats too.
            assertEquals("$it", expected, it.bottom().actionsFloat)
            assertEquals("$it", it.isOverlay && (it.compactEngines || expected), it.bottom().openKeyboardOnBackdrop)
            assertEquals(
                "$it",
                it.isOverlay && (it.compactEngines || expected),
                it.bottom(tool = true).openKeyboardOnBackdrop,
            )
        }
    }
}
