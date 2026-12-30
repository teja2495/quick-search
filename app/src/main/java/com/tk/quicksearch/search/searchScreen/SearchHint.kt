package com.tk.quicksearch.search.searchScreen

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchSectionUiMetadataRegistry
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.notificationHistory.NotificationHistoryAccess
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import kotlinx.coroutines.delay

private const val SEARCH_HINT_ROTATION_INTERVAL_MS = 5000L

@Composable
internal fun rememberSearchHint(state: SearchUiState): String {
    val isCalculatorMode = state.calculatorState.isCalculatorMode
    val isUnitConverterMode = state.calculatorState.isUnitConverterMode
    val isCurrencyConverterAliasMode = state.isCurrencyConverterAliasMode
    val isWorldClockAliasMode = state.isWorldClockAliasMode
    val isDictionaryAliasMode = state.isDictionaryAliasMode
    val isWeatherAliasMode = state.isWeatherAliasMode
    val isPlaceFinderAliasMode = state.isPlaceFinderAliasMode
    val activeCustomTool = state.detectedCustomToolId?.let { id -> state.customTools.find { it.id == id } }
    val hintSearchAnything = stringResource(R.string.search_hint)
    val staticSearchHint =
        stringResource(
            if (BuildConfig.DEBUG) {
                // Debug builds override app_name to "QS Debug"
                R.string.app_name
            } else {
                R.string.search_hint_static
            },
        )
    val calculatorEnabled = state.isBooleanSettingEnabled(SearchToolType.CALCULATOR.setting)
    val unitConverterEnabled = state.isBooleanSettingEnabled(SearchToolType.UNIT_CONVERTER.setting)
    val dateCalculatorEnabled = state.isBooleanSettingEnabled(SearchToolType.DATE_CALCULATOR.setting)
    val notificationAccessGranted by NotificationHistoryAccess.granted.collectAsState()
    // stringArrayResource returns a new array each call; arrays compare by identity, so key on a list
    val cycleHints = stringArrayResource(R.array.search_hints_cycle).toList()
    // Indices must stay in sync with R.array.search_hints_cycle order in strings.xml
    val defaultHints = remember(
        hintSearchAnything,
        cycleHints,
        state.disabledSections,
        state.hasContactPermission,
        state.hasCalendarPermission,
        state.hasFilePermission,
        state.hasUsagePermission,
        notificationAccessGranted,
        state.hasApiKey,
        calculatorEnabled,
        unitConverterEnabled,
        dateCalculatorEnabled,
        state.currencyConverterEnabled,
        state.worldClockEnabled,
        state.dictionaryEnabled,
        state.weatherEnabled,
        state.weatherLocationConfigured,
    ) {
        val gated = listOf(
            cycleHints[0] to
                (
                    SearchSection.APPS !in state.disabledSections &&
                        SearchSection.CONTACTS !in state.disabledSections && state.hasContactPermission &&
                        SearchSection.FILES !in state.disabledSections && state.hasFilePermission
                ),
            cycleHints[1] to (SearchSection.CALENDAR !in state.disabledSections && state.hasCalendarPermission),
            cycleHints[2] to (SearchSection.APP_SHORTCUTS !in state.disabledSections),
            cycleHints[3] to (SearchSection.SETTINGS !in state.disabledSections),
            cycleHints[4] to state.currencyConverterEnabled,
            cycleHints[5] to unitConverterEnabled,
            cycleHints[6] to dateCalculatorEnabled,
            cycleHints[7] to calculatorEnabled,
            cycleHints[8] to state.worldClockEnabled,
            cycleHints[9] to state.dictionaryEnabled,
            cycleHints[10] to state.weatherEnabled,
            cycleHints[11] to true,
            cycleHints[12] to true,
            cycleHints[13] to (SearchSection.REMINDERS !in state.disabledSections),
            // Screen Time only matches English search terms, so its hint isn't translated
            cycleHints[14] to state.hasUsagePermission,
            // Notification History is found through the device settings section
            cycleHints[15] to
                (SearchSection.SETTINGS !in state.disabledSections && notificationAccessGranted == true),
            cycleHints[16] to state.hasApiKey,
            cycleHints[17] to state.hasApiKey,
            cycleHints[18] to
                (
                    SearchSection.NOTES !in state.disabledSections &&
                        SearchSection.REMINDERS !in state.disabledSections
                ),
        )
        listOf(hintSearchAnything) + gated.filter { it.second }.map { it.first }.shuffled()
    }

    val isDefaultHintMode =
            !isCalculatorMode &&
                    !isUnitConverterMode &&
                    !isCurrencyConverterAliasMode &&
                    !isWorldClockAliasMode &&
                    !isDictionaryAliasMode &&
                    !isWeatherAliasMode &&
                    !isPlaceFinderAliasMode &&
                    state.detectedExtension == null &&
                    activeCustomTool == null &&
                    state.detectedAliasSearchSection == null

    var hintIndex by remember { mutableStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(isDefaultHintMode, state.searchHintsEnabled) {
        if (!isDefaultHintMode || !state.searchHintsEnabled) {
            hintIndex = 0
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(SEARCH_HINT_ROTATION_INTERVAL_MS)
                hintIndex = (hintIndex + 1) % defaultHints.size
            }
        }
    }

    val searchHintText =
            when {
                isCalculatorMode -> stringResource(R.string.calculator_enter_math_expression_hint)
                isUnitConverterMode -> stringResource(R.string.unit_converter_enter_conversion_hint)
                isCurrencyConverterAliasMode ->
                        stringResource(R.string.search_hint_currency_converter)
                isWorldClockAliasMode -> stringResource(R.string.search_hint_world_clock)
                isDictionaryAliasMode -> stringResource(R.string.search_hint_dictionary)
                isWeatherAliasMode -> stringResource(R.string.search_hint_weather)
                isPlaceFinderAliasMode -> stringResource(R.string.search_hint_place_finder)
                state.detectedExtension != null -> stringResource(state.detectedExtension.hintRes)
                activeCustomTool != null -> activeCustomTool.name
                state.detectedAliasSearchSection != null ->
                    stringResource(
                        SearchSectionUiMetadataRegistry
                            .metadataFor(state.detectedAliasSearchSection)
                            .searchHintRes,
                    )
                !state.searchHintsEnabled -> staticSearchHint
                else -> defaultHints[hintIndex % defaultHints.size]
            }
    return searchHintText
}
