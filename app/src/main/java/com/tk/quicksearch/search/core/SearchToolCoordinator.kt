package com.tk.quicksearch.search.core

import android.content.Context
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.tools.aiTools.ConfirmedDictionaryQuery
import com.tk.quicksearch.tools.aiTools.CurrencyConversionIntentParser
import com.tk.quicksearch.tools.aiTools.CurrencyConverterHandler
import com.tk.quicksearch.tools.aiTools.CurrencyConversionModelResult
import com.tk.quicksearch.tools.aiTools.DictionaryHandler
import com.tk.quicksearch.tools.aiTools.DictionaryIntentParser
import com.tk.quicksearch.tools.aiTools.WorldClockHandler
import com.tk.quicksearch.tools.aiTools.WorldClockIntentParser
import com.tk.quicksearch.tools.aiTools.ConfirmedWorldClockQuery
import com.tk.quicksearch.tools.aiTools.ConfirmedWeatherQuery
import com.tk.quicksearch.tools.aiTools.WeatherHandler
import com.tk.quicksearch.tools.aiTools.WeatherIntentParser
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import com.tk.quicksearch.tools.inlineSearch.detectInlineSearchTool
import com.tk.quicksearch.tools.placeFinder.PlaceFinderHandler
import com.tk.quicksearch.tools.placeFinder.PlaceFinderState
import com.tk.quicksearch.tools.placeFinder.PlaceFinderStatus
import com.tk.quicksearch.tools.speedTest.Ndt7SpeedTestClient
import com.tk.quicksearch.tools.speedTest.SpeedTestException
import com.tk.quicksearch.tools.speedTest.SpeedTestIntentParser
import com.tk.quicksearch.tools.speedTest.SpeedTestSetting
import com.tk.quicksearch.tools.speedTest.SpeedTestState
import com.tk.quicksearch.tools.speedTest.SpeedTestStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class ToolAliasState(
    val lockedToolMode: SearchToolType?,
    val lockedCurrencyConverterAlias: Boolean,
    val lockedWorldClockAlias: Boolean,
    val lockedDictionaryAlias: Boolean,
    val lockedWeatherAlias: Boolean,
    val lockedPlaceFinderAlias: Boolean,
    val lockedCustomToolId: String? = null,
)

/** How long typing must pause before the world clock card looks up the place. */
private const val WORLD_CLOCK_TYPING_PAUSE_MS = 500L

