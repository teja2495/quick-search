package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.search.core.CurrencyConverterStatus
import com.tk.quicksearch.search.core.DictionaryStatus
import com.tk.quicksearch.search.core.WeatherStatus
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.core.WorldClockStatus
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.other.OtherSearchItemId
import com.tk.quicksearch.search.other.OtherSearchItemRegistry
import com.tk.quicksearch.searchEngines.AliasHandler
import com.tk.quicksearch.tools.extensions.ExtensionStatus
import com.tk.quicksearch.tools.quickAnswer.QuickSearchHelp
import com.tk.quicksearch.tools.aiTools.CurrencyConversionIntentParser
import com.tk.quicksearch.tools.aiTools.DictionaryIntentParser
import com.tk.quicksearch.tools.aiTools.ConfirmedWeatherQuery
import com.tk.quicksearch.tools.aiTools.WeatherIntentParser
import com.tk.quicksearch.tools.aiTools.WorldClockIntentParser
import com.tk.quicksearch.tools.placeFinder.PlaceFinderStatus
import com.tk.quicksearch.tools.speedTest.SpeedTestIntentParser
import com.tk.quicksearch.tools.notificationSummary.NotificationSummaryIntentParser
import com.tk.quicksearch.tools.notificationSummary.NotificationSummarySetting
import com.tk.quicksearch.tools.speedTest.SpeedTestSetting
import com.tk.quicksearch.tools.speedTest.SpeedTestStatus

internal data class SearchCardVisibility(
    val toolResults: ToolResultVisibility,
    val showCurrencyConverterSearchCard: Boolean,
    val showDictionarySearchCard: Boolean,
    val showWorldClockSearchCard: Boolean,
    val showWeatherSearchCard: Boolean,
    val showSpeedTestCard: Boolean,
    val showPlaceFinderSearchCard: Boolean,
    /** Submitting searches the active extension; there is no button for it, since typing also does. */
    val canSearchExtension: Boolean,
    /** The query is a phrase asking for the summary, so submitting runs it. */
    val canSubmitNotificationSummary: Boolean,
    /** The place the "Get weather" button names: the one in the query, else the home location. */
    val weatherLocation: String?,
    val showCustomToolSearchCard: Boolean,
    val showAiFollowUpAction: Boolean,
    val isQuickSearchHelpQuery: Boolean,
    val showQuickSearchHelpCard: Boolean,
)

internal val SearchUiState.hasNoActiveAlias: Boolean
    get() =
        detectedShortcutTarget == null &&
            detectedAliasSearchSection == null &&
            !calculatorState.isToolMode &&
            !isCurrencyConverterAliasMode &&
            !isWorldClockAliasMode &&
            !isDictionaryAliasMode &&
            !isWeatherAliasMode &&
            !isPlaceFinderAliasMode &&
            detectedCustomToolId == null &&
            detectedTaskerIntentId == null &&
            detectedExtension == null

/** The summary can be started now: its tool is on, with a key and an alias, and no alias is active. */
private val SearchUiState.isNotificationSummaryOn: Boolean
    get() =
        hasApiKey &&
            isBooleanSettingEnabled(NotificationSummarySetting) &&
            !AliasHandler.isRequiredAliasMissing(NotificationSummarySetting, shortcutCodes) &&
            hasNoActiveAlias

/** Whether the "Summarize notifications" result may show; it leaves once an answer takes over. */
private val SearchUiState.canShowNotificationSummaryResult: Boolean
    get() =
        QuickAnswerState.status == QuickAnswerStatus.Idle &&
            !OtherSearchItemRegistry.isExcluded(OtherSearchItemId.NOTIFICATION_SUMMARY, excludedOtherItemIds) &&
            isNotificationSummaryOn

