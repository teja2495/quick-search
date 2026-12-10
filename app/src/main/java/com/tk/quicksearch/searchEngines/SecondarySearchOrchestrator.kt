package com.tk.quicksearch.searchEngines

import android.os.Looper
import com.tk.quicksearch.search.core.SearchResultsState
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchSectionPermissionRequirement
import com.tk.quicksearch.search.core.SearchSectionRegistry
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.UnifiedSearchResults
import com.tk.quicksearch.search.core.UnifiedSectionSearchResult
import com.tk.quicksearch.search.core.UnifiedSectionSearchConfig
import com.tk.quicksearch.search.core.finishSecondarySearch
import com.tk.quicksearch.search.core.flushSecondarySearchIdle
import com.tk.quicksearch.search.core.prepareForSecondarySearch
import com.tk.quicksearch.search.core.withSecondarySectionResult
import com.tk.quicksearch.search.core.withoutSecondaryResultsAndStaged
import com.tk.quicksearch.search.files.FileExtensionQuery
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

interface SecondarySearchDataSource {
    suspend fun performSearch(
        query: String,
        enabledFileTypes: Set<com.tk.quicksearch.search.models.FileType>,
        sectionSearchConfig: Map<SearchSection, UnifiedSectionSearchConfig>,
        showFolders: Boolean,
        showSystemFiles: Boolean,
        aliasSection: SearchSection?,
        sectionSearchDelayMillis: Map<SearchSection, Long> = emptyMap(),
        onSectionResult: suspend (
            result: UnifiedSectionSearchResult,
            recencyIndex: RecentResultRankingUtils.RecencyIndex,
        ) -> Unit = { _, _ -> },
    ): UnifiedSearchResults
}

interface SecondaryWebSuggestionController {
    val isEnabled: Boolean

    fun fetchWebSuggestions(
        query: String,
        currentQueryVersion: Long,
        activeQueryVersionProvider: () -> Long,
        activeQueryProvider: () -> String,
    )

    fun cancelSuggestions()
}

interface DisabledSearchSectionsProvider {
    val disabledSections: Set<SearchSection>
}

