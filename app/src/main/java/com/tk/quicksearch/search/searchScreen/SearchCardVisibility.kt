package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.core.CurrencyConverterStatus
import com.tk.quicksearch.search.core.DictionaryStatus
import com.tk.quicksearch.search.core.WeatherStatus
import com.tk.quicksearch.search.core.AiSearchStatus
import com.tk.quicksearch.search.core.WorldClockStatus
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.tools.aiSearch.QuickSearchHelp
import com.tk.quicksearch.tools.aiTools.CurrencyConversionIntentParser
import com.tk.quicksearch.tools.aiTools.DictionaryIntentParser
import com.tk.quicksearch.tools.aiTools.ConfirmedWeatherQuery
import com.tk.quicksearch.tools.aiTools.WeatherIntentParser
import com.tk.quicksearch.tools.aiTools.WorldClockIntentParser

internal data class SearchCardVisibility(
    val showCurrencyConverter: Boolean,
    val showWorldClock: Boolean,
    val showDictionary: Boolean,
    val showWeather: Boolean,
    val showCurrencyConverterSearchCard: Boolean,
    val showDictionarySearchCard: Boolean,
    val showWorldClockSearchCard: Boolean,
    val showWeatherSearchCard: Boolean,
    /** The place the "Get weather" button names: the one in the query, else the home location. */
    val weatherLocation: String?,
    val showCustomToolSearchCard: Boolean,
    val showAiFollowUpAction: Boolean,
    val isQuickSearchHelpQuery: Boolean,
    val showQuickSearchHelpCard: Boolean,
)

internal fun searchCardVisibility(
    state: SearchUiState,
    activeCustomToolPresent: Boolean,
): SearchCardVisibility {
    val isCurrencyConverterAliasMode = state.isCurrencyConverterAliasMode
    val isWorldClockAliasMode = state.isWorldClockAliasMode
    val isDictionaryAliasMode = state.isDictionaryAliasMode
    val isWeatherAliasMode = state.isWeatherAliasMode
    val showCurrencyConverter =
            (state.currencyConverterEnabled || isCurrencyConverterAliasMode) &&
                    state.currencyConverterState.status != CurrencyConverterStatus.Idle
    val showWorldClock =
            (state.worldClockEnabled || isWorldClockAliasMode) &&
                    state.worldClockState.status != WorldClockStatus.Idle
    val showDictionary =
            (state.dictionaryEnabled || isDictionaryAliasMode) &&
                    state.dictionaryState.status != DictionaryStatus.Idle
    val showWeather =
            (state.weatherEnabled || isWeatherAliasMode) &&
                    state.weatherState.status != WeatherStatus.Idle
    val showCalculatorResult = state.calculatorState.isVisible
    val trimmedQuery = state.query.trim()
    val showCurrencyConverterSearchCard =
            (state.currencyConverterEnabled || isCurrencyConverterAliasMode) &&
                    !showCalculatorResult &&
                    !showCurrencyConverter &&
                    !showWorldClock &&
                    !showDictionary &&
                    !showWeather &&
                    if (isCurrencyConverterAliasMode) {
                        true // always show when alias mode is active
                    } else {
                        trimmedQuery.isNotBlank() &&
                                CurrencyConversionIntentParser.parseConfirmed(trimmedQuery) != null
                    }
    val showDictionarySearchCard =
            (state.dictionaryEnabled || isDictionaryAliasMode) &&
                    !showCalculatorResult &&
                    !showCurrencyConverter &&
                    !showWorldClock &&
                    !showDictionary &&
                    !showWeather &&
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
                    !showCalculatorResult &&
                    !showCurrencyConverter &&
                    !showWorldClock &&
                    !showDictionary &&
                    !showWeather &&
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
                    !showCalculatorResult &&
                    !showCurrencyConverter &&
                    !showWorldClock &&
                    !showDictionary &&
                    !showWeather &&
                    if (isWeatherAliasMode) {
                        // A blank alias loads the home location by itself, so no button for it.
                        trimmedQuery.isNotBlank()
                    } else {
                        confirmedWeatherQuery != null
                    }
    val showCustomToolSearchCard =
            activeCustomToolPresent &&
                    state.hasApiKey &&
                    !showCalculatorResult &&
                    state.AiSearchState.status == AiSearchStatus.Idle
    val showAiFollowUpAction =
            state.AiSearchState.status == AiSearchStatus.Success &&
                    !state.AiSearchState.answer.isNullOrBlank() &&
                    state.detectedCustomToolId == null
    // Built-in `@help` alias; it doesn't lock the query, so any alias chip takes precedence.
    val isQuickSearchHelpQuery =
            state.detectedShortcutTarget == null &&
                    state.detectedAliasSearchSection == null &&
                    !state.calculatorState.isToolMode &&
                    !isCurrencyConverterAliasMode &&
                    !isWorldClockAliasMode &&
                    !isDictionaryAliasMode &&
                    !isWeatherAliasMode &&
                    state.detectedCustomToolId == null &&
                    state.detectedTaskerIntentId == null &&
                    QuickSearchHelp.questionOrNull(trimmedQuery) != null
    val showQuickSearchHelpCard =
            isQuickSearchHelpQuery && state.AiSearchState.status == AiSearchStatus.Idle

    return SearchCardVisibility(
        showCurrencyConverter = showCurrencyConverter,
        showWorldClock = showWorldClock,
        showDictionary = showDictionary,
        showWeather = showWeather,
        showCurrencyConverterSearchCard = showCurrencyConverterSearchCard,
        showDictionarySearchCard = showDictionarySearchCard,
        showWorldClockSearchCard = showWorldClockSearchCard,
        showWeatherSearchCard = showWeatherSearchCard,
        weatherLocation =
            confirmedWeatherQuery?.requestedLocation?.trim()?.takeIf { it.isNotEmpty() }
                ?: state.weatherLocation.trim().takeIf { it.isNotEmpty() },
        showCustomToolSearchCard = showCustomToolSearchCard,
        showAiFollowUpAction = showAiFollowUpAction,
        isQuickSearchHelpQuery = isQuickSearchHelpQuery,
        showQuickSearchHelpCard = showQuickSearchHelpCard,
    )
}