/** The hard-coded results that match the query. */
internal fun SearchUiState.visibleOtherSearchItemIds(): List<OtherSearchItemId> =
    OtherSearchItemRegistry.visibleSearchItemIds(
        query = query,
        pinnedItemOrder = pinnedNonAppItemOrder,
        screenTimeState = screenTimeState,
        canSummarizeNotifications = canShowNotificationSummaryResult,
    )

/** Whether any hard-coded result shows, pinned ones included. */
internal fun SearchUiState.hasVisibleOtherResult(): Boolean =
    OtherSearchItemRegistry.hasVisibleResult(
        query = query,
        pinnedItemOrder = pinnedNonAppItemOrder,
        screenTimeState = screenTimeState,
        canSummarizeNotifications = canShowNotificationSummaryResult,
    )

private val SearchUiState.speedTestEnabled: Boolean
    get() = BuildConfig.INTERNET_SPEED_TEST && isBooleanSettingEnabled(SpeedTestSetting)

internal fun SearchUiState.matchesSpeedTestQuery(query: String): Boolean =
    speedTestEnabled && SpeedTestIntentParser.matches(query)

internal fun searchCardVisibility(
    state: SearchUiState,
    activeCustomToolPresent: Boolean,
): SearchCardVisibility {
    val isCurrencyConverterAliasMode = state.isCurrencyConverterAliasMode
    val isWorldClockAliasMode = state.isWorldClockAliasMode
    val isDictionaryAliasMode = state.isDictionaryAliasMode
    val isWeatherAliasMode = state.isWeatherAliasMode
    val toolResults =
            ToolResultVisibility(
                calculator = state.calculatorState.isVisible,
                currencyConverter =
                    (state.currencyConverterEnabled || isCurrencyConverterAliasMode) &&
                        state.currencyConverterState.status != CurrencyConverterStatus.Idle,
                worldClock =
                    (state.worldClockEnabled || isWorldClockAliasMode) &&
                        state.worldClockState.status != WorldClockStatus.Idle,
                dictionary =
                    (state.dictionaryEnabled || isDictionaryAliasMode) &&
                        state.dictionaryState.status != DictionaryStatus.Idle,
                weather =
                    (state.weatherEnabled || isWeatherAliasMode) &&
                        state.weatherState.status != WeatherStatus.Idle,
                speedTest = state.speedTestEnabled && state.speedTestState.status != SpeedTestStatus.Idle,
                placeFinder =
                    state.isPlaceFinderAliasMode && state.placeFinderState.status != PlaceFinderStatus.Idle,
                extension =
                    state.detectedExtension != null && state.extensionState.status != ExtensionStatus.Idle,
            )
    val trimmedQuery = state.query.trim()
    val showCurrencyConverterSearchCard =
            (state.currencyConverterEnabled || isCurrencyConverterAliasMode) &&
                    !toolResults.any &&
                    if (isCurrencyConverterAliasMode) {
                        true // always show when alias mode is active
                    } else {
                        trimmedQuery.isNotBlank() &&
                                CurrencyConversionIntentParser.parseConfirmed(trimmedQuery) != null
                    }
    val showDictionarySearchCard =
            (state.dictionaryEnabled || isDictionaryAliasMode) &&
                    !toolResults.any &&
                    if (isDictionaryAliasMode) {
                        true
                    } else {
                        trimmedQuery.isNotBlank() &&
                                DictionaryIntentParser.parseConfirmed(trimmedQuery) != null
                    }
    // No button for World Clock: its card shows by itself once typing pauses. This still lets
    // Enter show it right away.
    val showWorldClockSearchCard =
            (state.worldClockEnabled || isWorldClockAliasMode) &&
                    // Already looked up and no place matched: an ordinary query.
                    state.worldClockState.activeQuery != trimmedQuery &&
                    !toolResults.any &&
                    if (isWorldClockAliasMode) {
                        true
                    } else {
                        // "<place> time" may be no place ("screen time"), so it doesn't claim
                        // Enter or hide the top result before its card has found the place.
                        trimmedQuery.isNotBlank() &&
                                WorldClockIntentParser.parseConfirmed(trimmedQuery)
                                        ?.exactPlaceOnly == false
                    }
    val confirmedWeatherQuery =
            if (isWeatherAliasMode) {
                ConfirmedWeatherQuery(
                    requestedLocation = trimmedQuery.takeIf { it.isNotBlank() },
                    originalQuery = trimmedQuery,
                )
            } else {
                WeatherIntentParser.parseConfirmed(trimmedQuery)
            }
    val weatherLocationAvailable =
            state.weatherLocationConfigured ||
                    confirmedWeatherQuery?.requestedLocation?.isNotBlank() == true
    val showWeatherSearchCard =
            (state.weatherEnabled || isWeatherAliasMode) &&
                    weatherLocationAvailable &&
                    !toolResults.any &&
                    if (isWeatherAliasMode) {
                        // A blank alias loads the home location by itself, so no button for it.
                        trimmedQuery.isNotBlank()
                    } else {
                        confirmedWeatherQuery != null
                    }
    val showCustomToolSearchCard =
            activeCustomToolPresent &&
                    state.hasApiKey &&
                    !toolResults.calculator &&
                    state.QuickAnswerState.status == QuickAnswerStatus.Idle
    val showAiFollowUpAction =
            state.QuickAnswerState.status == QuickAnswerStatus.Success &&
                    !state.QuickAnswerState.answer.isNullOrBlank() &&
                    !state.QuickAnswerState.isWikipedia &&
                    !state.QuickAnswerState.isNotificationSummary &&
                    state.detectedCustomToolId == null
    val hasNoActiveAlias = state.hasNoActiveAlias
    val showSpeedTestCard =
            hasNoActiveAlias &&
                    !toolResults.any &&
                    state.matchesSpeedTestQuery(trimmedQuery)
    val showPlaceFinderSearchCard =
            state.isPlaceFinderAliasMode && !toolResults.any && trimmedQuery.isNotBlank()
    val canSubmitNotificationSummary =
            NotificationSummaryIntentParser.matches(trimmedQuery) &&
                    !toolResults.any &&
                    state.isNotificationSummaryOn &&
                    // Kept while access is off, to try again once it's granted.
                    (state.QuickAnswerState.status == QuickAnswerStatus.Idle ||
                            state.QuickAnswerState.needsNotificationAccess)
    // Built-in `@help` alias; it doesn't lock the query, so any alias chip takes precedence.
    val isQuickSearchHelpQuery =
            hasNoActiveAlias &&
                    QuickSearchHelp.questionOrNull(trimmedQuery) != null
    val showQuickSearchHelpCard =
            isQuickSearchHelpQuery && state.QuickAnswerState.status == QuickAnswerStatus.Idle

    return SearchCardVisibility(
        toolResults = toolResults,
        showCurrencyConverterSearchCard = showCurrencyConverterSearchCard,
        showDictionarySearchCard = showDictionarySearchCard,
        showWorldClockSearchCard = showWorldClockSearchCard,
        showWeatherSearchCard = showWeatherSearchCard,
        showSpeedTestCard = showSpeedTestCard,
        showPlaceFinderSearchCard = showPlaceFinderSearchCard,
        canSearchExtension = state.detectedExtension != null && trimmedQuery.isNotBlank(),
        canSubmitNotificationSummary = canSubmitNotificationSummary,
        weatherLocation =
            confirmedWeatherQuery?.requestedLocation?.trim()?.takeIf { it.isNotEmpty() }
                ?: state.weatherLocation.trim().takeIf { it.isNotEmpty() },
        showCustomToolSearchCard = showCustomToolSearchCard,
        showAiFollowUpAction = showAiFollowUpAction,
        isQuickSearchHelpQuery = isQuickSearchHelpQuery,
        showQuickSearchHelpCard = showQuickSearchHelpCard,
    )
}
