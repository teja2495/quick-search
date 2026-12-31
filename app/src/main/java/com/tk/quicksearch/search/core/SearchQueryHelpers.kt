package com.tk.quicksearch.search.core

import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class SearchQueryAliasState(
    val lockedShortcutTarget: SearchTarget?,
    val lockedAliasSearchSection: SearchSection?,
    val lockedToolMode: SearchToolType?,
    val lockedCurrencyConverterAlias: Boolean,
    val lockedWorldClockAlias: Boolean,
    val lockedDictionaryAlias: Boolean,
    val lockedWeatherAlias: Boolean,
    val lockedPlaceFinderAlias: Boolean,
    val lockedCustomToolId: String? = null,
    val lockedTaskerIntentId: String? = null,
    val lockedExtension: ExtensionType? = null,
) {
    val hasLockedAlias: Boolean
        get() =
            lockedShortcutTarget != null ||
                lockedAliasSearchSection != null ||
                lockedToolMode != null ||
                hasStandaloneToolAlias

    /** An alias for a tool that owns the whole query, so nothing else searches with it. */
    val hasStandaloneToolAlias: Boolean
        get() =
            lockedCurrencyConverterAlias ||
                lockedWorldClockAlias ||
                lockedDictionaryAlias ||
                lockedWeatherAlias ||
                lockedPlaceFinderAlias ||
                lockedCustomToolId != null ||
                lockedTaskerIntentId != null ||
                lockedExtension != null
}

internal class LatestSearchJobRunner<T>(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val debounceMs: Long,
) {
    private var job: Job? = null
    private val version = AtomicLong(0L)

    fun submit(
        compute: suspend () -> T,
        publish: (T) -> Unit,
    ) {
        cancel()
        val currentVersion = version.incrementAndGet()
        job =
            scope.launch(dispatcher) {
                if (debounceMs > 0L) delay(debounceMs)
                if (currentVersion != version.get()) return@launch
                val result = compute()
                if (currentVersion != version.get()) return@launch
                publish(result)
            }
    }

    fun cancel() {
        job?.cancel()
        version.incrementAndGet()
    }
}

internal sealed interface AliasQueryResolution {
        data object None : AliasQueryResolution

        data class ReprocessQuery(
            val queryWithoutAlias: String,
            /** The alias was typed after the query, so the query is already complete. */
            val aliasAfterQuery: Boolean = false,
        ) : AliasQueryResolution

        data class ExecuteSearchTarget(
            val queryWithoutAlias: String,
            val target: SearchTarget,
        ) : AliasQueryResolution

        data object SummarizeNotifications : AliasQueryResolution
    }
