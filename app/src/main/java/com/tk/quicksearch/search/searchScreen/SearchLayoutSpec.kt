package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.core.SearchEnginesVisibility
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.noted.NotedToDoListAlias
import com.tk.quicksearch.tools.quickAnswer.QuickSearchHelp

/** Which built-in tool results are on screen. Pass this instead of one flag per tool. */
internal data class ToolResultVisibility(
    val calculator: Boolean = false,
    val currencyConverter: Boolean = false,
    val worldClock: Boolean = false,
    val dictionary: Boolean = false,
    val weather: Boolean = false,
    val speedTest: Boolean = false,
    val placeFinder: Boolean = false,
    val extension: Boolean = false,
) {
    val any: Boolean
        get() =
            calculator || currencyConverter || worldClock || dictionary || weather || speedTest || placeFinder ||
                extension
}

/**
 * Every layout decision of the Home and Search screen, resolved from the user's layout settings and
 * what is on screen. UI code reads the named decisions below instead of combining the settings
 * itself; a new decision that depends on more than one of them belongs here, with a case in
 * SearchLayoutSpecTest. See layout-modes.md beside this file for what each mode means.
 */
internal data class SearchLayoutSpec(
    /** Drawn by OverlayActivity over other apps, rather than as the full-screen app. */
    val isOverlay: Boolean,
    /** The One-Handed Mode setting itself. For how results sit now, use [resultsAnchoredToBottom]. */
    val oneHandedMode: Boolean,
    /** The Bottom Searchbar setting itself. For where the bar is now, use [barAtBottom]. */
    val bottomSearchBarEnabled: Boolean,
    /** Search Engines Style: compact (a strip above the keyboard) or inline (cards in the results). */
    val compactEngines: Boolean,
    /** Compact Layout: results and Home have no cards. Unrelated to [compactEngines]. */
    val compactLayout: Boolean,
    /** False only in pinned glance mode (PinnedGlanceMode). */
    val showSearchField: Boolean,
    val hasQuery: Boolean,
    val isSectionExpanded: Boolean,
    val isSearchHistoryExpanded: Boolean,
    val showsToolResult: Boolean,
    val showsAiAnswer: Boolean,
    /** An AI answer to a plain question is loading or has arrived (see [hasSearchableAiAnswer]). */
    val hasSearchableAiAnswer: Boolean,
    /** The query starts with a search engine's alias or a section's alias. */
    val hasEngineOrSectionAlias: Boolean,
) {
    /** Neither a result section nor the search history takes up the whole content area. */
    val nothingExpanded: Boolean
        get() = !isSectionExpanded && !isSearchHistoryExpanded

    // Search bar

    val barAtBottom: Boolean
        get() = showSearchField && bottomSearchBarEnabled

    val barAtTop: Boolean
        get() = showSearchField && !bottomSearchBarEnabled

    // Results

    /**
     * Results sit at the bottom of the screen in reverse order, and scroll in reverse. Expanded
     * lists, tool results, and AI answers read from the top, so they don't.
     */
    val resultsAnchoredToBottom: Boolean
        get() = oneHandedMode && nothingExpanded && !showsToolResult && !showsAiAnswer

    /** The overlay's results card is already padded evenly, so only the full screen adds a gap. */
    val needsGapUnderResultCard: Boolean
        get() = resultsAnchoredToBottom && hasQuery && !isOverlay

    /** Pulling past the bottom of Home opens the keyboard. */
    val pullingPastBottomOpensKeyboard: Boolean
        get() = bottomSearchBarEnabled && resultsAnchoredToBottom

    /** Without cards, text sits right on the wallpaper. The overlay always has a surface behind it. */
    val needsWallpaperTextContrast: Boolean
        get() = compactLayout && !isOverlay

    /** Home rides on the keyboard as one block, so it can slide on a layer. */
    val slidesWithKeyboard: Boolean
        get() = !isOverlay && barAtBottom && oneHandedMode && !hasQuery && nothingExpanded

    /**
     * The results leave room for inline engine cards. URLs always list the browsers inline. The
     * cards themselves also wait for a second character ([showsInlineEngines]).
     */
    fun hasInlineEngines(isUrlQuery: Boolean): Boolean = hasQuery && (!compactEngines || isUrlQuery)

    fun showsInlineEngines(isUrlQuery: Boolean, queryLength: Int, resultsHidden: Boolean): Boolean =
        !resultsHidden && hasInlineEngines(isUrlQuery) && (isUrlQuery || queryLength > 1)

    /**
     * An AI answer (loading or finished) hides the regular results, but the inline engine cards stay
     * below it so the question can still be searched elsewhere. Compact engines keep their own strip.
     */
    val showsInlineEnginesUnderAiAnswer: Boolean
        get() = hasQuery && !compactEngines && nothingExpanded && hasSearchableAiAnswer

    // Overlay

    /** The overlay's bar and results float as separate cards; pinned glance mode is a single card. */
    val usesOverlaySplitLayout: Boolean
        get() = isOverlay && showSearchField

    /** The overlay floats the compact engine strip as a pill, as wide as its cards. */
    val overlayFloatsEnginePill: Boolean
        get() = isOverlay && compactEngines && nothingExpanded

    /** The overlay's results card may have nothing in it. */
    val overlayContentMayBeEmpty: Boolean
        get() = !hasQuery && nothingExpanded

    // Bottom area

    /** Whether the layout has a place for the Open Keyboard button; a bottom bar replaces it. */
    val allowsOpenKeyboardButton: Boolean
        get() = nothingExpanded && !barAtBottom

    /** The engine strip keeps itself above the keyboard; otherwise whatever is below it does. */
    fun engineStripPadsForKeyboard(isNumberPadOnScreen: Boolean): Boolean =
        !isOverlay && !isNumberPadOnScreen && !barAtBottom

    /**
     * How the bottom area is put together.
     *
     * @param hasBarAction a tool action (Ask follow up, …), the AI follow-up input, or the overlay's
     *   quick-action pills or number pad show with the search bar
     * @param hasToolAction a tool action button shows
     * @param hasQuickActions the overlay's quick-action pills show, or are still animating out
     */
    fun bottomArea(
        enginesState: SearchEnginesVisibility,
        hasBarAction: Boolean,
        hasToolAction: Boolean,
        isFollowUpInputVisible: Boolean,
        hasQuickActions: Boolean = false,
    ): BottomAreaSpec {
        val barSharesCard =
            barAtBottom && (compactEngines || hasBarAction) && nothingExpanded && !hasEngineOrSectionAlias
        val cardHoldsOnlyPills =
            barSharesCard && !compactEngines && !isFollowUpInputVisible && !hasToolAction
        val hasEngineArea =
            isFollowUpInputVisible ||
                cardHoldsOnlyPills ||
                enginesState is SearchEnginesVisibility.Compact ||
                (enginesState is SearchEnginesVisibility.Hidden && hasToolAction)
        val actionsFloat =
            isOverlay && !compactEngines && !barSharesCard && nothingExpanded &&
                (hasToolAction || hasQuickActions || !barAtBottom) &&
                !isFollowUpInputVisible && enginesState is SearchEnginesVisibility.Hidden
        return BottomAreaSpec(
            barSharesCard = barSharesCard,
            cardHoldsOnlyPills = cardHoldsOnlyPills,
            engineAreaHostsPills =
                (barSharesCard || !barAtBottom) && !isSearchHistoryExpanded && hasEngineArea,
            actionsFloat = actionsFloat,
            openKeyboardOnBackdrop = isOverlay && (compactEngines || actionsFloat),
        )
    }
}

