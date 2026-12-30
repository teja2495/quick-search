package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.tools.tasker.TaskerIntentTool

internal data class ToolCardConfig(
        val label: String,
        val icon: ImageVector? = null,
        val appIconPackage: String? = null,
        val onClick: () -> Unit,
)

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
    showSpeedTestCard: Boolean,
    onSpeedTestClick: () -> Unit,
    /** Null unless the query asks for a notification summary. */
    onNotificationSummaryClick: (() -> Unit)?,
    showPlaceFinderSearchCard: Boolean,
    onPlaceFinderClick: () -> Unit,
    showCustomToolSearchCard: Boolean,
    customToolName: String?,
    onCustomToolSearchClick: () -> Unit,
    showTaskerIntentCard: Boolean,
    taskerIntent: TaskerIntentTool?,
    onTaskerIntentClick: () -> Unit,
): ToolCardConfig? {
    return if (isSearchHistoryExpanded) {
                null
            } else {
                when {
                    showAiFollowUpAction ->
                            ToolCardConfig(
                                    label = stringResource(R.string.quick_answer_ask_follow_up),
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
                    showSpeedTestCard ->
                            ToolCardConfig(
                                    label = stringResource(R.string.check_internet_speed),
                                    icon = MaterialSymbols.Speed,
                                    onClick = onSpeedTestClick,
                            )
                    onNotificationSummaryClick != null ->
                            ToolCardConfig(
                                    label = stringResource(R.string.notification_summary_action),
                                    icon = MaterialSymbols.Notifications,
                                    onClick = onNotificationSummaryClick,
                            )
                    showPlaceFinderSearchCard ->
                            ToolCardConfig(
                                    label = stringResource(R.string.place_finder_find),
                                    icon = MaterialSymbols.LocationOn,
                                    onClick = onPlaceFinderClick,
                            )
                    showCustomToolSearchCard ->
                            ToolCardConfig(
                                    label = customToolName.orEmpty(),
                                    icon = MaterialSymbols.Construction,
                                    onClick = onCustomToolSearchClick,
                            )
                    showTaskerIntentCard && taskerIntent != null ->
                            ToolCardConfig(
                                    label = stringResource(
                                            R.string.tasker_intent_action,
                                            stringResource(taskerIntent.app.nameRes),
                                            taskerIntent.name,
                                    ),
                                    appIconPackage = taskerIntent.app.packageName,
                                    onClick = onTaskerIntentClick,
                            )
                    else -> null
                }
            }
}