class SecondarySearchOrchestrator(
    private val scope: CoroutineScope,
    private val unifiedSearchHandler: SecondarySearchDataSource,
    private val webSuggestionHandler: SecondaryWebSuggestionController,
    private val sectionManager: DisabledSearchSectionsProvider,
    private val uiStateUpdater: ((SearchUiState) -> SearchUiState) -> Unit,
    private val currentStateProvider: () -> SearchUiState,
    private val workerDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val mainThreadChecker: () -> Boolean = {
        Looper.myLooper() == Looper.getMainLooper()
    },
    private val resultsStateUpdater: (((SearchResultsState) -> SearchResultsState) -> Unit)? = null,
    private val isNotedAvailable: () -> Boolean = { true },
    private val partialFlushCoalesceMs: Long = PARTIAL_RESULTS_COALESCE_MS,
) {
    private var searchJob: Job? = null
    private var sectionRefreshJob: Job? = null
    private val queryVersion = AtomicLong(0L)

    // Track query prefixes that yielded no results to avoid redundant searches.
    private val lastQueryWithNoResultsBySection = mutableMapOf<SearchSection, String>()
    private var lastQueryLength: Int = 0

    companion object {
        private const val SECONDARY_SEARCH_DEBOUNCE_MS = 150L
        private const val PARTIAL_RESULTS_COALESCE_MS = 8L
        private const val WEB_SUGGESTIONS_AFTER_LOCAL_RESULTS_DELAY_MS = 32L
    }

    fun willRunSecondarySearch(query: String): Boolean {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) return false

        val currentState = currentStateProvider()
        val isBackspacing = trimmedQuery.length < lastQueryLength
        return SearchSectionRegistry.secondarySearchDefinitions.any { definition ->
            val section = definition.section
            val skipNoResultsCache =
                definition.minimumQueryLength == 1 && trimmedQuery.length == 1
            val shouldSkipSection =
                !skipNoResultsCache &&
                    shouldSkipSearchForSection(trimmedQuery, section, isBackspacing)
            val isSectionEnabledForSearchResults = section !in sectionManager.disabledSections
            val isSectionEnabledForTopMatches =
                isSectionEnabledForTopMatches(currentState, section)
            trimmedQuery.length >= definition.minimumQueryLength &&
                hasPermissionForSection(currentState, section) &&
                (isSectionEnabledForSearchResults || isSectionEnabledForTopMatches) &&
                !shouldSkipSection
        }
    }

    fun performSecondarySearches(query: String) {
        if (!isOnMainThread()) {
            // A background refresh captured the query earlier; search what is typed now instead.
            scope.launch(mainDispatcher) {
                currentStateProvider().query.takeIf { it.isNotBlank() }?.let(::performSecondarySearchesInternal)
            }
            return
        }
        performSecondarySearchesInternal(query)
    }

    internal fun refreshCurrentSearch() {
        if (!isOnMainThread()) {
            scope.launch(mainDispatcher) { refreshCurrentSearch() }
            return
        }
        val state = currentStateProvider().takeUnless { it.query.isBlank() } ?: return
        if (state.detectedAliasSearchSection == SearchSection.FILES) {
            clearNoResultTracking(SearchSection.FILES)
            performTargetedSecondarySearchInternal(state.query, SearchSection.FILES, ignoreSectionToggle = true)
        } else {
            performSecondarySearchesInternal(state.query)
        }
    }

    /** Re-runs only [sections] after their data changed; a search still running restarts whole instead. */
    fun refreshSections(query: String, sections: Set<SearchSection>) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) return
        if (!isOnMainThread()) return scope.launch(mainDispatcher) { refreshSections(query, sections) }.let {}
        val state = currentStateProvider()
        if (state.detectedAliasSearchSection == SearchSection.FILES) {
            if (SearchSection.FILES in sections) refreshCurrentSearch()
            return
        }
        if (searchJob?.isActive == true) return performSecondarySearchesInternal(query)
        val searched =
            sections.filterTo(mutableSetOf()) { section ->
                trimmedQuery.length >= SearchSectionRegistry.definitionFor(section).minimumQueryLength &&
                    hasPermissionForSection(state, section) &&
                    (section !in sectionManager.disabledSections || isSectionEnabledForTopMatches(state, section))
            }
        if (searched.isEmpty()) return
        val config =
            SearchSectionRegistry.secondarySearchDefinitions.associate { d ->
                val search = d.section in searched
                d.section to UnifiedSectionSearchConfig(search, search && state.fuzzySearchEnabled && supportsFuzzySecondarySearch(d.section))
            }
        val version = queryVersion.get()
        sectionRefreshJob?.cancel()
        sectionRefreshJob =
            scope.launch(workerDispatcher) {
                unifiedSearchHandler.performSearch(
                    trimmedQuery, state.fileTypesForSearch(state.detectedAliasSearchSection), config, state.showFolders, state.showSystemFiles,
                    aliasSection = state.detectedAliasSearchSection?.takeIf { it in searched },
                    sectionSearchDelayMillis = emptyMap(),
                ) { result, recencyIndex ->
                    if (result.section !in searched) return@performSearch
                    withContext(mainDispatcher) {
                        if (version != queryVersion.get()) return@withContext
                        updateNoResultTracking(result.section, true, trimmedQuery, result.hasResults())
                        updateSearchResults(
                            onResults = { it.withSecondarySectionResult(result, recencyIndex) },
                            onUiState = { it.withSecondarySectionResult(result, recencyIndex) },
                        )
                    }
                }
            }
    }

    private fun performSecondarySearchesInternal(query: String) {
        searchJob?.cancel()
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            // Clear all no-results tracking when query is cleared.
            clearNoResultTracking()
            lastQueryLength = 0

            updateSearchResults(
                onResults = { it.withoutSecondaryResultsAndStaged() },
                onUiState = { it.withoutSecondaryResultsAndStaged() },
            )
            return
        }

        // Detect backspacing: if query is shorter, reset relevant no-results prefixes
        val isBackspacing = trimmedQuery.length < lastQueryLength
        if (isBackspacing) {
            resetNoResultPrefixesForBackspace(trimmedQuery)
        }

        val currentState = currentStateProvider()
        val sectionSearchConfig =
            SearchSectionRegistry.secondarySearchDefinitions.associate { definition ->
                val section = definition.section
                val isSectionEnabledForSearchResults = section !in sectionManager.disabledSections
                val isSectionEnabledForTopMatches =
                    isSectionEnabledForTopMatches(currentState, section)
                val canSearchSection =
                    trimmedQuery.length >= definition.minimumQueryLength &&
                        hasPermissionForSection(currentState, section) &&
                        (isSectionEnabledForSearchResults || isSectionEnabledForTopMatches)
                val skipNoResultsCache =
                    definition.minimumQueryLength == 1 && trimmedQuery.length == 1
                if (skipNoResultsCache) {
                    // Keep first-letter section alias searches responsive even if a previous
                    // single-letter query was cached as "no results" before data finished loading.
                    clearNoResultTracking(section)
                }
                val shouldSkipSection =
                    !skipNoResultsCache &&
                        shouldSkipSearchForSection(trimmedQuery, section, isBackspacing)
                val shouldSearch = canSearchSection && !shouldSkipSection
                val enableFuzzyMatching =
                    shouldSearch &&
                        currentState.fuzzySearchEnabled &&
                        supportsFuzzySecondarySearch(section)
                section to
                    UnifiedSectionSearchConfig(
                        shouldSearch = shouldSearch,
                        enableFuzzyMatching = enableFuzzyMatching,
                    )
            }
        val hasAnySecondarySectionToSearch = sectionSearchConfig.values.any { it.shouldSearch }
        val shouldFetchWebSuggestions = trimmedQuery.length >= 2 && webSuggestionHandler.isEnabled

        if (!hasAnySecondarySectionToSearch) {
            val currentVersion = queryVersion.incrementAndGet()
            lastQueryLength = trimmedQuery.length
            // No secondary sections — flush any pending app results immediately so they
            // aren't held back waiting for a secondary search that will never complete.
            updateSearchResults(
                onResults = { it.flushSecondarySearchIdle() },
                onUiState = { it.flushSecondarySearchIdle() },
            )

            searchJob =
                scope.launch(workerDispatcher) {
                    delay(SECONDARY_SEARCH_DEBOUNCE_MS)
                    if (currentVersion != queryVersion.get()) return@launch

                    withContext(mainDispatcher) {
                        if (currentVersion != queryVersion.get()) return@withContext

                        if (shouldFetchWebSuggestions) {
                            webSuggestionHandler.fetchWebSuggestions(
                                trimmedQuery,
                                currentVersion,
                                activeQueryVersionProvider = {
                                    this@SecondarySearchOrchestrator.queryVersion.get()
                                },
                                activeQueryProvider = { currentStateProvider().query },
                            )
                        } else {
                            webSuggestionHandler.cancelSuggestions()
                            updateSearchResults(
                                onResults = { state ->
                                    if (state.webSuggestions.isEmpty() && !state.webSuggestionsLoading) {
                                        state
                                    } else {
                                        state.copy(webSuggestions = emptyList(), webSuggestionsLoading = false)
                                    }
                                },
                                onUiState = { state ->
                                    state.copy(webSuggestions = emptyList(), webSuggestionsLoading = false)
                                },
                            )
                        }
                    }
                }
            return
        }

        val currentVersion = queryVersion.incrementAndGet()
        lastQueryLength = trimmedQuery.length
        val pendingSections =
            sectionSearchConfig.filterValues { it.shouldSearch }.keys
        updateSearchResults(
            onResults = { state -> state.prepareForSecondarySearch(pendingSections) },
            onUiState = { state -> state.prepareForSecondarySearch(pendingSections) },
        )

        val topMatchesPendingSections =
            pendingSections.filterTo(mutableSetOf()) { section ->
                isSectionEnabledForTopMatches(currentState, section)
            }

        searchJob =
            scope.launch(workerDispatcher) {
                val pendingLock = Any()
                val pending = ArrayList<Pair<UnifiedSectionSearchResult, RecentResultRankingUtils.RecencyIndex>>(pendingSections.size)
                val remainingSections = pendingSections.toMutableSet()
                val remainingTopMatchesSections = topMatchesPendingSections.toMutableSet()
                var flushJob: Job? = null

                suspend fun flushPendingOnMain() {
                    withContext(mainDispatcher) {
                        if (currentVersion != queryVersion.get()) return@withContext
                        val batch =
                            synchronized(pendingLock) {
                                if (pending.isEmpty()) return@withContext
                                pending.toList().also { pending.clear() }
                            }
                        batch.forEach { (item, _) ->
                            updateNoResultTracking(
                                section = item.section,
                                shouldSearch = sectionSearchConfig[item.section]?.shouldSearch == true,
                                query = trimmedQuery,
                                hadResults = item.hasResults(),
                            )
                        }
                        updateSearchResults(
                            onResults = { state ->
                                batch.fold(state) { acc, (item, recency) ->
                                    acc.withSecondarySectionResult(item, recency)
                                }
                            },
                            onUiState = { state ->
                                batch.fold(state) { acc, (item, recency) ->
                                    acc.withSecondarySectionResult(item, recency)
                                }
                            },
                        )
                    }
                }

                val unifiedResults =
                    unifiedSearchHandler.performSearch(
                        query = trimmedQuery,
                        enabledFileTypes = currentState.enabledFileTypes,
                        sectionSearchConfig = sectionSearchConfig,
                        showFolders = currentState.showFolders,
                        showSystemFiles = currentState.showSystemFiles,
                        aliasSection = null,
                        sectionSearchDelayMillis = emptyMap(),
                        onSectionResult = { result, recencyIndex ->
                            var flushNow = false
                            var scheduleCoalescedFlush = false
                            synchronized(pendingLock) {
                                pending.add(result to recencyIndex)
                                remainingSections.remove(result.section)
                                val topMatchesJustCompleted =
                                    remainingTopMatchesSections.isNotEmpty() &&
                                        remainingTopMatchesSections.remove(result.section) &&
                                        remainingTopMatchesSections.isEmpty()
                                flushNow =
                                    remainingSections.isEmpty() ||
                                        topMatchesJustCompleted ||
                                        partialFlushCoalesceMs <= 0L
                                if (flushNow) {
                                    flushJob?.cancel()
                                    flushJob = null
                                } else if (flushJob == null) {
                                    scheduleCoalescedFlush = true
                                }
                            }
                            if (flushNow) {
                                flushPendingOnMain()
                            } else if (scheduleCoalescedFlush) {
                                val scheduled =
                                    launch {
                                        delay(partialFlushCoalesceMs)
                                        synchronized(pendingLock) { flushJob = null }
                                        flushPendingOnMain()
                                    }
                                synchronized(pendingLock) {
                                    if (pending.isNotEmpty() && flushJob == null) {
                                        flushJob = scheduled
                                    } else {
                                        scheduled.cancel()
                                    }
                                }
                            }
                        },
                    )

                synchronized(pendingLock) {
                    flushJob?.cancel()
                    flushJob = null
                }

                withContext(mainDispatcher) {
                    if (currentVersion == queryVersion.get()) {
                        val remainingBatch =
                            synchronized(pendingLock) {
                                if (pending.isEmpty()) emptyList() else pending.toList().also { pending.clear() }
                            }
                        remainingBatch.forEach { (item, _) ->
                            updateNoResultTracking(
                                section = item.section,
                                shouldSearch = sectionSearchConfig[item.section]?.shouldSearch == true,
                                query = trimmedQuery,
                                hadResults = item.hasResults(),
                            )
                        }
                        if (!shouldFetchWebSuggestions) {
                            webSuggestionHandler.cancelSuggestions()
                        }
                        updateSearchResults(
                            onResults = { state ->
                                remainingBatch
                                    .fold(state) { acc, (item, recency) ->
                                        acc.withSecondarySectionResult(item, recency)
                                    }.finishSecondarySearch(
                                        recencyIndex = unifiedResults.recencyIndex,
                                        clearWebSuggestions = !shouldFetchWebSuggestions,
                                    )
                            },
                            onUiState = { state ->
                                remainingBatch
                                    .fold(state) { acc, (item, recency) ->
                                        acc.withSecondarySectionResult(item, recency)
                                    }.finishSecondarySearch(
                                        recencyIndex = unifiedResults.recencyIndex,
                                        clearWebSuggestions = !shouldFetchWebSuggestions,
                                    )
                            },
                        )
                    }
                }

                if (shouldFetchWebSuggestions) {
                    // Let the local-results state update render before starting DNS/network work.
                    // On older, memory-constrained devices, launching both in the same frame can
                    // preempt the main thread while Compose is measuring the new result cards.
                    delay(WEB_SUGGESTIONS_AFTER_LOCAL_RESULTS_DELAY_MS)
                    if (currentVersion != queryVersion.get()) return@launch

                    withContext(mainDispatcher) {
                        if (currentVersion != queryVersion.get()) return@withContext
                        webSuggestionHandler.fetchWebSuggestions(
                            trimmedQuery,
                            currentVersion,
                            activeQueryVersionProvider = {
                                this@SecondarySearchOrchestrator.queryVersion.get()
                            },
                            activeQueryProvider = { currentStateProvider().query },
                        )
                    }
                }
            }
    }

    fun performTargetedSecondarySearch(
        query: String,
        section: SearchSection,
        ignoreSectionToggle: Boolean = false,
    ) {
        if (!isOnMainThread()) {
            scope.launch(mainDispatcher) {
                performTargetedSecondarySearchInternal(
                    query = query,
                    section = section,
                    ignoreSectionToggle = ignoreSectionToggle,
                )
            }
            return
        }
        performTargetedSecondarySearchInternal(
            query = query,
            section = section,
            ignoreSectionToggle = ignoreSectionToggle,
        )
    }

    private fun performTargetedSecondarySearchInternal(
        query: String,
        section: SearchSection,
        ignoreSectionToggle: Boolean,
    ) {
        searchJob?.cancel()
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            clearNoResultTracking()
            updateSearchResults(
                onResults = { it.withoutSecondaryResultsAndStaged().copy(webSuggestions = emptyList()) },
                onUiState = { it.withoutSecondaryResultsAndStaged().copy(webSuggestions = emptyList()) },
            )
            return
        }

        val currentState = currentStateProvider()
        val isBackspacing = trimmedQuery.length < lastQueryLength
        if (isBackspacing) {
            resetNoResultPrefixesForBackspace(trimmedQuery)
        }
        val sectionDefinition = SearchSectionRegistry.definitionFor(section)
        val skipNoResultsCache =
            sectionDefinition.minimumQueryLength == 1 &&
                trimmedQuery.length == sectionDefinition.minimumQueryLength
        if (skipNoResultsCache) {
            clearNoResultTracking(section)
        }

        val canSearchTargetSection =
            sectionDefinition.participatesInSecondarySearch &&
                trimmedQuery.length >= sectionDefinition.minimumQueryLength &&
                hasPermissionForSection(currentState, section) &&
                (ignoreSectionToggle || section !in sectionManager.disabledSections)
        val shouldSkipSection =
            !skipNoResultsCache &&
                shouldSkipSearchForSection(trimmedQuery, section, isBackspacing)
        val shouldRunTargetedSearch = canSearchTargetSection && !shouldSkipSection

        val sectionSearchConfig =
            SearchSectionRegistry.secondarySearchDefinitions.associate { definition ->
                val shouldSearch = definition.section == section && shouldRunTargetedSearch
                val enableFuzzyMatching =
                    shouldSearch &&
                        currentState.fuzzySearchEnabled &&
                        supportsFuzzySecondarySearch(definition.section)
                definition.section to
                    UnifiedSectionSearchConfig(
                        shouldSearch = shouldSearch,
                        enableFuzzyMatching = enableFuzzyMatching,
                    )
            }

        val currentVersion = queryVersion.incrementAndGet()
        lastQueryLength = trimmedQuery.length
        if (!shouldRunTargetedSearch) {
            updateSearchResults(
                onResults = { it.flushSecondarySearchIdle().copy(webSuggestions = emptyList()) },
                onUiState = { it.flushSecondarySearchIdle().copy(webSuggestions = emptyList()) },
            )
            return
        }

        updateSearchResults(
            onResults = { state -> state.prepareForSecondarySearch(setOf(section)) },
            onUiState = { state -> state.prepareForSecondarySearch(setOf(section)) },
        )
        searchJob =
            scope.launch(workerDispatcher) {
                val unifiedResults =
                    unifiedSearchHandler.performSearch(
                        query = trimmedQuery,
                        enabledFileTypes = currentState.fileTypesForSearch(section),
                        sectionSearchConfig = sectionSearchConfig,
                        showFolders = currentState.showFolders &&
                            (section != SearchSection.FILES || currentState.aliasFileTypeFilter == null),
                        showSystemFiles = currentState.showSystemFiles,
                        aliasSection = section,
                        sectionSearchDelayMillis = emptyMap(),
                        onSectionResult = { result, recencyIndex ->
                            if (result.section != section) return@performSearch
                            withContext(mainDispatcher) {
                                if (currentVersion != queryVersion.get()) return@withContext
                                updateNoResultTracking(
                                    section = section,
                                    shouldSearch = shouldRunTargetedSearch,
                                    query = trimmedQuery,
                                    hadResults = result.hasResults(),
                                )
                                updateSearchResults(
                                    onResults = { state -> state.withSecondarySectionResult(result, recencyIndex) },
                                    onUiState = { state -> state.withSecondarySectionResult(result, recencyIndex) },
                                )
                            }
                        },
                    )

                withContext(mainDispatcher) {
                    if (currentVersion != queryVersion.get()) return@withContext
                    updateSearchResults(
                        onResults = { it.finishSecondarySearch(unifiedResults.recencyIndex, clearWebSuggestions = true) },
                        onUiState = { it.finishSecondarySearch(unifiedResults.recencyIndex, clearWebSuggestions = true) },
                    )
                }
            }
    }

    /** Forgets [section]'s earlier misses once its data has loaded or changed. */
    fun forgetNoResults(section: SearchSection) {
        if (isOnMainThread()) clearNoResultTracking(section) else scope.launch(mainDispatcher) { clearNoResultTracking(section) }
    }

    fun resetNoResultTracking() {
        if (!isOnMainThread()) {
            scope.launch(mainDispatcher) {
                resetNoResultTrackingInternal()
            }
            return
        }
        resetNoResultTrackingInternal()
    }

    private fun resetNoResultTrackingInternal() {
        clearNoResultTracking()
        lastQueryLength = 0
    }

    fun performWebSuggestionsOnly(query: String) {
        if (!isOnMainThread()) {
            scope.launch(mainDispatcher) {
                performWebSuggestionsOnlyInternal(query)
            }
            return
        }
        performWebSuggestionsOnlyInternal(query)
    }

    private fun performWebSuggestionsOnlyInternal(query: String) {
        searchJob?.cancel()
        val trimmedQuery = query.trim()
        val currentVersion = queryVersion.incrementAndGet()
        lastQueryLength = trimmedQuery.length
        // Web-suggestions-only path (search engine alias): secondary search is not
        // running, so flush any staged app results immediately.
        updateSearchResults(
            onResults = { it.flushSecondarySearchIdle() },
            onUiState = { it.flushSecondarySearchIdle() },
        )

        searchJob =
            scope.launch(workerDispatcher) {
                // Debounce to match regular search behavior
                delay(SECONDARY_SEARCH_DEBOUNCE_MS)
                if (currentVersion != queryVersion.get()) return@launch

                withContext(mainDispatcher) {
                    // Clear all other results
                    updateSearchResults(
                        onResults = { state ->
                            state.withoutSecondaryResultsAndStaged().copy(
                                searchResults = state.searchResults,
                                webSuggestions = state.webSuggestions,
                            )
                        },
                        onUiState = { state ->
                            state.withoutSecondaryResultsAndStaged().copy(
                                searchResults = state.searchResults,
                                webSuggestions = state.webSuggestions,
                            )
                        },
                    )

                    // Fetch web suggestions if enabled and query is long enough
                    val suggestionsEnabled = webSuggestionHandler.isEnabled
                    val queryLengthCheck = trimmedQuery.length >= 2
                    if (suggestionsEnabled && queryLengthCheck) {
                        webSuggestionHandler.fetchWebSuggestions(
                            trimmedQuery,
                            currentVersion,
                            activeQueryVersionProvider = {
                                this@SecondarySearchOrchestrator.queryVersion.get()
                            },
                            activeQueryProvider = { currentStateProvider().query },
                        )
                    } else {
                        webSuggestionHandler.cancelSuggestions()
                        uiStateUpdater {
                            state -> state.copy(webSuggestions = emptyList(), webSuggestionsLoading = false)
                        }
                    }
                }
            }
    }

    fun cancel() {
        if (!isOnMainThread()) {
            scope.launch(mainDispatcher) {
                searchJob?.cancel()
                updateSearchResults(
                    onResults = { it.flushSecondarySearchIdle() },
                    onUiState = { it.flushSecondarySearchIdle() },
                )
            }
            return
        }
        searchJob?.cancel()
        updateSearchResults(
            onResults = { it.flushSecondarySearchIdle() },
            onUiState = { it.flushSecondarySearchIdle() },
        )
    }

    private fun isOnMainThread(): Boolean = mainThreadChecker()

    private fun resetNoResultPrefixesForBackspace(trimmedQuery: String) {
        val currentLength = trimmedQuery.length
        val keysToClear =
            lastQueryWithNoResultsBySection
                .filterValues { cachedQuery -> currentLength < cachedQuery.length }
                .keys
        keysToClear.forEach { section -> clearNoResultTracking(section) }
    }

    private fun clearNoResultTracking(section: SearchSection? = null) {
        if (section == null) {
            lastQueryWithNoResultsBySection.clear()
        } else {
            lastQueryWithNoResultsBySection.remove(section)
        }
    }

    private fun shouldSkipSearchForSection(
        query: String,
        section: SearchSection,
        isBackspacing: Boolean,
    ): Boolean {
        if (isBackspacing) return false
        val lastNoResultQuery = lastQueryWithNoResultsBySection[section] ?: return false
        return FileExtensionQuery.isNoResultPrefixReusable(lastNoResultQuery, query)
    }

    private fun updateNoResultTracking(
        section: SearchSection,
        shouldSearch: Boolean,
        query: String,
        hadResults: Boolean,
    ) {
        if (!shouldSearch) return
        if (hadResults) {
            clearNoResultTracking(section)
        } else {
            lastQueryWithNoResultsBySection[section] = query
        }
    }

    private inline fun updateSearchResults(
        crossinline onResults: (SearchResultsState) -> SearchResultsState,
        crossinline onUiState: (SearchUiState) -> SearchUiState,
    ) {
        val fastUpdater = resultsStateUpdater
        if (fastUpdater != null) {
            fastUpdater { onResults(it) }
        } else {
            uiStateUpdater { onUiState(it) }
        }
    }

    private fun hasPermissionForSection(
        state: SearchUiState,
        section: SearchSection,
    ): Boolean =
        when (SearchSectionRegistry.definitionFor(section).permissionRequirement) {
            SearchSectionPermissionRequirement.CONTACTS -> state.hasContactPermission
            SearchSectionPermissionRequirement.FILES -> state.hasFilePermission
            SearchSectionPermissionRequirement.CALENDAR -> state.hasCalendarPermission
            null -> section != SearchSection.NOTED || isNotedAvailable()
        }

    private fun isSectionEnabledForTopMatches(
        state: SearchUiState,
        section: SearchSection,
    ): Boolean {
        if (!state.topMatchesEnabled) return false
        if (section in state.disabledTopMatchesSections) return false
        return section in state.topMatchesSectionOrder
    }

    private fun supportsFuzzySecondarySearch(section: SearchSection): Boolean =
        section == SearchSection.CONTACTS ||
            section == SearchSection.FILES ||
            section == SearchSection.SETTINGS ||
            section == SearchSection.APP_SETTINGS ||
            section == SearchSection.APP_SHORTCUTS

    private fun UnifiedSectionSearchResult.hasResults(): Boolean =
        when (this) {
            is UnifiedSectionSearchResult.Skipped -> false
            is UnifiedSectionSearchResult.Contacts -> results.isNotEmpty()
            is UnifiedSectionSearchResult.Files -> results.isNotEmpty()
            is UnifiedSectionSearchResult.Settings -> results.isNotEmpty()
            is UnifiedSectionSearchResult.Calendar -> results.isNotEmpty()
            is UnifiedSectionSearchResult.Reminders -> results.isNotEmpty()
            is UnifiedSectionSearchResult.Bookmarks -> results.isNotEmpty()
            is UnifiedSectionSearchResult.Notes -> results.isNotEmpty()
            is UnifiedSectionSearchResult.Noted -> results.isNotEmpty()
            is UnifiedSectionSearchResult.AppSettings -> results.isNotEmpty()
            is UnifiedSectionSearchResult.AppShortcuts -> results.isNotEmpty()
        }
}
