package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AtAGlanceCollapsibleSection
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.itemCount
import androidx.compose.ui.Modifier
import com.tk.quicksearch.search.core.*
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AtAGlanceCard
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AtAGlanceItems
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.NowPlayingCard
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.NowPlayingGlance
import com.tk.quicksearch.searchEngines.*
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.searchEngines.engineCards.NoResultsSearchEngineCards
import com.tk.quicksearch.search.webSuggestions.WebSuggestionsSection
import com.tk.quicksearch.tools.aiTools.CurrencyConverterResult
import com.tk.quicksearch.tools.aiTools.DictionaryResult
import com.tk.quicksearch.tools.extensions.ExtensionResultContent
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerResult
import com.tk.quicksearch.tools.aiTools.WorldClockResult
import com.tk.quicksearch.tools.aiTools.WeatherResult
import com.tk.quicksearch.search.searchScreen.components.InfoBanner
import com.tk.quicksearch.search.searchScreen.renderSection
import com.tk.quicksearch.search.searchScreen.PredictedSubmitTarget
import com.tk.quicksearch.search.searchScreen.SearchLayoutSpec
import com.tk.quicksearch.search.searchScreen.ToolResultVisibility
import com.tk.quicksearch.search.searchScreen.visibleOtherSearchItemIds
import com.tk.quicksearch.search.other.OtherSearchItemActionHandler
import com.tk.quicksearch.search.other.OtherSearchItemId
import com.tk.quicksearch.search.other.OtherSearchResults
import com.tk.quicksearch.tools.placeFinder.PlaceFinderResult
import com.tk.quicksearch.tools.speedTest.SpeedTestResult