internal class SearchToolCoordinator(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val workerDispatcher: CoroutineDispatcher,
    private val userPreferences: UserAppPreferences,
    private val currencyConverterHandler: CurrencyConverterHandler,
    private val worldClockHandler: WorldClockHandler,
    private val dictionaryHandler: DictionaryHandler,
    private val weatherHandler: WeatherHandler,
    private val placeFinderHandler: () -> PlaceFinderHandler,
    private val speedTestClient: () -> Ndt7SpeedTestClient,
    private val toolAliasStateProvider: () -> ToolAliasState,
    private val hasApiKeyProvider: () -> Boolean,
    private val currentResultsProvider: () -> SearchResultsState,
    private val currentQueryProvider: () -> String,
    private val clearInformationCardsExcept: (SearchViewModel.ActiveInformationCard) -> Unit,
    private val updateResultsState: ((SearchResultsState) -> SearchResultsState) -> Unit,
    private val showToast: (Int) -> Unit,
    /** Puts text in the search bar, as if typed; results only draw for a non-blank query. */
    private val setQuery: (String) -> Unit,
) {
    private var currencyConversionJob: Job? = null
    private var currencyConversionQueryVersion: Long = 0L
    private var worldClockJob: Job? = null
    private var worldClockQueryVersion: Long = 0L
    private var dictionaryJob: Job? = null
    private var dictionaryQueryVersion: Long = 0L
    private var weatherJob: Job? = null
    private var weatherQueryVersion: Long = 0L
    private var speedTestJob: Job? = null

    @Volatile
    private var speedTestVersion: Long = 0L
    private var placeFinderJob: Job? = null

    @Volatile
    private var placeFinderVersion: Long = 0L

    fun cancelInactive(activeCard: SearchViewModel.ActiveInformationCard) {
        if (activeCard != SearchViewModel.ActiveInformationCard.CURRENCY_CONVERTER) {
            currencyConversionJob?.cancel()
        }
        if (activeCard != SearchViewModel.ActiveInformationCard.WORD_CLOCK) {
            worldClockJob?.cancel()
        }
        if (activeCard != SearchViewModel.ActiveInformationCard.DICTIONARY) {
            dictionaryJob?.cancel()
        }
        if (activeCard != SearchViewModel.ActiveInformationCard.WEATHER) {
            weatherJob?.cancel()
        }
        if (activeCard != SearchViewModel.ActiveInformationCard.SPEED_TEST) {
            speedTestVersion++
            speedTestJob?.cancel()
        }
        if (activeCard != SearchViewModel.ActiveInformationCard.PLACE_FINDER) {
            placeFinderVersion++
            placeFinderJob?.cancel()
        }
    }

    fun resolveToolState(
        trimmedQuery: String,
        detectedTarget: SearchTarget?,
        detectedAliasSearchSection: SearchSection?,
        skipLocalTools: Boolean,
    ): CalculatorState {
        if (skipLocalTools || toolAliasStateProvider().lockedCustomToolId != null) {
            return CalculatorState()
        }

        val toolAliasState = toolAliasStateProvider()
        toolAliasState.lockedToolMode?.let { tool ->
            return tool.evaluateInMode(trimmedQuery)
        }

        if (detectedTarget != null || detectedAliasSearchSection != null) {
            return CalculatorState()
        }

        return detectInlineSearchTool(trimmedQuery, userPreferences::isBooleanSettingEnabled)
            ?: CalculatorState()
    }

    fun scheduleCurrencyConversion(trimmedQuery: String, showingTool: Boolean) {
        currencyConversionJob?.cancel()
        val aliasState = toolAliasStateProvider()
        val lockedCurrencyConverterAlias = aliasState.lockedCurrencyConverterAlias
        if (!userPreferences.isCurrencyConverterEnabled() && !lockedCurrencyConverterAlias) {
            updateResultsState { s ->
                if (s.currencyConverterState.status == CurrencyConverterStatus.Idle) {
                    s
                } else {
                    s.copy(currencyConverterState = CurrencyConverterState())
                }
            }
            return
        }
        if (showingTool || trimmedQuery.isBlank()) {
            updateResultsState { s ->
                if (s.currencyConverterState.status == CurrencyConverterStatus.Idle) {
                    s
                } else {
                    s.copy(currencyConverterState = CurrencyConverterState())
                }
            }
            return
        }
        val matchesCandidate =
            if (lockedCurrencyConverterAlias) {
                trimmedQuery.isNotBlank()
            } else {
                CurrencyConversionIntentParser.isCandidate(trimmedQuery)
            }
        if (!matchesCandidate) {
            updateResultsState { s ->
                if (s.currencyConverterState.status == CurrencyConverterStatus.Idle) {
                    s
                } else {
                    s.copy(currencyConverterState = CurrencyConverterState())
                }
            }
            return
        }
        if (currentResultsProvider().currencyConverterState.status == CurrencyConverterStatus.Idle) {
            showCachedCurrencyConversion(trimmedQuery)
        }
    }

    /**
     * The conversion for [trimmedQuery] from rates already in memory, or null. The query coordinator
     * publishes it in the same state update as the new query: a separate later update leaves one
     * frame with the query but no result, which reserves the "Get Currency Value" slot and makes
     * the search bar jump.
     */
    fun cachedCurrencyConversionState(trimmedQuery: String, showingTool: Boolean): CurrencyConverterState? {
        if (showingTool || trimmedQuery.isBlank()) return null
        val lockedAlias = toolAliasStateProvider().lockedCurrencyConverterAlias
        if (!userPreferences.isCurrencyConverterEnabled() && !lockedAlias) return null
        if (!lockedAlias && !CurrencyConversionIntentParser.isCandidate(trimmedQuery)) return null
        val confirmed = CurrencyConversionIntentParser.parseConfirmed(trimmedQuery) ?: return null
        return currencyConverterHandler.convertWithFreshMemoryRates(confirmed)?.toSuccessState(trimmedQuery)
    }

    /** Shows the answer without the "Get Currency Value" tap when fresh rates are stored on disk. */
    private fun showCachedCurrencyConversion(trimmedQuery: String) {
        val confirmed = CurrencyConversionIntentParser.parseConfirmed(trimmedQuery) ?: return
        val version = ++currencyConversionQueryVersion
        currencyConversionJob =
            scope.launch(workerDispatcher) {
                val cached = currencyConverterHandler.convertWithFreshCachedRates(confirmed) ?: return@launch
                if (version != currencyConversionQueryVersion) return@launch
                if (currentQueryProvider().trim() != trimmedQuery) return@launch
                updateResultsState { s ->
                    if (s.currencyConverterState.status != CurrencyConverterStatus.Idle) {
                        s
                    } else {
                        s.copy(currencyConverterState = cached.toSuccessState(trimmedQuery))
                    }
                }
            }
    }

    fun executeCurrencyConversion() {
        val trimmedQuery = currentQueryProvider().trim()
        if (trimmedQuery.isBlank()) return

        val aliasState = toolAliasStateProvider()
        if (!userPreferences.isCurrencyConverterEnabled() && !aliasState.lockedCurrencyConverterAlias) {
            return
        }

        val confirmed = CurrencyConversionIntentParser.parseConfirmed(trimmedQuery)
        if (confirmed == null) {
            updateResultsState { s -> s.copy(currencyConverterState = CurrencyConverterState()) }
            showToast(R.string.currency_converter_invalid_input)
            return
        }

        clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.CURRENCY_CONVERTER)
        val version = ++currencyConversionQueryVersion
        currencyConversionJob?.cancel()
        currencyConversionJob =
            scope.launch(workerDispatcher) {
                updateResultsState { s ->
                    s.copy(
                        currencyConverterState =
                            CurrencyConverterState(
                                status = CurrencyConverterStatus.Loading,
                                activeQuery = trimmedQuery,
                            ),
                    )
                }
                val apiResult = currencyConverterHandler.convert(confirmed)
                if (version != currencyConversionQueryVersion) return@launch
                if (currentQueryProvider().trim() != trimmedQuery) return@launch
                apiResult.fold(
                    onSuccess = { parsed ->
                        updateResultsState { s ->
                            s.copy(currencyConverterState = parsed.toSuccessState(trimmedQuery))
                        }
                    },
                    onFailure = { e ->
                        val msg = e.message ?: appContext.getString(R.string.quick_answer_error_generic)
                        updateResultsState { s ->
                            s.copy(
                                currencyConverterState =
                                    CurrencyConverterState(
                                        status = CurrencyConverterStatus.Error,
                                        errorMessage = msg,
                                        activeQuery = trimmedQuery,
                                    ),
                            )
                        }
                    },
                )
            }
    }

    /**
     * Shows the world clock card by itself once typing pauses. The lookup runs on the device, so
     * it needs no tap, but waits so the card doesn't jump between places on every keystroke.
     */
    fun scheduleWorldClock(trimmedQuery: String, showingTool: Boolean) {
        worldClockJob?.cancel()
        val aliasState = toolAliasStateProvider()
        val lockedWorldClockAlias = aliasState.lockedWorldClockAlias
        val canUseWorldClock = userPreferences.isWorldClockEnabled() || lockedWorldClockAlias
        val isCandidate =
            trimmedQuery.isNotBlank() &&
                (lockedWorldClockAlias || WorldClockIntentParser.parseConfirmed(trimmedQuery) != null)
        if (!canUseWorldClock || showingTool || !isCandidate) {
            updateResultsState { s ->
                if (s.worldClockState.status == WorldClockStatus.Idle) {
                    s
                } else {
                    s.copy(worldClockState = WorldClockState())
                }
            }
            return
        }
        if (currentResultsProvider().worldClockState.activeQuery == trimmedQuery) return
        worldClockJob =
            scope.launch {
                // Loads the places while typing pauses, so Enter can tell an unknown place at once.
                launch(workerDispatcher) { worldClockHandler.preload() }
                delay(WORLD_CLOCK_TYPING_PAUSE_MS)
                // Cleared first so the lookup doesn't cancel the job it runs in.
                worldClockJob = null
                executeWorldClockLookup()
            }
    }

    /**
     * Enter on a world clock query: shows its card now and returns true, or returns false when it
     * names no known place, so the query is handled like any other.
     */
    fun submitWorldClockQuery(): Boolean {
        val trimmedQuery = currentQueryProvider().trim()
        val worldClockState = currentResultsProvider().worldClockState
        if (worldClockState.activeQuery == trimmedQuery) {
            return worldClockState.status != WorldClockStatus.Idle
        }
        val confirmed = confirmedWorldClockQuery(trimmedQuery) ?: return false
        // "<place> time" is often no place at all ("screen time"), so it claims Enter only once
        // the place is known; otherwise the query is searched as usual.
        if (confirmed.exactPlaceOnly) {
            if (!worldClockHandler.isKnownPlace(confirmed)) return false
        } else if (worldClockHandler.isUnknownPlace(confirmed)) {
            return false
        }
        executeWorldClockLookup()
        return true
    }

    private fun confirmedWorldClockQuery(trimmedQuery: String): ConfirmedWorldClockQuery? =
        if (toolAliasStateProvider().lockedWorldClockAlias) {
            WorldClockIntentParser.parseAliasConfirmed(trimmedQuery)
        } else {
            WorldClockIntentParser.parseConfirmed(trimmedQuery)
        }

    fun executeWorldClockLookup() {
        val trimmedQuery = currentQueryProvider().trim()
        if (trimmedQuery.isBlank()) return

        val aliasState = toolAliasStateProvider()
        if (!userPreferences.isWorldClockEnabled() && !aliasState.lockedWorldClockAlias) return

        val confirmed =
            confirmedWorldClockQuery(trimmedQuery)
                ?: run {
                    updateResultsState { s -> s.copy(worldClockState = WorldClockState()) }
                    return
                }

        clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.WORD_CLOCK)
        val version = ++worldClockQueryVersion
        worldClockJob?.cancel()
        worldClockJob =
            scope.launch(workerDispatcher) {
                // No loading state: the lookup is local, so a spinner would only flash.
                val place = worldClockHandler.resolve(confirmed)
                if (version != worldClockQueryVersion) return@launch
                if (currentQueryProvider().trim() != trimmedQuery) return@launch
                // An unknown place shows no card or error. Its query stays recorded, with no
                // status, so the search screen treats it as an ordinary query.
                val worldClockState =
                    if (place != null) {
                        WorldClockState(
                            status = WorldClockStatus.Success,
                            zoneId = place.zoneId,
                            placeText = place.placeText,
                            timeZoneText = place.timeZoneText,
                            activeQuery = trimmedQuery,
                        )
                    } else {
                        WorldClockState(activeQuery = trimmedQuery)
                    }
                updateResultsState { s -> s.copy(worldClockState = worldClockState) }
            }
    }

    fun scheduleDictionaryLookup(trimmedQuery: String, showingTool: Boolean) {
        dictionaryJob?.cancel()
        if (currentResultsProvider().dictionaryState.status == DictionaryStatus.Idle) return
        val aliasState = toolAliasStateProvider()
        val lockedDictionaryAlias = aliasState.lockedDictionaryAlias

        if (!userPreferences.isDictionaryEnabled() && !lockedDictionaryAlias) {
            updateResultsState { s ->
                if (s.dictionaryState.status == DictionaryStatus.Idle) {
                    s
                } else {
                    s.copy(dictionaryState = DictionaryState())
                }
            }
            return
        }
        if (showingTool || trimmedQuery.isBlank()) {
            updateResultsState { s ->
                if (s.dictionaryState.status == DictionaryStatus.Idle) {
                    s
                } else {
                    s.copy(dictionaryState = DictionaryState())
                }
            }
            return
        }
        val matchesCandidate =
            if (lockedDictionaryAlias) {
                trimmedQuery.isNotBlank()
            } else {
                DictionaryIntentParser.isCandidate(trimmedQuery)
            }
        if (!matchesCandidate) {
            updateResultsState { s ->
                if (s.dictionaryState.status == DictionaryStatus.Idle) {
                    s
                } else {
                    s.copy(dictionaryState = DictionaryState())
                }
            }
            return
        }
    }

    fun executeDictionaryLookup() {
        val trimmedQuery = currentQueryProvider().trim()
        if (trimmedQuery.isBlank()) return

        val aliasState = toolAliasStateProvider()
        if (!userPreferences.isDictionaryEnabled() && !aliasState.lockedDictionaryAlias) {
            return
        }

        val confirmed =
            if (aliasState.lockedDictionaryAlias) {
                ConfirmedDictionaryQuery(
                    term = trimmedQuery,
                    originalQuery = trimmedQuery,
                )
            } else {
                DictionaryIntentParser.parseConfirmed(trimmedQuery)
            }
                ?: run {
                    updateResultsState { s -> s.copy(dictionaryState = DictionaryState()) }
                    return
                }

        clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.DICTIONARY)
        val version = ++dictionaryQueryVersion
        dictionaryJob?.cancel()
        dictionaryJob =
            scope.launch(workerDispatcher) {
                updateResultsState { s ->
                    s.copy(
                        dictionaryState =
                            DictionaryState(
                                status = DictionaryStatus.Loading,
                                activeQuery = trimmedQuery,
                            ),
                    )
                }
                val apiResult = dictionaryHandler.define(confirmed)
                if (version != dictionaryQueryVersion) return@launch
                if (currentQueryProvider().trim() != trimmedQuery) return@launch
                apiResult.fold(
                    onSuccess = { parsed ->
                        updateResultsState { s ->
                            s.copy(
                                dictionaryState =
                                    DictionaryState(
                                        status = DictionaryStatus.Success,
                                        word = parsed.word,
                                        senses = parsed.senses,
                                        activeQuery = trimmedQuery,
                                    ),
                            )
                        }
                    },
                    onFailure = { e ->
                        val msg = e.message ?: appContext.getString(R.string.quick_answer_error_generic)
                        updateResultsState { s ->
                            s.copy(
                                dictionaryState =
                                    DictionaryState(
                                        status = DictionaryStatus.Error,
                                        errorMessage = msg,
                                        activeQuery = trimmedQuery,
                                    ),
                            )
                        }
                    },
                )
            }
    }

    fun scheduleWeatherLookup(trimmedQuery: String, showingTool: Boolean) {
        weatherJob?.cancel()
        if (currentResultsProvider().weatherState.status == WeatherStatus.Idle) return
        val aliasState = toolAliasStateProvider()
        val canUseWeather =
            userPreferences.isWeatherEnabled() || aliasState.lockedWeatherAlias
        val isCandidate =
            aliasState.lockedWeatherAlias || WeatherIntentParser.isCandidate(trimmedQuery)
        // A card for an earlier query is stale once the text changes ("weather" -> "weather in
        // Herndon"), so it gives way to the "Get weather for …" button.
        val isStale = currentResultsProvider().weatherState.activeQuery != trimmedQuery
        if (!canUseWeather || showingTool || !isCandidate || isStale) {
            updateResultsState { state ->
                if (state.weatherState.status == WeatherStatus.Idle) state
                else state.copy(weatherState = WeatherState())
            }
        }
    }

    /**
     * Entering the weather alias with nothing after it shows the home location's weather right
     * away. The location goes into the search bar, as the "Weather in …" button did, because
     * results only draw for a non-blank query. Deferred so it doesn't re-enter the query change
     * that locked the alias.
     */
    fun runHomeWeatherForBlankAlias() {
        if (!isBlankWeatherAlias() || userPreferences.getWeatherLocation().isBlank()) return
        scope.launch(Dispatchers.Main) {
            if (!isBlankWeatherAlias()) return@launch
            val home = userPreferences.getWeatherLocationLabel().takeIf { it.isNotBlank() } ?: return@launch
            setQuery(home)
            executeWeatherLookup()
        }
    }

    private fun isBlankWeatherAlias(): Boolean =
        toolAliasStateProvider().lockedWeatherAlias && currentQueryProvider().isBlank()

    fun executeWeatherLookup() {
        val trimmedQuery = currentQueryProvider().trim()
        val aliasState = toolAliasStateProvider()
        if (!userPreferences.isWeatherEnabled() && !aliasState.lockedWeatherAlias) return
        val confirmed =
            if (aliasState.lockedWeatherAlias) {
                ConfirmedWeatherQuery(
                    requestedLocation = trimmedQuery.takeIf { it.isNotBlank() },
                    originalQuery = trimmedQuery,
                )
            } else {
                WeatherIntentParser.parseConfirmed(trimmedQuery)
            } ?: run {
                updateResultsState { it.copy(weatherState = WeatherState()) }
                return
            }

        clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.WEATHER)
        val version = ++weatherQueryVersion
        weatherJob?.cancel()
        // Set before launching so the "Get weather" button never shows between the tap and the card.
        updateResultsState { state ->
            state.copy(weatherState = WeatherState(status = WeatherStatus.Loading, activeQuery = trimmedQuery))
        }
        weatherJob =
            scope.launch(workerDispatcher) {
                val apiResult = weatherHandler.getWeather(confirmed)
                if (version != weatherQueryVersion) return@launch
                if (currentQueryProvider().trim() != trimmedQuery) return@launch
                apiResult.fold(
                    onSuccess = { report ->
                        updateResultsState { state ->
                            state.copy(
                                weatherState = WeatherState(
                                    status = WeatherStatus.Success,
                                    report = report,
                                    activeQuery = trimmedQuery,
                                ),
                            )
                        }
                    },
                    onFailure = { error ->
                        updateResultsState { state ->
                            state.copy(
                                weatherState = WeatherState(
                                    status = WeatherStatus.Error,
                                    errorMessage = error.message
                                        ?: appContext.getString(R.string.quick_answer_error_generic),
                                    activeQuery = trimmedQuery,
                                ),
                            )
                        }
                    },
                )
            }
    }

    /** Starts a speed test, or first asks to agree to what M-Lab publishes about it. */
    fun executeSpeedTest() {
        if (!BuildConfig.INTERNET_SPEED_TEST) return
        val trimmedQuery = currentQueryProvider().trim()
        if (!userPreferences.isBooleanSettingEnabled(SpeedTestSetting)) return
        if (!SpeedTestIntentParser.matches(trimmedQuery)) return

        clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.SPEED_TEST)
        speedTestJob?.cancel()
        val version = ++speedTestVersion
        val hasConsent = userPreferences.hasSpeedTestConsent()
        val running = SpeedTestState(status = SpeedTestStatus.Running, activeQuery = trimmedQuery)
        updateResultsState { state ->
            state.copy(speedTestState = if (hasConsent) running else running.copy(status = SpeedTestStatus.NeedsConsent))
        }
        if (!hasConsent) return

        // A cancelled test can still report once more; its version no longer matches by then.
        fun update(speedTestState: SpeedTestState) =
            updateResultsState { if (version == speedTestVersion) it.copy(speedTestState = speedTestState) else it }
        speedTestJob =
            scope.launch(workerDispatcher) {
                try {
                    val result =
                        speedTestClient().run { progress ->
                            update(running.copy(phase = progress.phase, progress = progress.fraction, measurement = progress.measurement))
                        }
                    update(running.copy(status = SpeedTestStatus.Success, measurement = result))
                } catch (e: SpeedTestException) {
                    update(running.copy(status = SpeedTestStatus.Error, error = e.error))
                }
            }
    }

    fun acceptSpeedTestConsent() {
        if (!BuildConfig.INTERNET_SPEED_TEST) return
        userPreferences.setSpeedTestConsent()
        executeSpeedTest()
    }

    fun clearStaleSpeedTest(trimmedQuery: String) {
        if (currentResultsProvider().speedTestState.activeQuery != trimmedQuery) clearSpeedTest()
    }

    fun clearSpeedTest() {
        if (currentResultsProvider().speedTestState.status == SpeedTestStatus.Idle) return
        speedTestVersion++
        speedTestJob?.cancel()
        updateResultsState { it.copy(speedTestState = SpeedTestState()) }
    }

    /** Looks up the typed place. Runs only from its alias: on submit, or at once when the alias follows the query. */
    fun executePlaceFinder(requiresAlias: Boolean = true) {
        val trimmedQuery = currentQueryProvider().trim()
        if (trimmedQuery.isBlank() || (requiresAlias && !toolAliasStateProvider().lockedPlaceFinderAlias)) return

        clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.PLACE_FINDER)
        placeFinderJob?.cancel()
        val version = ++placeFinderVersion
        val loading = PlaceFinderState(status = PlaceFinderStatus.Loading, activeQuery = trimmedQuery)
        // Set before launching so the "Find place" button never shows between the tap and the card.
        updateResultsState { it.copy(placeFinderState = loading) }
        placeFinderJob =
            scope.launch(workerDispatcher) {
                val finished =
                    placeFinderHandler().find(trimmedQuery).fold(
                        onSuccess = { loading.copy(status = PlaceFinderStatus.Success, place = it) },
                        onFailure = { error ->
                            loading.copy(
                                status = PlaceFinderStatus.Error,
                                errorMessage = error.message ?: appContext.getString(R.string.quick_answer_error_generic),
                            )
                        },
                    )
                updateResultsState { if (version == placeFinderVersion) it.copy(placeFinderState = finished) else it }
            }
    }

    fun clearStalePlaceFinder(trimmedQuery: String) {
        if (!toolAliasStateProvider().lockedPlaceFinderAlias ||
            currentResultsProvider().placeFinderState.activeQuery != trimmedQuery
        ) {
            clearPlaceFinder()
        }
    }

    fun clearPlaceFinder() {
        if (currentResultsProvider().placeFinderState.status == PlaceFinderStatus.Idle) return
        placeFinderVersion++
        placeFinderJob?.cancel()
        updateResultsState { it.copy(placeFinderState = PlaceFinderState()) }
    }
}

private fun CurrencyConversionModelResult.toSuccessState(activeQuery: String): CurrencyConverterState =
    CurrencyConverterState(
        status = CurrencyConverterStatus.Success,
        convertedAmount = convertedAmount,
        targetCurrencyCode = targetCurrencyCode,
        targetCurrencyName = targetCurrencyName,
        sourceAmount = sourceAmount,
        sourceCurrencyCode = sourceCurrencyCode,
        ratesFetchedAtMillis = ratesFetchedAtMillis,
        activeQuery = activeQuery,
    )
