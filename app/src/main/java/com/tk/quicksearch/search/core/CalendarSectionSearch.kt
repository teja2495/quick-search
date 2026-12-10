package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.data.CalendarRepository
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.withQueryCancellation
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job

/**
 * Calendar section of the secondary search: zero-debounce single-pass in-memory matching and
 * ranking when [com.tk.quicksearch.search.data.CalendarSearchRowsCache] is warm, and coalesced
 * background prewarm + cancellable wait when cold.
 */
internal class CalendarSectionSearch(
    private val calendarRepository: CalendarRepository,
    private val userPreferences: UserAppPreferences,
) {
    private companion object {
        /** Coalescing wait before hitting CalendarProvider on a cold cache during rapid typing. */
        const val COLD_SEARCH_DEBOUNCE_MS = 150L
    }

    internal class Request(
        val queryContext: SearchQueryContext,
        val resultLimit: Int,
        val recencyIndex: RecentResultRankingUtils.RecencyIndex,
        val secondaryRankingSignal: SecondaryRankingSignal,
    )

    fun sectionSpec(
        shouldSearch: Boolean,
        request: Request,
        onResults: (List<CalendarEventInfo>) -> Unit,
    ): SectionSearchSpec =
        SectionSearchSpec(
            section = SearchSection.CALENDAR,
            shouldSearch = shouldSearch,
            search = { SectionSearchResultPayload.Calendar(executeSearch(request)) },
            applyResult = { payload ->
                if (payload is SectionSearchResultPayload.Calendar) {
                    onResults(payload.results)
                    UnifiedSectionSearchResult.Calendar(payload.results)
                } else {
                    UnifiedSectionSearchResult.Skipped(SearchSection.CALENDAR)
                }
            },
        )

    private suspend fun executeSearch(request: Request): List<CalendarEventInfo> {
        if (!calendarRepository.hasPermission() || request.queryContext.normalizedQuery.isBlank()) {
            return emptyList()
        }
        val includePastEvents = userPreferences.getIncludePastCalendarEvents()
        if (!calendarRepository.hasReadySearchRows(includePastEvents)) {
            // Start loading immediately on the shared background executor so rapid keystrokes
            // coalesce and reuse one provider read instead of restarting or stacking it.
            calendarRepository.prewarmSearchRows(includePastEvents)
            delay(COLD_SEARCH_DEBOUNCE_MS)
            currentCoroutineContext().ensureActive()
        }

        val excludedIds = userPreferences.getExcludedCalendarEventIds()
        val nicknames = userPreferences.getAllCalendarEventNicknames()
        val searchJob = currentCoroutineContext().job

        // Only attach a CancellationSignal wrapper when uncached nickname-only events could
        // fall back to CalendarProvider IPC; warm queries without nicknames stay zero-overhead.
        if (nicknames.isEmpty()) {
            return calendarRepository.searchAndRankEvents(
                queryContext = request.queryContext,
                includePastEvents = includePastEvents,
                excludedEventIds = excludedIds,
                calendarNicknames = nicknames,
                recentLastOpenedTimes = request.recencyIndex.calendarLastOpenedTimes,
                openCounts = request.recencyIndex.calendarOpenCounts,
                secondaryRankingSignal = request.secondaryRankingSignal,
                resultLimit = request.resultLimit,
                cancellationSignal = null,
                ensureActive = searchJob::ensureActive,
            )
        }

        return withQueryCancellation { cancellationSignal ->
            calendarRepository.searchAndRankEvents(
                queryContext = request.queryContext,
                includePastEvents = includePastEvents,
                excludedEventIds = excludedIds,
                calendarNicknames = nicknames,
                recentLastOpenedTimes = request.recencyIndex.calendarLastOpenedTimes,
                openCounts = request.recencyIndex.calendarOpenCounts,
                secondaryRankingSignal = request.secondaryRankingSignal,
                resultLimit = request.resultLimit,
                cancellationSignal = cancellationSignal,
                ensureActive = searchJob::ensureActive,
            )
        }
    }
}
