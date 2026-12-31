package com.tk.quicksearch.search.core

import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.currentCoroutineContext
import android.os.SystemClock
import com.tk.quicksearch.search.apps.AppSearchPerformanceLogger
import com.tk.quicksearch.search.files.FileExtensionQuery
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.searchEngines.AliasHandler
import com.tk.quicksearch.searchEngines.AliasTarget
import com.tk.quicksearch.tools.extensions.ExtensionSearchCoordinator
import com.tk.quicksearch.tools.notificationSummary.NotificationSummaryIntentParser
import com.tk.quicksearch.tools.quickAnswer.QuickSearchHelp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

internal class SearchQueryCoordinator(
    private val scope: CoroutineScope,
    private val workerDispatcher: CoroutineDispatcher,
    private val handlers: SearchHandlerContainer,
    private val toolCoordinator: SearchToolCoordinator,
    private val extensionCoordinator: ExtensionSearchCoordinator,
    private val userPreferences: com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences,
    private val appSearchDebounceMs: Long,
    private val aliasStateProvider: () -> SearchQueryAliasState,
    private val updateAliasState: (SearchQueryAliasState) -> Unit,
    private val currentResultsStateProvider: () -> SearchResultsState,
    private val updateUiState: ((SearchUiState) -> SearchUiState) -> Unit,
    private val updateResultsState: ((SearchResultsState) -> SearchResultsState) -> Unit,
    private val clearInformationCardsExcept: (SearchViewModel.ActiveInformationCard) -> Unit,
    private val getSearchableAppsSnapshot: () -> List<com.tk.quicksearch.search.models.AppInfo>,
    private val getGridItemCount: () -> Int,
    private val loadAppShortcuts: () -> Unit,
    private val refreshRecentItems: () -> Unit,
    private val refreshAliasRecentItems: (SearchSection?) -> Unit,
    private val setAliasFileTypeFilter: (com.tk.quicksearch.search.models.FileType?) -> Unit,
) {
    private val appSearchRunner =
        LatestSearchJobRunner<List<com.tk.quicksearch.search.models.AppInfo>>(
            scope = scope,
            dispatcher = workerDispatcher,
            debounceMs = appSearchDebounceMs,
        )

    private val aliasHandler get() = handlers.aliasHandler
    private val navigationHandler get() = handlers.navigationHandler
    private val appSearchManager get() = handlers.appSearchManager
    private val appShortcutSearchHandler get() = handlers.appShortcutSearchHandler
    private val secondarySearchOrchestrator get() = handlers.secondarySearchOrchestrator
    private val webSuggestionHandler get() = handlers.webSuggestionHandler

    fun onQueryChange(newQuery: String) {
        onQueryChangeInternal(newQuery, clearShortcutWhenBlank = false)
    }

    /** Like [onQueryChange], but a spoken word that happens to be an alias is searched for instead of starting it. */
    fun onSpokenQueryChange(newQuery: String) {
        if (newQuery == currentResultsStateProvider().query) return
        onQueryChangeInternal(newQuery, clearShortcutWhenBlank = false, force = true)
    }

    /**
     * Searches the current query again once data it needs has loaded (e.g. the startup app catalog),
     * keeping the alias state its original run resolved. The query and text field are untouched.
     */
    fun rerunCurrentQuery() {
        val query = currentResultsStateProvider().query
        if (query.isBlank()) return
        onQueryChangeInternal(query, clearShortcutWhenBlank = false, force = true)
    }

    /**
     * Like [rerunCurrentQuery], but first applies an alias the original run missed because aliases
     * hadn't loaded yet, as if it had just been typed. A search engine alias after the query is left
     * for the next keystroke: a background re-run must not open the browser on its own.
     */
    fun rerunCurrentQueryResolvingAliases() {
        val query = currentResultsStateProvider().query
        if (query.isBlank()) return
        if (!aliasStateProvider().hasLockedAlias) {
            val resolution = resolveAliasQueryResolution(query)
            if (resolution is AliasQueryResolution.ReprocessQuery) {
                onQueryChangeInternal(resolution.queryWithoutAlias, clearShortcutWhenBlank = false)
                return
            }
        }
        onQueryChangeInternal(query, clearShortcutWhenBlank = false, force = true)
    }

    fun activateSearchSectionFilter(section: SearchSection) {
        setDetectedAliasMode(shortcutTarget = null, section = section, toolMode = null)
        val currentQuery = currentResultsStateProvider().query
        toolCoordinator.clearSpeedTest()
        toolCoordinator.clearPlaceFinder(); extensionCoordinator.clear()
        updateResultsState { state ->
            state.copy(
                detectedShortcutTarget = null,
                detectedAliasSearchSection = section,
                isCurrencyConverterAliasMode = false,
                isWorldClockAliasMode = false,
                isDictionaryAliasMode = false,
                isWeatherAliasMode = false, isPlaceFinderAliasMode = false, detectedExtension = null,
                calculatorState = CalculatorState(),
                currencyConverterState = CurrencyConverterState(),
                worldClockState = WorldClockState(),
                dictionaryState = DictionaryState(),
                weatherState = WeatherState(),
                searchResults = emptyList(),
                isAppSearchInProgress = false,
                contactResults = emptyList(),
                fileResults = emptyList(),
                settingResults = emptyList(),
                appSettingResults = emptyList(),
                appShortcutResults = emptyList(),
                calendarEvents = emptyList(),
                reminderResults = emptyList(),
                bookmarkResults = emptyList(),
                notedResults = emptyList(),
                noteResults = emptyList(),
            )
        }
        if (currentQuery.isBlank()) {
            refreshAliasRecentItems(section)
        } else if (section != SearchSection.APPS) {
            secondarySearchOrchestrator.performTargetedSecondarySearch(
                query = currentQuery,
                section = section,
                ignoreSectionToggle = true,
            )
        }
    }

    /** Activates the same locked mode used after a leading alias, without requiring an alias word. */
    fun activateGestureSearchTarget(target: SearchTarget) {
        setDetectedAliasMode(shortcutTarget = target, section = null, toolMode = null)
        refreshGestureAliasMode()
    }

    /** Activates the same tool mode used after a leading alias, without requiring an alias word. */
    fun activateGestureTool(featureId: String) {
        if (featureId == AliasHandler.NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID && summarizeNotifications()) return
        applyFeatureAliasMode(featureId)
        refreshGestureAliasMode()
    }

    /**
     * Puts the phrase in the search bar and runs the summary, for its alias, result, and gesture.
     * False when the tool is off or has no AI provider key.
     */
    fun summarizeNotifications(): Boolean {
        val tool = aliasHandler.getFeatureAliasDefinition(AliasHandler.NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID)
        if (tool == null || !aliasHandler.isFeatureAliasAvailable(tool)) return false
        clearDetectedAliasMode()
        val query = NotificationSummaryIntentParser.DEFAULT_QUERY
        onQueryChangeInternal(query, clearShortcutWhenBlank = false, force = true)
        handlers.quickAnswerHandler.requestNotificationSummary(query)
        return true
    }

    /**
     * Alias words always change the query before their mode is applied. Gestures do not, so force
     * the blank-query alias rendering path to publish the newly locked mode to the UI.
     */
    private fun refreshGestureAliasMode() {
        val query = currentResultsStateProvider().query
        onQueryChangeInternal(" ", clearShortcutWhenBlank = false)
        if (query.isNotBlank()) onQueryChangeInternal(query, clearShortcutWhenBlank = false)
    }

    fun clearDetectedShortcut() {
        clearDetectedAliasMode()
        toolCoordinator.clearPlaceFinder(); extensionCoordinator.clear()
        updateResultsState {
            it.copy(
                detectedShortcutTarget = null,
                detectedAliasSearchSection = null,
                isCurrencyConverterAliasMode = false,
                isWorldClockAliasMode = false,
                isDictionaryAliasMode = false,
                isWeatherAliasMode = false, isPlaceFinderAliasMode = false, detectedExtension = null,
                detectedCustomToolId = null,
                detectedTaskerIntentId = null,
                calculatorState = CalculatorState(),
                currencyConverterState = CurrencyConverterState(),
                worldClockState = WorldClockState(),
                dictionaryState = DictionaryState(),
                weatherState = WeatherState(),
            )
        }
        refreshAliasRecentItems(null)
    }

    fun clearQuery() {
        clearDetectedAliasMode()
        onQueryChangeInternal("", clearShortcutWhenBlank = true)
    }

    fun cancel() {
        cancelAppSearch()
    }

    private fun cancelAppSearch() {
        appSearchRunner.cancel()
    }

    private fun setDetectedAliasMode(
        shortcutTarget: SearchTarget?,
        section: SearchSection?,
        toolMode: SearchToolType?,
    ) {
        val current = aliasStateProvider()
        val isExclusive = shortcutTarget != null || section != null || toolMode != null
        updateAliasState(
            current.copy(
                lockedShortcutTarget = shortcutTarget,
                lockedAliasSearchSection = section,
                lockedToolMode = toolMode,
                lockedCurrencyConverterAlias = if (isExclusive) false else current.lockedCurrencyConverterAlias,
                lockedWorldClockAlias = if (isExclusive) false else current.lockedWorldClockAlias,
                lockedDictionaryAlias = if (isExclusive) false else current.lockedDictionaryAlias,
                lockedWeatherAlias = if (isExclusive) false else current.lockedWeatherAlias,
                lockedPlaceFinderAlias = if (isExclusive) false else current.lockedPlaceFinderAlias,
                lockedCustomToolId = if (isExclusive) null else current.lockedCustomToolId,
                lockedTaskerIntentId = if (isExclusive) null else current.lockedTaskerIntentId,
                lockedExtension = if (isExclusive) null else current.lockedExtension,
            ),
        )
    }

    private fun clearDetectedAliasMode() {
        updateAliasState(
            SearchQueryAliasState(
                lockedShortcutTarget = null,
                lockedAliasSearchSection = null,
                lockedToolMode = null,
                lockedCurrencyConverterAlias = false,
                lockedWorldClockAlias = false,
                lockedDictionaryAlias = false,
                lockedWeatherAlias = false, lockedPlaceFinderAlias = false,
                lockedCustomToolId = null,
                lockedTaskerIntentId = null,
            ),
        )
    }

    private fun resolveAliasQueryResolution(
        newQuery: String,
    ): AliasQueryResolution {
        if (QuickSearchHelp.questionOrNull(newQuery) != null) return AliasQueryResolution.None
        aliasHandler.detectAliasAtStart(newQuery)?.let { (queryWithoutAlias, aliasTarget) ->
            if ((aliasTarget as? AliasTarget.Feature)?.featureId == AliasHandler.NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID) {
                return AliasQueryResolution.SummarizeNotifications
            }
            applyAliasTarget(aliasTarget)
            return AliasQueryResolution.ReprocessQuery(queryWithoutAlias)
        }

        if (aliasStateProvider().hasLockedAlias) return AliasQueryResolution.None

        val (queryWithoutAlias, aliasTarget) =
            aliasHandler.detectAliasAtEnd(newQuery) ?: return AliasQueryResolution.None
        // A search engine, Place Finder or extension alias after the query runs right away; others enter their mode.
        if (aliasTarget is AliasTarget.Search) {
            return AliasQueryResolution.ExecuteSearchTarget(queryWithoutAlias, aliasTarget.target)
        }
        applyAliasTarget(aliasTarget)
        return AliasQueryResolution.ReprocessQuery(queryWithoutAlias, aliasAfterQuery = true)
    }

    private fun reprocessQuery(resolution: AliasQueryResolution.ReprocessQuery) {
        onQueryChangeInternal(resolution.queryWithoutAlias, clearShortcutWhenBlank = false)
        // Each does nothing unless the alias was its own.
        if (resolution.aliasAfterQuery) {
            toolCoordinator.executePlaceFinder()
            extensionCoordinator.execute()
        }
    }

    /** Acts on the alias found in the query. False when there was none. */
    private fun handleAliasResolution(resolution: AliasQueryResolution): Boolean {
        when (resolution) {
            is AliasQueryResolution.ReprocessQuery -> reprocessQuery(resolution)

            is AliasQueryResolution.ExecuteSearchTarget -> {
                navigationHandler.openSearchTarget(resolution.queryWithoutAlias.trim(), resolution.target)
                if (resolution.queryWithoutAlias.isBlank()) {
                    clearQuery()
                } else {
                    onQueryChange(resolution.queryWithoutAlias)
                }
            }

            AliasQueryResolution.SummarizeNotifications -> summarizeNotifications()

            AliasQueryResolution.None -> return false
        }
        return true
    }

    private fun applyAliasTarget(aliasTarget: AliasTarget) {
        when (aliasTarget) {
            is AliasTarget.Search -> {
                setDetectedAliasMode(shortcutTarget = aliasTarget.target, section = null, toolMode = null)
            }

            is AliasTarget.Section -> {
                setDetectedAliasMode(shortcutTarget = null, section = aliasTarget.section, toolMode = null)
                aliasTarget.fileType?.let(setAliasFileTypeFilter)
            }

            is AliasTarget.Feature -> applyFeatureAliasMode(aliasTarget.featureId)
        }
    }

    private fun applyFeatureAliasMode(featureId: String) {
        if (featureId.startsWith(com.tk.quicksearch.tools.tasker.TaskerIntegration.TOOL_ID_PREFIX)) {
            val current = aliasStateProvider()
            updateAliasState(
                current.copy(
                    lockedShortcutTarget = null,
                    lockedAliasSearchSection = null,
                    lockedToolMode = null,
                    lockedCurrencyConverterAlias = false,
                    lockedWorldClockAlias = false,
                    lockedDictionaryAlias = false,
                    lockedWeatherAlias = false, lockedPlaceFinderAlias = false,
                    lockedCustomToolId = null,
                    lockedTaskerIntentId = featureId, lockedExtension = null,
                ),
            )
            return
        }
        // Handle custom tool aliases
        if (featureId.startsWith("custom_tool:")) {
            if (!handlers.quickAnswerHandler.hasAnyLlmApiKeyCached()) {
                clearDetectedAliasMode()
                return
            }
            val current = aliasStateProvider()
            updateAliasState(
                current.copy(
                    lockedShortcutTarget = null,
                    lockedAliasSearchSection = null,
                    lockedToolMode = null,
                    lockedCurrencyConverterAlias = false,
                    lockedWorldClockAlias = false,
                    lockedDictionaryAlias = false,
                    lockedWeatherAlias = false, lockedPlaceFinderAlias = false,
                    lockedCustomToolId = featureId, lockedExtension = null,
                    lockedTaskerIntentId = null,
                ),
            )
            return
        }

        val definition = aliasHandler.getFeatureAliasDefinition(featureId)
        if (definition == null) {
            clearDetectedAliasMode()
            return
        }

        if (!aliasHandler.isFeatureAliasAvailable(definition)) {
            clearDetectedAliasMode()
            return
        }

        val standaloneMode = definition.standaloneMode
        if (standaloneMode != null || definition.extension != null) {
            val current = aliasStateProvider()
            updateAliasState(
                current.copy(
                    lockedShortcutTarget = null,
                    lockedAliasSearchSection = null,
                    lockedToolMode = null,
                    lockedCurrencyConverterAlias =
                        standaloneMode ==
                            AliasHandler.StandaloneFeatureAliasMode.CURRENCY_CONVERTER,
                    lockedWorldClockAlias =
                        standaloneMode == AliasHandler.StandaloneFeatureAliasMode.WORD_CLOCK,
                    lockedDictionaryAlias =
                        standaloneMode == AliasHandler.StandaloneFeatureAliasMode.DICTIONARY,
                    lockedWeatherAlias =
                        standaloneMode == AliasHandler.StandaloneFeatureAliasMode.WEATHER,
                    lockedPlaceFinderAlias =
                        standaloneMode == AliasHandler.StandaloneFeatureAliasMode.PLACE_FINDER,
                    lockedExtension = definition.extension,
                    lockedCustomToolId = null,
                    lockedTaskerIntentId = null,
                ),
            )
            return
        }

        val toolMode = definition.toolType
        if (toolMode == null) {
            clearDetectedAliasMode()
            return
        }

        val current = aliasStateProvider()
        updateAliasState(
            current.copy(
                lockedCurrencyConverterAlias = false,
                lockedWorldClockAlias = false,
                lockedDictionaryAlias = false,
                lockedWeatherAlias = false, lockedPlaceFinderAlias = false,
                lockedCustomToolId = null, lockedExtension = null,
                lockedTaskerIntentId = null,
            ),
        )
        setDetectedAliasMode(
            shortcutTarget = null,
            section = null,
            toolMode = toolMode,
        )
    }

    private fun onQueryChangeInternal(
        newQuery: String,
        clearShortcutWhenBlank: Boolean,
        force: Boolean = false,
    ) {
        val previousQuery = currentResultsStateProvider().query
        if (!force && newQuery == previousQuery) return

        val trimmedQuery = newQuery.trim()
        if (!force && trimmedQuery.isNotBlank() && trimmedQuery == previousQuery.trim()) {
            updateResultsState { it.copy(query = newQuery) }
            handleAliasResolution(resolveAliasQueryResolution(newQuery))
            return
        }
        val quickAnswerState = currentResultsStateProvider().QuickAnswerState
        if (quickAnswerState.status != QuickAnswerStatus.Idle &&
            (quickAnswerState.activeQuery == null ||
                quickAnswerState.activeQuery != trimmedQuery)
        ) {
            handlers.quickAnswerHandler.clearQuickAnswerState()
            updateResultsState { it.copy(QuickAnswerState = QuickAnswerState()) }
        }

        val currencyState = currentResultsStateProvider().currencyConverterState
        if (currencyState.status != CurrencyConverterStatus.Idle &&
            (currencyState.activeQuery == null || currencyState.activeQuery != trimmedQuery)
        ) {
            updateResultsState { it.copy(currencyConverterState = CurrencyConverterState()) }
        }
        val worldClockState = currentResultsStateProvider().worldClockState
        if (worldClockState.status != WorldClockStatus.Idle &&
            (worldClockState.activeQuery == null || worldClockState.activeQuery != trimmedQuery)
        ) {
            updateResultsState { it.copy(worldClockState = WorldClockState()) }
        }
        val dictionaryState = currentResultsStateProvider().dictionaryState
        if (dictionaryState.status != DictionaryStatus.Idle &&
            (dictionaryState.activeQuery == null || dictionaryState.activeQuery != trimmedQuery)
        ) {
            updateResultsState { it.copy(dictionaryState = DictionaryState()) }
        }
        val weatherState = currentResultsStateProvider().weatherState
        if (weatherState.status != WeatherStatus.Idle &&
            (weatherState.activeQuery == null || weatherState.activeQuery != trimmedQuery)
        ) {
            updateResultsState { it.copy(weatherState = WeatherState()) }
        }
        toolCoordinator.clearStaleSpeedTest(trimmedQuery)
        toolCoordinator.clearStalePlaceFinder(trimmedQuery)
        extensionCoordinator.onQueryChanged(trimmedQuery)

        if (trimmedQuery.isBlank()) {
            val aliasState = aliasStateProvider()
            val hasLockedAliasMode = aliasState.hasLockedAlias
            if (clearShortcutWhenBlank && hasLockedAliasMode && newQuery.isNotEmpty()) {
                cancelAppSearch()
                appSearchManager.setNoMatchPrefix(null)
                secondarySearchOrchestrator.resetNoResultTracking()
                webSuggestionHandler.cancelSuggestions()
                updateResultsState {
                    it.copy(
                        query = newQuery,
                        searchResults = emptyList(),
                        appShortcutResults = emptyList(),
                        contactResults = emptyList(),
                        fileResults = emptyList(),
                        settingResults = emptyList(),
                        appSettingResults = emptyList(),
                        calendarEvents = emptyList(),
                        reminderResults = emptyList(),
                        bookmarkResults = emptyList(),
                        notedResults = emptyList(),
                        noteResults = emptyList(),
                        QuickAnswerState = QuickAnswerState(),
                        currencyConverterState = CurrencyConverterState(),
                        worldClockState = WorldClockState(),
                        dictionaryState = DictionaryState(),
                        weatherState = WeatherState(),
                        calculatorState =
                            aliasState.lockedToolMode?.emptyMode()
                                ?: CalculatorState(),
                        webSuggestions = emptyList(),
                        webSuggestionsLoading = false,
                        isAppSearchInProgress = false,
                        detectedShortcutTarget = aliasState.lockedShortcutTarget,
                        detectedAliasSearchSection = aliasState.lockedAliasSearchSection,
                        isCurrencyConverterAliasMode = aliasState.lockedCurrencyConverterAlias,
                        isWorldClockAliasMode = aliasState.lockedWorldClockAlias,
                        isDictionaryAliasMode = aliasState.lockedDictionaryAlias,
                        isWeatherAliasMode = aliasState.lockedWeatherAlias, isPlaceFinderAliasMode = aliasState.lockedPlaceFinderAlias,
                        detectedCustomToolId = aliasState.lockedCustomToolId,
                        detectedTaskerIntentId = aliasState.lockedTaskerIntentId, detectedExtension = aliasState.lockedExtension,
                        webSuggestionWasSelected = false,
                    )
                }
                return
            }
            if (clearShortcutWhenBlank) {
                clearDetectedAliasMode()
            }
            val updatedAliasState = aliasStateProvider()
            cancelAppSearch()
            appSearchManager.setNoMatchPrefix(null)
            secondarySearchOrchestrator.resetNoResultTracking()
            webSuggestionHandler.cancelSuggestions()
            val lockedMode = updatedAliasState.lockedToolMode
            updateResultsState {
                it.copy(
                    query = "",
                    searchResults = emptyList(),
                    appShortcutResults = emptyList(),
                    contactResults = emptyList(),
                    fileResults = emptyList(),
                    settingResults = emptyList(),
                    appSettingResults = emptyList(),
                    calendarEvents = emptyList(),
                    reminderResults = emptyList(),
                    bookmarkResults = emptyList(),
                    notedResults = emptyList(),
                    noteResults = emptyList(),
                    QuickAnswerState = QuickAnswerState(),
                    currencyConverterState = CurrencyConverterState(),
                    worldClockState = WorldClockState(),
                    dictionaryState = DictionaryState(),
                    weatherState = WeatherState(),
                    calculatorState =
                        if (clearShortcutWhenBlank || lockedMode == null) {
                            CalculatorState()
                        } else {
                            lockedMode.emptyMode()
                        },
                    webSuggestions = emptyList(),
                    webSuggestionsLoading = false,
                    isAppSearchInProgress = false,
                    detectedShortcutTarget =
                        if (clearShortcutWhenBlank) null else updatedAliasState.lockedShortcutTarget,
                    detectedAliasSearchSection =
                        if (clearShortcutWhenBlank) null else updatedAliasState.lockedAliasSearchSection,
                    isCurrencyConverterAliasMode =
                        !clearShortcutWhenBlank && updatedAliasState.lockedCurrencyConverterAlias,
                    isWorldClockAliasMode =
                        !clearShortcutWhenBlank && updatedAliasState.lockedWorldClockAlias,
                    isDictionaryAliasMode =
                        !clearShortcutWhenBlank && updatedAliasState.lockedDictionaryAlias,
                    isWeatherAliasMode =
                        !clearShortcutWhenBlank && updatedAliasState.lockedWeatherAlias,
                    isPlaceFinderAliasMode =
                        !clearShortcutWhenBlank && updatedAliasState.lockedPlaceFinderAlias,
                    detectedCustomToolId =
                        if (clearShortcutWhenBlank) null else updatedAliasState.lockedCustomToolId,
                    detectedTaskerIntentId =
                        if (clearShortcutWhenBlank) null else updatedAliasState.lockedTaskerIntentId,
                    detectedExtension = if (clearShortcutWhenBlank) null else updatedAliasState.lockedExtension,
                    webSuggestionWasSelected = false,
                )
            }
            refreshRecentItems()
            refreshAliasRecentItems(updatedAliasState.lockedAliasSearchSection)
            toolCoordinator.runHomeWeatherForBlankAlias()
            return
        }

        // A forced re-run keeps the alias state its original run resolved (resolution has side effects).
        if (!force && handleAliasResolution(resolveAliasQueryResolution(newQuery))) return

        val aliasState = aliasStateProvider()
        val detectedTarget: SearchTarget? = aliasState.lockedShortcutTarget
        // Extension queries (".mkv test") search only files, without entering Files alias mode.
        val detectedAliasSearchSection: SearchSection? =
            aliasState.lockedAliasSearchSection ?: FileExtensionQuery.parse(trimmedQuery)?.let { SearchSection.FILES }

        val calculatorResult =
            toolCoordinator.resolveToolState(
                trimmedQuery = trimmedQuery,
                detectedTarget = detectedTarget,
                detectedAliasSearchSection = detectedAliasSearchSection,
                skipLocalTools =
                    aliasState.hasStandaloneToolAlias ||
                        QuickSearchHelp.questionOrNull(trimmedQuery) != null,
            )

        val normalizedQuery = SearchTextNormalizer.normalizeForSearch(trimmedQuery)
        val queryContext = SearchQueryContext.fromNormalizedQuery(normalizedQuery)
        appSearchManager.resetNoMatchPrefixIfNeeded(normalizedQuery)

        val shouldSkipSearch = appSearchManager.shouldSkipDueToNoMatchPrefix(normalizedQuery)

        if (trimmedQuery.isNotBlank() && appShortcutSearchHandler.needsInitialLoad()) {
            loadAppShortcuts()
        }

        cancelAppSearch()
        webSuggestionHandler.cancelSuggestions()

        val showingTool = calculatorResult.isToolMode || calculatorResult.hasExclusiveResult
        if (showingTool) {
            clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.CALCULATOR)
        }
        val shouldOnlySearchApps = detectedAliasSearchSection == SearchSection.APPS
        val shouldSkipAppSearchDueToAlias =
            aliasState.hasStandaloneToolAlias ||
                (detectedAliasSearchSection != null && !shouldOnlySearchApps)
        val shouldRunSecondarySearchBatch =
            !showingTool &&
                detectedTarget == null &&
                !aliasState.hasStandaloneToolAlias &&
                detectedAliasSearchSection != SearchSection.APPS &&
                secondarySearchOrchestrator.willRunSecondarySearch(newQuery)
        val shouldRunAppSearch =
            !shouldSkipSearch &&
                detectedTarget == null &&
                !showingTool &&
                !shouldSkipAppSearchDueToAlias
        // Keep showing the previous suggestions while the next request is in flight.
        val willFetchWebSuggestions =
            !showingTool &&
                trimmedQuery.length >= 2 &&
                webSuggestionHandler.isEnabled &&
                (detectedTarget != null || (detectedAliasSearchSection == null && !shouldSkipAppSearchDueToAlias))
        val cachedCurrencyState =
            toolCoordinator.cachedCurrencyConversionState(trimmedQuery, showingTool)
        updateResultsState { state ->
            state.copy(
                query = newQuery,
                currencyConverterState = cachedCurrencyState ?: state.currencyConverterState,
                searchResults =
                    if (
                        shouldSkipSearch ||
                            detectedTarget != null ||
                            showingTool ||
                            shouldSkipAppSearchDueToAlias
                    ) {
                        emptyList()
                    } else {
                        state.searchResults
                    },
                calculatorState = calculatorResult,
                webSuggestions = if (willFetchWebSuggestions) state.webSuggestions else emptyList(),
                webSuggestionsLoading = false,
                isAppSearchInProgress = shouldRunAppSearch,
                isSecondarySearchInProgress = shouldRunSecondarySearchBatch,
                secondarySearchSectionsInProgress =
                    if (shouldRunSecondarySearchBatch) {
                        state.secondarySearchSectionsInProgress
                    } else {
                        emptySet()
                    },
                detectedShortcutTarget = detectedTarget,
                detectedAliasSearchSection = aliasState.lockedAliasSearchSection,
                isCurrencyConverterAliasMode = aliasState.lockedCurrencyConverterAlias,
                isWorldClockAliasMode = aliasState.lockedWorldClockAlias,
                isDictionaryAliasMode = aliasState.lockedDictionaryAlias,
                isWeatherAliasMode = aliasState.lockedWeatherAlias, isPlaceFinderAliasMode = aliasState.lockedPlaceFinderAlias,
                detectedCustomToolId = aliasState.lockedCustomToolId,
                detectedTaskerIntentId = aliasState.lockedTaskerIntentId, detectedExtension = aliasState.lockedExtension,
                // Keep stale secondary results during debounce so cards don't flicker.
                // When secondary search is not going to run (tool mode, alias mode, etc.),
                // clear them immediately since the orchestrator won't clean them up.
                contactResults = if (shouldRunSecondarySearchBatch) state.contactResults else emptyList(),
                fileResults = if (shouldRunSecondarySearchBatch) state.fileResults else emptyList(),
                settingResults = if (shouldRunSecondarySearchBatch) state.settingResults else emptyList(),
                appSettingResults = if (shouldRunSecondarySearchBatch) state.appSettingResults else emptyList(),
                appShortcutResults = if (shouldRunSecondarySearchBatch) state.appShortcutResults else emptyList(),
                calendarEvents = if (shouldRunSecondarySearchBatch) state.calendarEvents else emptyList(),
                reminderResults = if (shouldRunSecondarySearchBatch) state.reminderResults else emptyList(),
                bookmarkResults = if (shouldRunSecondarySearchBatch) state.bookmarkResults else emptyList(),
                notedResults = if (shouldRunSecondarySearchBatch) state.notedResults else emptyList(),
                noteResults = if (shouldRunSecondarySearchBatch) state.noteResults else emptyList(),
                aliasRecentItems = emptyList(),
                aliasRecentRemovableKeys = emptySet(),
            )
        }

        if (
            shouldRunAppSearch
        ) {
            val submittedAtElapsedMs = SystemClock.elapsedRealtime()
            AppSearchPerformanceLogger.log {
                "querySearchSubmitted queryLength=${normalizedQuery.length} debounceMs=$appSearchDebounceMs"
            }
            appSearchRunner.submit(
                compute = {
                    val computationStartedAtElapsedMs = SystemClock.elapsedRealtime()
                    val appsSnapshot = getSearchableAppsSnapshot()
                    val gridLimit = getGridItemCount()
                    val searchJob = currentCoroutineContext().job
                    val results = appSearchManager.deriveMatches(
                        queryContext,
                        appsSnapshot,
                        gridLimit,
                        ensureActive = searchJob::ensureActive,
                    )
                    val computationElapsedMs = SystemClock.elapsedRealtime() - computationStartedAtElapsedMs
                    AppSearchPerformanceLogger.logTiming(
                        event = "querySearchComputed",
                        elapsedMs = computationElapsedMs,
                        slowThresholdMs = 50L,
                    ) {
                        "queueMs=${computationStartedAtElapsedMs - submittedAtElapsedMs} " +
                            "queryLength=${normalizedQuery.length} candidates=${appsSnapshot.size} " +
                            "limit=$gridLimit results=${results.size}"
                    }
                    results
                },
                publish = { results ->
                    if (results.isEmpty() && normalizedQuery.length > 1) {
                        appSearchManager.setNoMatchPrefix(normalizedQuery)
                    } else if (normalizedQuery.length <= 1) {
                        appSearchManager.setNoMatchPrefix(null)
                    }

                    updateResultsState { state ->
                        state.copy(
                            searchResults = results,
                            pendingSearchResults = null,
                            isAppSearchInProgress = false,
                        )
                    }
                    handlers.iconPackHandler.prefetchSearchResultIcons(results)
                    AppSearchPerformanceLogger.logTiming(
                        event = "querySearchPublished",
                        elapsedMs = SystemClock.elapsedRealtime() - submittedAtElapsedMs,
                        slowThresholdMs = appSearchDebounceMs + 100L,
                    ) {
                            "queryLength=${normalizedQuery.length} results=${results.size}"
                    }
                },
            )
        } else if (shouldSkipSearch) {
            updateResultsState {
                it.copy(
                    searchResults = emptyList(),
                    isAppSearchInProgress = false,
                )
            }
        }

        if (!showingTool) {
            if (aliasState.hasStandaloneToolAlias) {
                secondarySearchOrchestrator.cancel()
                updateResultsState { it.withoutSecondaryResults() }
            } else if (detectedTarget != null) {
                secondarySearchOrchestrator.performWebSuggestionsOnly(newQuery)
            } else if (detectedAliasSearchSection != null) {
                if (detectedAliasSearchSection == SearchSection.APPS) {
                    secondarySearchOrchestrator.cancel()
                    updateResultsState { it.withoutSecondaryResults() }
                } else {
                    secondarySearchOrchestrator.performTargetedSecondarySearch(
                        query = newQuery,
                        section = detectedAliasSearchSection,
                        ignoreSectionToggle = true,
                    )
                }
            } else {
                secondarySearchOrchestrator.performSecondarySearches(newQuery)
            }
        }

        toolCoordinator.scheduleCurrencyConversion(
            trimmedQuery = trimmedQuery,
            showingTool = showingTool,
        )
        toolCoordinator.scheduleWorldClock(
            trimmedQuery = trimmedQuery,
            showingTool = showingTool,
        )
        toolCoordinator.scheduleDictionaryLookup(
            trimmedQuery = trimmedQuery,
            showingTool = showingTool,
        )
        toolCoordinator.scheduleWeatherLookup(trimmedQuery = trimmedQuery, showingTool = showingTool)
    }
}