@Composable
internal fun NonSectionLayoutItem(
    itemType: ItemPriorityConfig.ItemType,
    state: SearchUiState,
    hasQuery: Boolean,
    isHomeCalendarExpanded: Boolean,
    hidePinnedAndAppsWhenSearchHistoryExpanded: Boolean,
    hasAtAGlanceSection: Boolean,
    atAGlanceRendered: Boolean,
    onAtAGlanceRendered: () -> Unit,
    isReversed: Boolean,
    shouldDeferSearchHistoryUntilAtAGlance: Boolean,
    deferredSearchHistoryRendered: Boolean,
    onDeferredSearchHistoryRendered: () -> Unit,
    renderSearchHistoryBlock: @Composable () -> Unit,
    hideHomeSectionTitleRows: Boolean,
    userPreferences: UserAppPreferences,
    nowPlaying: NowPlayingGlance?,
    effectiveShowWallpaperBackground: Boolean,
    hasStandaloneTodayCalendarSection: Boolean,
    regularSectionParams: SectionRenderParams,
    appearedHomeContentKeys: MutableSet<String>,
    sectionContextForRecentHistoryExpansion: SectionRenderContext,
    atAGlanceContent: (@Composable (Boolean, Boolean) -> Unit)?,
    atAGlanceItems: AtAGlanceItems,
    layout: SearchLayoutSpec,
    toolResults: ToolResultVisibility,
    onGeminiModelInfoClick: () -> Unit,
    onOtherSearchItemAction: OtherSearchItemActionHandler,
    showQuickAnswer: Boolean,
    quickAnswerState: QuickAnswerState?,
    onOpenQuickAnswerConfigure: () -> Unit,
    onSearchWithAiProvider: (String) -> Unit,
    onPhoneNumberClick: (String) -> Unit,
    onEmailClick: (String) -> Unit,
    hideResults: Boolean,
    showWebSuggestions: Boolean,
    onWebSuggestionClick: (String) -> Unit,
    showRecentItems: Boolean,
    isUrlQuery: Boolean,
    queryLength: Int,
    inlineTargets: List<SearchTarget>,
    onSearchTargetClick: (String, SearchTarget) -> Unit,
    onCustomizeSearchEnginesClick: () -> Unit,
    onSearchEngineLongPress: () -> Unit,
    predictedTarget: PredictedSubmitTarget?,
) {
        when (itemType) {
            ItemPriorityConfig.ItemType.UPCOMING_ALARM -> {
                if (
                    !hasQuery &&
                    !isHomeCalendarExpanded &&
                    !hidePinnedAndAppsWhenSearchHistoryExpanded &&
                    hasAtAGlanceSection &&
                    !atAGlanceRendered
                ) {
                    // Search history sits between the apps and At a Glance, so it renders on the
                    // far side of At a Glance from the apps grid in either layout direction.
                    if (isReversed && shouldDeferSearchHistoryUntilAtAGlance && !deferredSearchHistoryRendered) {
                        renderSearchHistoryBlock()
                        onDeferredSearchHistoryRendered()
                    }
                    // Media gets its own card on the search-bar side of the other At a Glance
                    // rows. The section title is the collapsible header around all the cards
                    // (when section titles are shown), so the cards themselves show none.
                    val glanceCards: @Composable () -> Unit = {
                        if (nowPlaying != null && !isReversed) {
                            NowPlayingCard(glance = nowPlaying, showWallpaperBackground = effectiveShowWallpaperBackground)
                        }
                        if (hasStandaloneTodayCalendarSection && regularSectionParams.calendarParams != null) {
                            HomeLoadingAnimatedContent(
                                animationKey = HOME_TODAY_CALENDAR_ANIMATION_KEY,
                                enabled = true,
                                appearedKeys = appearedHomeContentKeys,
                            ) {
                                renderSection(
                                    section = SearchSection.CALENDAR,
                                    params = regularSectionParams,
                                    sectionContext = sectionContextForRecentHistoryExpansion.copy(
                                        shouldRenderCalendar = false,
                                        calendarEventsList = emptyList(),
                                        atAGlanceContent = atAGlanceContent,
                                        atAGlanceContentFirst = !isReversed,
                                        hideHomeSectionTitleRows = true,
                                    ),
                                )
                            }
                        } else {
                            // Today's events (even ones that have all ended) can load after the other
                            // rows; the card is already on screen by then, so moving it into the
                            // calendar host must not restart its first-appearance fade.
                            if (atAGlanceItems.isNotEmpty()) appearedHomeContentKeys.add(HOME_TODAY_CALENDAR_ANIMATION_KEY)
                            AtAGlanceCard(
                                items = atAGlanceItems,
                                showWallpaperBackground = effectiveShowWallpaperBackground,
                            )
                        }
                        if (nowPlaying != null && isReversed) {
                            NowPlayingCard(glance = nowPlaying, showWallpaperBackground = effectiveShowWallpaperBackground)
                        }
                    }
                    if (!hideHomeSectionTitleRows) {
                        var isGlanceExpanded by rememberSaveable {
                            mutableStateOf(userPreferences.isAtAGlanceExpanded())
                        }
                        val nowMillis = System.currentTimeMillis()
                        val todayEventCount =
                            sectionContextForRecentHistoryExpansion.todayCalendarEventsList.count { event ->
                                event.allDay || event.endMillis >= nowMillis
                            }
                        AtAGlanceCollapsibleSection(
                            itemCount =
                                atAGlanceItems.itemCount + todayEventCount + (if (nowPlaying != null) 1 else 0),
                            isExpanded = isGlanceExpanded,
                            onToggle = {
                                isGlanceExpanded = !isGlanceExpanded
                                userPreferences.setAtAGlanceExpanded(isGlanceExpanded)
                            },
                            showWallpaperBackground = effectiveShowWallpaperBackground,
                        ) {
                            glanceCards()
                        }
                    } else {
                        glanceCards()
                    }
                    onAtAGlanceRendered()
                    if (!isReversed && shouldDeferSearchHistoryUntilAtAGlance && !deferredSearchHistoryRendered) {
                        renderSearchHistoryBlock()
                        onDeferredSearchHistoryRendered()
                    }
                }
            }

            ItemPriorityConfig.ItemType.ERROR_BANNER -> {
                if (state.screenState is ScreenVisibilityState.Error) {
                    InfoBanner(
                        message = state.screenState.message,
                    )
                }
            }

            ItemPriorityConfig.ItemType.CALCULATOR_RESULT -> {
                if (toolResults.calculator) {
                    state.calculatorState.toolType.renderResult(
                        state.calculatorState,
                        effectiveShowWallpaperBackground,
                    )
                }
            }

            ItemPriorityConfig.ItemType.CURRENCY_CONVERTER_RESULT -> {
                if (toolResults.currencyConverter) {
                    CurrencyConverterResult(
                            currencyConverterState = state.currencyConverterState,
                            showWallpaperBackground = effectiveShowWallpaperBackground,
                            onCheckRatesOnGoogle = { query ->
                                onSearchTargetClick(query, SearchTarget.Engine(SearchEngine.GOOGLE))
                            },
                    )
                }
            }

            ItemPriorityConfig.ItemType.WORD_CLOCK_RESULT -> {
                if (toolResults.worldClock) {
                    WorldClockResult(
                            worldClockState = state.worldClockState,
                            showWallpaperBackground = effectiveShowWallpaperBackground,
                    )
                }
            }

            ItemPriorityConfig.ItemType.DICTIONARY_RESULT -> {
                if (toolResults.dictionary) {
                    DictionaryResult(
                            dictionaryState = state.dictionaryState,
                            showWallpaperBackground = effectiveShowWallpaperBackground,
                            onSearchOnGoogle = { query ->
                                onSearchTargetClick(query, SearchTarget.Engine(SearchEngine.GOOGLE))
                            },
                    )
                }
            }

            ItemPriorityConfig.ItemType.WEATHER_RESULT -> {
                if (toolResults.weather) {
                    WeatherResult(
                        weatherState = state.weatherState,
                        showWallpaperBackground = effectiveShowWallpaperBackground,
                        onSearchOnGoogle = { query ->
                            onSearchTargetClick(query, SearchTarget.Engine(SearchEngine.GOOGLE))
                        },
                    )
                }
            }

            ItemPriorityConfig.ItemType.SPEED_TEST_RESULT -> {
                if (toolResults.speedTest) {
                    SpeedTestResult(
                        speedTestState = state.speedTestState,
                        showWallpaperBackground = effectiveShowWallpaperBackground,
                    )
                }
            }

            ItemPriorityConfig.ItemType.PLACE_FINDER_RESULT -> {
                if (toolResults.placeFinder) {
                    PlaceFinderResult(
                        state = state.placeFinderState,
                        showWallpaperBackground = effectiveShowWallpaperBackground,
                        onGeminiModelInfoClick = onGeminiModelInfoClick,
                        onOpenQuickAnswerConfigure = onOpenQuickAnswerConfigure,
                        onSearchOnGoogle = { query ->
                            onSearchTargetClick(query, SearchTarget.Engine(SearchEngine.GOOGLE))
                        },
                    )
                }
            }

            ItemPriorityConfig.ItemType.EXTENSION_RESULT -> {
                if (toolResults.extension) {
                    ExtensionResultContent(
                        state = state.extensionState,
                        showWallpaperBackground = effectiveShowWallpaperBackground,
                        onSearchOnGoogle = { query ->
                            onSearchTargetClick(query, SearchTarget.Engine(SearchEngine.GOOGLE))
                        },
                    )
                }
            }

            ItemPriorityConfig.ItemType.OTHER_RESULTS -> {
                if (!hasQuery || !state.topMatchesEnabled) {
                    OtherSearchResults(
                        query = state.query,
                        pinnedItemOrder = state.pinnedNonAppItemOrder,
                        state = state.screenTimeState,
                        showNotificationSummary =
                            OtherSearchItemId.NOTIFICATION_SUMMARY in state.visibleOtherSearchItemIds(),
                        showWallpaperBackground = effectiveShowWallpaperBackground,
                        iconPackPackage = state.selectedIconPackPackage,
                        onAction = onOtherSearchItemAction,
                    )
                }
            }

            ItemPriorityConfig.ItemType.QUICK_ANSWER_RESULT -> {
                if (showQuickAnswer && quickAnswerState != null) {
                    QuickAnswerResult(
                        quickAnswerState = quickAnswerState,
                        quickAnswerLlmProviderId = state.quickAnswerLlmProviderId,
                        showWallpaperBackground = effectiveShowWallpaperBackground,
                        onGeminiModelInfoClick = onGeminiModelInfoClick,
                        onOpenQuickAnswerConfigure = onOpenQuickAnswerConfigure,
                        hasApiKey = state.hasApiKey,
                        onSearchOnGoogle = { query ->
                            onSearchTargetClick(query, SearchTarget.Engine(SearchEngine.GOOGLE))
                        },
                        onSearchWithAiProvider = onSearchWithAiProvider,
                        onPhoneNumberClick = onPhoneNumberClick,
                        onEmailClick = onEmailClick,
                    )
                }
            }

            // --- Suggestions & Engines ---
            ItemPriorityConfig.ItemType.WEB_SUGGESTIONS -> {
                val allowWebSuggestions =
                    !hideResults || state.detectedShortcutTarget != null
                val isVisible = allowWebSuggestions && hasQuery && showWebSuggestions

                if (isVisible) {
                    WebSuggestionsSection(
                        suggestions = state.webSuggestions,
                        onSuggestionClick = onWebSuggestionClick,
                        showWallpaperBackground = effectiveShowWallpaperBackground,
                        reverseOrder = isReversed,
                        isShortcutDetected = state.detectedShortcutTarget != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            ItemPriorityConfig.ItemType.RECENT_QUERIES -> {
                val isVisible = !hideResults && showRecentItems
                if (isVisible) {
                    if (deferredSearchHistoryRendered) {
                        return
                    }
                    if (shouldDeferSearchHistoryUntilAtAGlance && !atAGlanceRendered) {
                        return
                    }
                    renderSearchHistoryBlock()
                    onDeferredSearchHistoryRendered()
                }
            }

            ItemPriorityConfig.ItemType.SEARCH_ENGINES_INLINE -> {
                // Compact engines are a strip below the results instead (SearchScreenBottomChrome).
                val showInlineSearchEngines =
                    layout.showsInlineEngines(isUrlQuery, queryLength, resultsHidden = hideResults) ||
                        layout.showsInlineEnginesUnderAiAnswer

                if (showInlineSearchEngines) {
                    NoResultsSearchEngineCards(
                        query = state.query,
                        enabledEngines = inlineTargets,
                        onSearchEngineClick = onSearchTargetClick,
                        onCustomizeClick =
                        onCustomizeSearchEnginesClick,
                        onSearchEngineLongPress =
                        onSearchEngineLongPress,
                        showCustomizeCard = false,
                        isReversed = isReversed,
                        showWallpaperBackground =
                            effectiveShowWallpaperBackground,
                        predictedTarget = predictedTarget,
                        appIconShape = state.appIconShape,
                        iconPackPackage = state.selectedIconPackPackage,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Compact engines render outside this list; no layout config places them here.
            ItemPriorityConfig.ItemType.SEARCH_ENGINES_COMPACT -> Unit

            ItemPriorityConfig.ItemType.NO_RESULTS_MESSAGE -> {
                if (!hideResults) {
                    NoResultsMessage(state)
                }
            }

            ItemPriorityConfig.ItemType.APPS_SECTION,
            ItemPriorityConfig.ItemType.APP_SHORTCUTS_SECTION,
            ItemPriorityConfig.ItemType.FILES_SECTION,
            ItemPriorityConfig.ItemType.CONTACTS_SECTION,
            ItemPriorityConfig.ItemType.SETTINGS_SECTION,
            ItemPriorityConfig.ItemType.CALENDAR_SECTION,
            ItemPriorityConfig.ItemType.REMINDERS_SECTION,
            ItemPriorityConfig.ItemType.NOTES_SECTION,
            ItemPriorityConfig.ItemType.NOTED_SECTION,
            ItemPriorityConfig.ItemType.BOOKMARKS_SECTION,
            ItemPriorityConfig.ItemType.APP_SETTINGS_SECTION,
            -> Unit
        }
}
