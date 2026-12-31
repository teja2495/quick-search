package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.core.CurrencyConverterStatus
import com.tk.quicksearch.search.core.DictionaryStatus
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.WeatherStatus
import com.tk.quicksearch.search.core.WorldClockStatus
import com.tk.quicksearch.tools.extensions.ExtensionStatus
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.placeFinder.PlaceFinderStatus
import com.tk.quicksearch.tools.speedTest.SpeedTestStatus

/** How far a tool has come with the spoken query. */
internal enum class VoiceProgress { WAITING, LOADING, SUCCEEDED, FAILED }

internal fun SearchUiState.toolProgress(
    tool: VoiceTool,
    query: String,
    isMissingLocation: (SearchUiState) -> Boolean = { false },
): VoiceProgress =
    when (tool) {
        VoiceTool.WEATHER ->
            progress(
                activeQuery = weatherState.activeQuery,
                query = query,
                isLoading = weatherState.status == WeatherStatus.Loading,
                // Its card says how to set a location, which helps more than any other answer.
                isSuccess = weatherState.status == WeatherStatus.Success || isMissingLocation(this),
                isFailure = weatherState.status == WeatherStatus.Error,
            )
        VoiceTool.WORLD_CLOCK ->
            progress(
                activeQuery = worldClockState.activeQuery,
                query = query,
                isLoading = worldClockState.status == WorldClockStatus.Loading,
                isSuccess = worldClockState.status == WorldClockStatus.Success,
                // An unknown place keeps its query without a status.
                isFailure = true,
            )
        VoiceTool.CURRENCY ->
            progress(
                activeQuery = currencyConverterState.activeQuery,
                query = query,
                isLoading = currencyConverterState.status == CurrencyConverterStatus.Loading,
                isSuccess = currencyConverterState.status == CurrencyConverterStatus.Success,
                isFailure = currencyConverterState.status == CurrencyConverterStatus.Error,
            )
        VoiceTool.DICTIONARY ->
            progress(
                activeQuery = dictionaryState.activeQuery,
                query = query,
                isLoading = dictionaryState.status == DictionaryStatus.Loading,
                isSuccess = dictionaryState.status == DictionaryStatus.Success,
                isFailure = dictionaryState.status == DictionaryStatus.Error,
            )
        VoiceTool.PLACE_FINDER ->
            progress(
                activeQuery = placeFinderState.activeQuery,
                query = query,
                isLoading = placeFinderState.status == PlaceFinderStatus.Loading,
                isSuccess = placeFinderState.status == PlaceFinderStatus.Success,
                isFailure = placeFinderState.status == PlaceFinderStatus.Error,
            )
        VoiceTool.SPEED_TEST ->
            if (speedTestState.status == SpeedTestStatus.Idle) VoiceProgress.WAITING else VoiceProgress.SUCCEEDED
        VoiceTool.INLINE, VoiceTool.NOTIFICATION_SUMMARY -> VoiceProgress.SUCCEEDED
    }

internal fun SearchUiState.extensionProgress(type: ExtensionType, query: String): VoiceProgress =
    progress(
        activeQuery = extensionState.activeQuery.takeIf { extensionState.type == type },
        query = query,
        isLoading = extensionState.status == ExtensionStatus.Loading,
        isSuccess = extensionState.status == ExtensionStatus.Success,
        isFailure = extensionState.status == ExtensionStatus.Empty || extensionState.status == ExtensionStatus.Error,
    )

private fun progress(
    activeQuery: String?,
    query: String,
    isLoading: Boolean,
    isSuccess: Boolean,
    isFailure: Boolean,
): VoiceProgress =
    when {
        activeQuery?.trim() != query.trim() -> VoiceProgress.WAITING
        isLoading -> VoiceProgress.LOADING
        isSuccess -> VoiceProgress.SUCCEEDED
        isFailure -> VoiceProgress.FAILED
        else -> VoiceProgress.WAITING
    }
