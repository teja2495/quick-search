package com.tk.quicksearch.search.core

import com.tk.quicksearch.tools.extensions.ExtensionState
import com.tk.quicksearch.tools.placeFinder.PlaceFinderState
import com.tk.quicksearch.tools.speedTest.SpeedTestState
import java.util.concurrent.atomic.AtomicBoolean
import com.tk.quicksearch.search.searchHistory.RecentSearchEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SearchViewModelSpecialFlowsDelegate(
    private val scope: CoroutineScope,
    private val userPreferences: com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences,
    private val clearQuickAnswerState: () -> Unit,
    private val cancelInactiveTools: (SearchViewModel.ActiveInformationCard) -> Unit,
    private val shouldRecordPendingQuickAnswerQueryInHistory: () -> Boolean,
    private val setShouldRecordPendingQuickAnswerQueryInHistory: (Boolean) -> Unit,
    private val updateResultsState: ((SearchResultsState) -> SearchResultsState) -> Unit,
    private val updateConfigState: ((SearchUiConfigState) -> SearchUiConfigState) -> Unit,
    private val updateFeatureState: ((SearchFeatureState) -> SearchFeatureState) -> Unit,
    private val resultsStateProvider: () -> SearchResultsState,
) {
    private var lastAiHistoryWrite: Job? = null
    private val quickAnswerListenerStarted = AtomicBoolean(false)

    fun clearInformationCardsExcept(activeCard: SearchViewModel.ActiveInformationCard) {
        cancelInactiveTools(activeCard)
        if (
            activeCard != SearchViewModel.ActiveInformationCard.QUICK_ANSWER &&
                resultsStateProvider().QuickAnswerState.status != QuickAnswerStatus.Idle
        ) {
            clearQuickAnswerState()
        }

        updateResultsState { state ->
            state.copy(
                QuickAnswerState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.QUICK_ANSWER) {
                        state.QuickAnswerState
                    } else {
                        QuickAnswerState()
                    },
                calculatorState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.CALCULATOR) {
                        state.calculatorState
                    } else {
                        CalculatorState()
                    },
                currencyConverterState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.CURRENCY_CONVERTER) {
                        state.currencyConverterState
                    } else {
                        CurrencyConverterState()
                    },
                worldClockState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.WORD_CLOCK) {
                        state.worldClockState
                    } else {
                        WorldClockState()
                    },
                dictionaryState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.DICTIONARY) {
                        state.dictionaryState
                    } else {
                        DictionaryState()
                    },
                weatherState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.WEATHER) {
                        state.weatherState
                    } else {
                        WeatherState()
                    },
                speedTestState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.SPEED_TEST) {
                        state.speedTestState
                    } else {
                        SpeedTestState()
                    },
                placeFinderState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.PLACE_FINDER) {
                        state.placeFinderState
                    } else {
                        PlaceFinderState()
                    },
                extensionState =
                    if (activeCard == SearchViewModel.ActiveInformationCard.EXTENSION) {
                        state.extensionState
                    } else {
                        ExtensionState()
                    },
            )
        }
    }

    fun setupQuickAnswerStateListener(quickAnswerStateFlow: Flow<QuickAnswerState>) {
        if (!quickAnswerListenerStarted.compareAndSet(false, true)) return
        scope.launch {
            quickAnswerStateFlow.collect { aiState ->
                if (aiState.status == QuickAnswerStatus.Loading && !aiState.isFollowUp) {
                    val activeQuery = aiState.activeQuery?.trim().orEmpty()
                    if (shouldRecordPendingQuickAnswerQueryInHistory() && activeQuery.isNotEmpty()) {
                        recordQuickAnswerHistory(RecentSearchEntry.Query(activeQuery))
                    }
                    setShouldRecordPendingQuickAnswerQueryInHistory(true)
                }
                // A summary holds other people's messages, so only its query is kept.
                if (aiState.status == QuickAnswerStatus.Success && !aiState.isFollowUp && !aiState.isNotificationSummary) {
                    val activeQuery = aiState.activeQuery?.trim().orEmpty()
                    val answer = aiState.answer?.trim().orEmpty()
                    if (activeQuery.isNotEmpty() && answer.isNotEmpty()) {
                        recordQuickAnswerHistory(
                            RecentSearchEntry.Query(
                                query = activeQuery,
                                aiAnswer = answer,
                                aiUsedModelId = aiState.usedModelId,
                                aiLlmProviderId = aiState.llmProviderId,
                            ),
                        )
                    }
                }
                if (aiState.status != QuickAnswerStatus.Idle) {
                    clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.QUICK_ANSWER)
                }
                updateResultsState { it.copy(QuickAnswerState = aiState) }
            }
        }
    }

    /**
     * Writes Quick Answer history off the main thread. Each write waits for the previous one so the
     * answer snapshot always lands after the pending query entry, and finishes even if the
     * surface closes. Only called from the main-thread collector, so [lastAiHistoryWrite] needs
     * no lock.
     */
    @OptIn(DelicateCoroutinesApi::class)
    private fun recordQuickAnswerHistory(entry: RecentSearchEntry) {
        val previous = lastAiHistoryWrite
        lastAiHistoryWrite =
            scope.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
                withContext(NonCancellable) {
                    previous?.join()
                    userPreferences.addRecentItem(entry)
                }
            }
    }

    fun shouldShowSearchBarWelcome(): Boolean {
        if (userPreferences.consumeForceSearchBarWelcomeOnNextOpen()) {
            userPreferences.setHasSeenSearchBarWelcome(true)
            return true
        }

        val hasSeen = userPreferences.hasSeenSearchBarWelcome()
        if (!hasSeen) {
            userPreferences.setHasSeenSearchBarWelcome(true)
            return true
        }
        return false
    }

    fun requestSearchBarWelcomeAnimationFromOnboarding() {
        scope.launch(Dispatchers.IO) {
            userPreferences.setForceSearchBarWelcomeOnNextOpen(true)
            userPreferences.setHasSeenSearchBarWelcome(true)
        }
        updateConfigState { it.copy(showSearchBarWelcomeAnimation = true) }
    }

    fun onSearchBarWelcomeAnimationCompleted() {
        scope.launch(Dispatchers.IO) {
            userPreferences.setForceSearchBarWelcomeOnNextOpen(false)
        }
        updateConfigState { it.copy(showSearchBarWelcomeAnimation = false) }
    }

}
