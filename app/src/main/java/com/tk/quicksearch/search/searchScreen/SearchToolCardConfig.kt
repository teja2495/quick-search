package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols

@Composable
internal fun toolCardConfig(
    isSearchHistoryExpanded: Boolean,
    showAiFollowUpAction: Boolean,
    onShowAiFollowUpInput: () -> Unit,
    showQuickSearchHelpCard: Boolean,
    onQuickSearchHelpClick: () -> Unit,
    showCurrencyConverterSearchCard: Boolean,
    onCurrencyConversionClick: () -> Unit,
    showDictionarySearchCard: Boolean,
    onDictionarySearchClick: () -> Unit,
    showWeatherSearchCard: Boolean,
    weatherLocation: String?,
    onWeatherSearchClick: () -> Unit,
    showCustomToolSearchCard: Boolean,
    customToolName: String?,
    onCustomToolSearchClick: () -> Unit,
    showTaskerIntentCard: Boolean,
    taskerIntentName: String?,
    onTaskerIntentClick: () -> Unit,
    showWorldClockSearchCard: Boolean,
    onWorldClockSearchClick: () -> Unit,
): ToolCardConfig? {
    return if (isSearchHistoryExpanded) {
                null
            } else {
                when {
                    showAiFollowUpAction ->
                            ToolCardConfig(
                                    label = stringResource(R.string.direct_search_ask_follow_up),
                                    icon = MaterialSymbols.QuestionAnswer,
                                    onClick = { onShowAiFollowUpInput() },
                            )
                    showQuickSearchHelpCard ->
                            ToolCardConfig(
                                    label = stringResource(R.string.quick_search_help_action),
                                    icon = MaterialSymbols.HelpOutline,
                                    onClick = onQuickSearchHelpClick,
                            )
                    showCurrencyConverterSearchCard ->
                            ToolCardConfig(
                                    label = stringResource(R.string.get_currency_value),
                                    icon = MaterialSymbols.CurrencyExchange,
                                    onClick = onCurrencyConversionClick,
                            )
                    showDictionarySearchCard ->
                            ToolCardConfig(
                                    label = stringResource(R.string.search_in_dictionary),
                                    icon = MaterialSymbols.Search,
                                    onClick = onDictionarySearchClick,
                            )
                    showWeatherSearchCard ->
                            ToolCardConfig(
                                    label =
                                        weatherLocation?.let {
                                            stringResource(R.string.weather_get_for_location, it)
                                        } ?: stringResource(R.string.get_weather),
                                    icon = MaterialSymbols.Cloud,
                                    onClick = onWeatherSearchClick,
                            )
                    showCustomToolSearchCard ->
                            ToolCardConfig(
                                    label = customToolName.orEmpty(),
                                    icon = MaterialSymbols.Construction,
                                    onClick = onCustomToolSearchClick,
                            )
                    showTaskerIntentCard ->
                            ToolCardConfig(
                                    label = stringResource(
                                            R.string.tasker_intent_action,
                                            taskerIntentName.orEmpty(),
                                    ),
                                    appIconPackage = com.tk.quicksearch.tools.tasker.TaskerIntegration.PACKAGE_NAME,
                                    onClick = onTaskerIntentClick,
                            )
                    showWorldClockSearchCard ->
                            ToolCardConfig(
                                    label = stringResource(R.string.get_time),
                                    icon = MaterialSymbols.AccessTime,
                                    onClick = onWorldClockSearchClick,
                            )
                    else -> null
                }
            }
}
