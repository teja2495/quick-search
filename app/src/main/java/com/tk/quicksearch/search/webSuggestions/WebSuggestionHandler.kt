package com.tk.quicksearch.search.webSuggestions

import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tk.quicksearch.searchEngines.SecondaryWebSuggestionController

class WebSuggestionHandler(
    private val scope: CoroutineScope,
    private val userPreferences: UserAppPreferences,
    private val uiStateUpdater: ((SearchUiState) -> SearchUiState) -> Unit,
) : SecondaryWebSuggestionController {
    private val webSuggestionsCount: Int
        get() = userPreferences.getWebSuggestionsCount()
    private var webSuggestionsJob: Job? = null
    override val isEnabled: Boolean
        get() = userPreferences.areWebSuggestionsEnabled()

    fun reloadFromPreferences(): Boolean = isEnabled.also { if (!it) cancelSuggestions() }

    fun setEnabled(enabled: Boolean) {
        // SharedPreferences.apply publishes the choice immediately and writes to disk asynchronously.
        userPreferences.setWebSuggestionsEnabled(enabled)
        if (!enabled) webSuggestionsJob?.cancel()
        uiStateUpdater { state ->
            if (enabled) state.copy(webSuggestionsEnabled = true)
            else state.copy(webSuggestionsEnabled = false, webSuggestions = emptyList(), webSuggestionsLoading = false)
        }
    }

    override fun fetchWebSuggestions(
        query: String,
        currentQueryVersion: Long,
        activeQueryVersionProvider: () -> Long,
        activeQueryProvider: () -> String,
    ) {
        val trimmedQuery = query.trim()
        if (!isEnabled) {
            uiStateUpdater { it.copy(webSuggestionsLoading = false) }
            return
        }

        webSuggestionsJob?.cancel()
        // No UI reads webSuggestionsLoading, so flagging it true here would only cost a full
        // search-screen recomposition per keystroke.

        webSuggestionsJob =
            scope.launch(Dispatchers.IO) {
                try {
                    // Check if query version still matches (outer debounce already
                    // handles rapid typing, so no additional delay is needed here)
                    val activeVersion = activeQueryVersionProvider()
                    val activeQuery = activeQueryProvider().trim()
                    val versionMatches = activeVersion == currentQueryVersion
                    val queryMatches = activeQuery == trimmedQuery

                    if (!isEnabled || !versionMatches || !queryMatches) {
                        return@launch
                    }

                    val suggestions = WebSuggestionsUtils.getSuggestions(trimmedQuery)
                    ensureActive()

                    withContext(Dispatchers.Main) {
                        // Only update if query hasn't changed
                        val finalActiveVersion = activeQueryVersionProvider()
                        val finalActiveQuery = activeQueryProvider().trim()
                        val finalVersionMatches = finalActiveVersion == currentQueryVersion
                        val finalQueryMatches = finalActiveQuery == trimmedQuery

                        if (isEnabled && finalVersionMatches && finalQueryMatches) {
                            val suggestionsToShow = suggestions.take(webSuggestionsCount)

                            uiStateUpdater { state ->
                                state.copy(
                                    webSuggestions = suggestionsToShow,
                                    webSuggestionsLoading = false,
                                )
                            }
                        }
                    }
                } catch (_: kotlinx.coroutines.CancellationException) {
                    // Cancellation means a newer query is in-flight.
                } catch (e: Exception) {
                    // Silently fail - don't show suggestions on error
                    withContext(Dispatchers.Main) {
                        val finalActiveVersion = activeQueryVersionProvider()
                        val finalActiveQuery = activeQueryProvider().trim()
                        if (finalActiveVersion == currentQueryVersion && finalActiveQuery == trimmedQuery) {
                            uiStateUpdater { state ->
                                state.copy(
                                    webSuggestions = emptyList(),
                                    webSuggestionsLoading = false,
                                )
                            }
                        }
                    }
                }
            }
    }

    override fun cancelSuggestions() {
        webSuggestionsJob?.cancel()
        uiStateUpdater { it.copy(webSuggestionsLoading = false) }
    }
}