/** See [SearchLayoutSpec.bottomArea]. */
internal data class BottomAreaSpec(
    /**
     * The bottom search bar sits at the top of one rounded card (InsetSearchCard) shared with the
     * engine row, tool action, or follow-up input below it.
     */
    val barSharesCard: Boolean,
    /** That card has only the quick-action pills (Number Keyboard, Call, …) in it. */
    val cardHoldsOnlyPills: Boolean,
    /** The quick-action pills sit inside the engine strip or card, rather than in a band of their own. */
    val engineAreaHostsPills: Boolean,
    /**
     * With inline engines, the overlay's tool action (Get weather, Ask follow up, …), quick-action
     * pills (Number Keyboard, Call, …), and Open Keyboard button are floating cards of their own on the dimmed
     * backdrop, with no strip behind them.
     */
    val actionsFloat: Boolean,
    /** The overlay's Open Keyboard buttons sit on the dimmed backdrop, not inside a bottom strip. */
    val openKeyboardOnBackdrop: Boolean,
)

internal fun searchLayoutSpec(
    state: SearchUiState,
    toolResults: ToolResultVisibility,
    expandedSection: ExpandedSection,
    isSearchHistoryExpanded: Boolean,
    isOverlay: Boolean,
    showSearchField: Boolean,
): SearchLayoutSpec =
    SearchLayoutSpec(
        isOverlay = isOverlay,
        oneHandedMode = state.oneHandedMode,
        bottomSearchBarEnabled = state.bottomSearchBarEnabled,
        compactEngines = state.isSearchEngineCompactMode,
        compactLayout = !state.cardLayoutEnabled,
        showSearchField = showSearchField,
        hasQuery = state.query.isNotBlank(),
        isSectionExpanded = expandedSection != ExpandedSection.NONE,
        isSearchHistoryExpanded = isSearchHistoryExpanded,
        showsToolResult = toolResults.any,
        showsAiAnswer = state.QuickAnswerState.status != QuickAnswerStatus.Idle,
        hasSearchableAiAnswer = hasSearchableAiAnswer(state),
        hasEngineOrSectionAlias =
            state.detectedShortcutTarget != null || state.detectedAliasSearchSection != null,
    )

/**
 * Whether a loading or finished AI answer is on screen whose question also makes sense on a
 * search engine.
 * Custom tool, `@help` and notification summary questions don't.
 */
internal fun hasSearchableAiAnswer(state: SearchUiState): Boolean =
    (state.QuickAnswerState.status == QuickAnswerStatus.Loading ||
        state.QuickAnswerState.status == QuickAnswerStatus.Success) &&
        !state.QuickAnswerState.isQuickSearchHelp &&
        !state.QuickAnswerState.isNotificationSummary &&
        state.detectedCustomToolId == null

/** Whether a tool, AI answer, or alias takes over the results, leaving the regular ones out. */
internal fun hidesRegularResults(state: SearchUiState, toolResults: ToolResultVisibility): Boolean =
    state.QuickAnswerState.status != QuickAnswerStatus.Idle ||
        toolResults.any ||
        state.detectedShortcutTarget != null ||
        state.detectedAliasSearchSection != null ||
        state.isCurrencyConverterAliasMode ||
        state.isWorldClockAliasMode ||
        state.isDictionaryAliasMode ||
        state.isWeatherAliasMode ||
        state.isPlaceFinderAliasMode ||
        state.detectedCustomToolId != null ||
        state.detectedTaskerIntentId != null ||
        state.detectedExtension != null ||
        QuickSearchHelp.questionOrNull(state.query) != null ||
        NotedToDoListAlias.isShowing(state.query)
