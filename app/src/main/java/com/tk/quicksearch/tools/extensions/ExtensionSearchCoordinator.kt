package com.tk.quicksearch.tools.extensions

import android.content.Context
import android.util.LruCache
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchResultsState
import com.tk.quicksearch.search.core.SearchViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Runs extension searches while an extension's alias is active: after a pause in typing, or right
 * away on submit. Everything here runs on the main thread except the requests themselves, and a
 * version check drops whatever finishes after the query has moved on.
 */
internal class ExtensionSearchCoordinator(
    private val scope: CoroutineScope,
    private val workerDispatcher: CoroutineDispatcher,
    private val appContext: Context,
    private val lockedExtension: () -> ExtensionType?,
    private val currentQuery: () -> String,
    private val currentResults: () -> SearchResultsState,
    private val clearInformationCardsExcept: (SearchViewModel.ActiveInformationCard) -> Unit,
    private val updateResultsState: ((SearchResultsState) -> SearchResultsState) -> Unit,
) {
    private val sources = ExtensionType.entries.associateWith { lazy { it.createSource() } }
    private val searchCache = LruCache<Pair<ExtensionType, String>, List<ExtensionResult>>(SEARCH_CACHE_SIZE)
    private val rowInfoCache = LruCache<Pair<ExtensionType, String>, ExtensionResult>(DETAILS_CACHE_SIZE)
    private val detailsCache = LruCache<Pair<ExtensionType, String>, ExtensionResult>(DETAILS_CACHE_SIZE)

    private var pendingJob: Job? = null
    private var searchJob: Job? = null

    @Volatile
    private var version = 0L

    /** Call for every query change, after the alias state is up to date. */
    fun onQueryChanged(trimmedQuery: String) {
        val type = lockedExtension()
        val state = currentResults().extensionState
        val isCurrent = type != null && state.type == type && state.activeQuery == trimmedQuery
        if (isCurrent) return
        clear()
        if (type == null || trimmedQuery.length < MIN_QUERY_LENGTH) return
        pendingJob =
            scope.launch {
                delay(TYPING_PAUSE_MS)
                // execute() cancels the pending job, which must not be this one.
                pendingJob = null
                execute()
            }
    }

    fun execute() {
        lockedExtension()?.let(::execute)
    }

    /** Searches [type] for the current query without its alias, for a request that was spoken. */
    fun execute(type: ExtensionType) {
        val query = currentQuery().trim()
        if (query.isEmpty()) return
        pendingJob?.cancel()
        val current = currentResults().extensionState
        if (current.status == ExtensionStatus.Loading && current.type == type && current.activeQuery == query) return

        clearInformationCardsExcept(SearchViewModel.ActiveInformationCard.EXTENSION)
        searchJob?.cancel()
        val searchVersion = ++version
        val loading = ExtensionState(status = ExtensionStatus.Loading, type = type, activeQuery = query)
        updateResultsState { it.copy(extensionState = loading) }
        searchJob =
            scope.launch(workerDispatcher) {
                try {
                    val results = search(type, query)
                    val best = results.firstOrNull()?.let { cachedOrSame(type, it) }
                    if (best == null) {
                        publish(searchVersion) { loading.copy(status = ExtensionStatus.Empty) }
                        return@launch
                    }
                    val others = results.drop(1).map { cachedOrSame(type, it) }
                    publish(searchVersion) {
                        loading.copy(status = ExtensionStatus.Success, selected = best, others = others)
                    }
                    loadMissingInfo(type, best, others, searchVersion)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    publish(searchVersion) {
                        loading.copy(status = ExtensionStatus.Error, errorMessage = errorMessage(e))
                    }
                }
            }
    }

    /** Swaps [result] into the card; the other matches stay listed below it. */
    fun select(result: ExtensionResult) {
        val state = currentResults().extensionState
        val type = state.type ?: return
        if (state.status != ExtensionStatus.Success || state.selected?.id == result.id) return
        searchJob?.cancel()
        val selectVersion = ++version
        val selected = cachedOrSame(type, result)
        val others = state.withSelected(selected).others
        updateResultsState { it.copy(extensionState = it.extensionState.withSelected(selected)) }
        searchJob = scope.launch(workerDispatcher) { loadMissingInfo(type, selected, others, selectVersion) }
    }

    fun cancel() {
        version++
        pendingJob?.cancel()
        searchJob?.cancel()
    }

    fun clear() {
        pendingJob?.cancel()
        if (currentResults().extensionState.status == ExtensionStatus.Idle) return
        cancel()
        updateResultsState { it.copy(extensionState = ExtensionState()) }
    }

    private suspend fun search(
        type: ExtensionType,
        query: String,
    ): List<ExtensionResult> {
        val key = type to query.lowercase()
        searchCache.get(key)?.let { return it }
        return sources.getValue(type).value.search(query).also { searchCache.put(key, it) }
    }

    private fun cachedOrSame(
        type: ExtensionType,
        result: ExtensionResult,
    ): ExtensionResult = detailsCache.get(type to result.id) ?: rowInfoCache.get(type to result.id) ?: result

    /** The card first, then the list's rows a few at a time, so the free sources aren't flooded. */
    private suspend fun loadMissingInfo(
        type: ExtensionType,
        selected: ExtensionResult,
        others: List<ExtensionResult>,
        expectedVersion: Long,
    ) = coroutineScope {
        launch { loadDetails(type, selected, expectedVersion) }
        val source = sources.getValue(type).value
        if (!source.searchLacksRowInfo) return@coroutineScope
        val requests = Semaphore(MAX_ROW_REQUESTS)
        others
            .filter { !it.hasDetails && rowInfoCache.get(type to it.id) == null }
            .forEach { row -> launch { requests.withPermit { loadRowInfo(source, type, row, expectedVersion) } } }
    }

    /** A row whose info can't be loaded keeps just its title. */
    private suspend fun loadRowInfo(
        source: ExtensionSource,
        type: ExtensionType,
        row: ExtensionResult,
        expectedVersion: Long,
    ) {
        val loaded = attempt { source.loadRowInfo(row) }.getOrNull() ?: return
        (if (loaded.hasDetails) detailsCache else rowInfoCache).put(type to row.id, loaded)
        publish(expectedVersion) { it.withRow(loaded) }
    }

    /** Fills in the card. What the search returned stays on screen if this fails. */
    private suspend fun loadDetails(
        type: ExtensionType,
        result: ExtensionResult,
        expectedVersion: Long,
    ) {
        if (result.hasDetails) return
        val detailed =
            try {
                sources.getValue(type).value.loadDetails(result).also { detailsCache.put(type to result.id, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                result.copy(hasDetails = true)
            }
        publish(expectedVersion) { it.copy(selected = detailed) }
    }

    private fun publish(
        expectedVersion: Long,
        transform: (ExtensionState) -> ExtensionState,
    ) = updateResultsState {
        if (version == expectedVersion) it.copy(extensionState = transform(it.extensionState)) else it
    }

    private fun errorMessage(error: Exception): String =
        appContext.getString(
            if (error is ExtensionHttpException && error.isRateLimited) {
                R.string.extension_error_rate_limited
            } else {
                R.string.extension_error_generic
            },
        )

    private companion object {
        /** The free sources limit how often they can be asked, so a search waits for a real pause. */
        const val TYPING_PAUSE_MS = 600L
        const val MIN_QUERY_LENGTH = 2
        const val SEARCH_CACHE_SIZE = 32
        const val DETAILS_CACHE_SIZE = 64
        const val MAX_ROW_REQUESTS = 3
    }
}
