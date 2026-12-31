package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.noted.NotedToDoListAlias
import com.tk.quicksearch.shared.util.isLikelyWebUrl
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.search.other.OtherSearchItemRegistry

internal data class PredictedSearchTargetState(
    val isNonSubmittableSuggestionsTab: Boolean,
    val firstSubmittableGridApp: com.tk.quicksearch.search.models.AppInfo?,
    val suffixAliasMatchIgnoringTrailingSpace: Pair<String, SearchTarget>?,
    val isOtherSearchResultVisible: Boolean,
    val predictedTargetForIndicator: PredictedSubmitTarget?,
    val hideResultsForTopMatchSubmit: Boolean,
)

@Composable
internal fun rememberPredictedSearchTargetState(
    state: SearchUiState,
    renderingState: SectionRenderingState,
    appsParams: AppsSectionParams,
    enabledTargets: List<SearchTarget>,
    isImeVisible: Boolean,
    isPhysicalKeyboardConnected: Boolean,
    cardVisibility: SearchCardVisibility,
): PredictedSearchTargetState {
    val shouldShowPredictedHighlight = isImeVisible
    val isNonSubmittableSuggestionsTab = appsParams.isNonSubmittableSuggestionsTab()
    val firstSubmittableGridApp =
            remember(
                    appsParams.isSearching,
                    appsParams.selectedSuggestionTab,
                    appsParams.apps,
                    appsParams.pinnedApps,
                    appsParams.pinnedAndRecentApps,
                    appsParams.mostUsedApps,
            ) {
                appsParams.firstSubmittableGridApp()
            }
    val predictedTarget =
            remember(
                    shouldShowPredictedHighlight,
                    state.query,
                    firstSubmittableGridApp,
                    renderingState.appShortcutResults,
                    renderingState.contactResults,
                    renderingState.fileResults,
                    renderingState.settingResults,
                    renderingState.calendarEvents,
                    renderingState.appSettingResults,
                    state.detectedShortcutTarget,
                    state.searchTargetsOrder,
                    state.defaultBrowserPackage,
                    enabledTargets,
            ) {
                if (!shouldShowPredictedHighlight) {
                    null
                } else {
                    val defaultBrowserPackage =
                            if (isLikelyWebUrl(state.query.trim())) {
                                state.defaultBrowserPackage
                            } else {
                                null
                            }
                    resolvePredictedSubmitTarget(
                            query = state.query,
                            firstApp = firstSubmittableGridApp,
                            renderingState = renderingState,
                            enabledTargets = enabledTargets,
                            detectedShortcutTarget = state.detectedShortcutTarget,
                            searchTargetsOrder = state.searchTargetsOrder,
                            defaultBrowserPackage = defaultBrowserPackage,
                    )
                }
            }
    val suffixAliasTargets =
            remember(
                    state.isAliasSuffixEnabled,
                    enabledTargets,
                    state.shortcutCodes,
                    state.shortcutEnabled,
            ) {
                if (!state.isAliasSuffixEnabled) {
                    emptyMap()
                } else {
                    buildSuffixSearchTargetAliases(
                            enabledTargets = enabledTargets,
                            shortcutCodes = state.shortcutCodes,
                            shortcutEnabled = state.shortcutEnabled,
                    )
                }
            }
    val suffixAliasMatchIgnoringTrailingSpace =
            remember(state.query, suffixAliasTargets) {
                detectSuffixSearchTargetAlias(
                        query = state.query,
                        aliases = suffixAliasTargets,
                        requireTrailingSpace = false,
                )
            }
    val hasSuffixAliasKeywordAtQueryEnd = suffixAliasMatchIgnoringTrailingSpace != null
    // Screen Time only: it opens nothing, so Enter must not skip past it to a web search.
    val isOtherSearchResultVisible =
        OtherSearchItemRegistry.hasVisibleResult(
            query = state.query,
            pinnedItemOrder = state.pinnedNonAppItemOrder,
            screenTimeState = state.screenTimeState,
        )
    val shouldShowTopResultIndicator =
            state.openTopResultUsingKeyboardEnabled &&
                (state.topResultIndicatorEnabled || isPhysicalKeyboardConnected)
    val predictedTargetForIndicator =
            if (shouldShowTopResultIndicator &&
                    !isNonSubmittableSuggestionsTab &&
                    !isOtherSearchResultVisible &&
                    !cardVisibility.isQuickSearchHelpQuery &&
                    !cardVisibility.showCurrencyConverterSearchCard &&
                    !cardVisibility.showDictionarySearchCard &&
                    !cardVisibility.showWeatherSearchCard &&
                    !cardVisibility.showPlaceFinderSearchCard &&
                    !cardVisibility.canSearchExtension &&
                    !cardVisibility.canSubmitNotificationSummary &&
                    !cardVisibility.showWorldClockSearchCard &&
                    !hasSuffixAliasKeywordAtQueryEnd &&
                    !NotedToDoListAlias.isShowing(state.query)) {
                predictedTarget
            } else null
    val hideResultsForTopMatchSubmit = hidesRegularResults(state, cardVisibility.toolResults)
    return PredictedSearchTargetState(
        isNonSubmittableSuggestionsTab,
        firstSubmittableGridApp,
        suffixAliasMatchIgnoringTrailingSpace,
        isOtherSearchResultVisible,
        predictedTargetForIndicator,
        hideResultsForTopMatchSubmit,
    )
}
