package com.tk.quicksearch.search.voiceAssistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tk.quicksearch.search.bookmarks.LocalBookmarksSectionParams
import com.tk.quicksearch.search.core.CalculatorState
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SectionRenderParams
import com.tk.quicksearch.search.core.rememberSectionRenderContext
import com.tk.quicksearch.search.noted.LocalNotedSectionParams
import com.tk.quicksearch.search.other.OtherSearchItemRegistry
import com.tk.quicksearch.search.pm.LocalPMOpener
import com.tk.quicksearch.search.searchScreen.SectionParams
import com.tk.quicksearch.search.searchScreen.StableTopMatchesBuffer
import com.tk.quicksearch.search.searchScreen.TopMatchItem
import com.tk.quicksearch.search.searchScreen.rememberSettledRegularSearchRenderingState
import com.tk.quicksearch.search.searchScreen.rememberTopMatchDeadlineReached
import com.tk.quicksearch.search.searchScreen.rememberTopMatches
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.search.searchScreen.shouldDeferTopMatchesForLocalSearch
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource

internal const val VOICE_ASSISTANT_MATCH_LIMIT = 5

/** The matches the voice assistant shows, and what their rows need to draw and open them. */
internal class VoiceAssistantMatches(
    val items: List<TopMatchItem>,
    val params: SectionRenderParams,
    /** Every search for the query has finished, so an empty [items] means nothing was found. */
    val isSettled: Boolean,
)

/**
 * The best matches for the spoken query. They are ranked like the Top Matches section, but don't
 * depend on that setting or its item count.
 */
@Composable
internal fun rememberVoiceAssistantMatches(
    state: SearchUiState,
    renderingState: SectionRenderingState,
    sections: SectionParams,
): VoiceAssistantMatches {
    val query = state.query
    val isRefreshing =
        shouldDeferTopMatchesForLocalSearch(
            query = query,
            isAppSearchInProgress = state.isAppSearchInProgress,
            isSecondarySearchInProgress = state.isSecondarySearchInProgress,
            secondarySearchSectionsInProgress = state.secondarySearchSectionsInProgress,
            topMatchesSectionOrder = state.topMatchesSectionOrder,
            disabledTopMatchesSections = state.disabledTopMatchesSections,
        )
    val settledRendering =
        rememberSettledRegularSearchRenderingState(
            query = query,
            currentState = renderingState,
            isAppSearchRefreshing = state.isAppSearchInProgress,
            secondarySectionsRefreshing = state.secondarySearchSectionsInProgress,
        )
    val context =
        rememberSectionRenderContext(
            state = state,
            renderingState = settledRendering,
            filesParams = sections.filesParams,
            contactsParams = sections.contactsParams,
            settingsParams = sections.settingsParams,
            calendarParams = sections.calendarParams,
            notesParams = sections.notesParams,
            remindersParams = sections.remindersParams,
            appShortcutsParams = sections.appShortcutsParams,
            appsParams = sections.appsParams,
            isSearching = query.isNotBlank(),
            oneHandedMode = state.oneHandedMode,
        )
    val params =
        SectionRenderParams(
            renderingState = renderingState,
            contactsParams = sections.contactsParams,
            filesParams = sections.filesParams,
            appShortcutsParams = sections.appShortcutsParams,
            settingsParams = sections.settingsParams,
            calendarParams = sections.calendarParams,
            notesParams = sections.notesParams,
            remindersParams = sections.remindersParams,
            appsParams = sections.appsParams,
            isReversed = false,
            bookmarksParams = LocalBookmarksSectionParams.current,
            notedParams = LocalNotedSectionParams.current,
            onPMItemClick = LocalPMOpener.current,
        )
    val isProviderRefreshing =
        state.secondarySearchSectionsInProgress.any { section ->
            (section == SearchSection.CONTACTS || section == SearchSection.FILES) &&
                section in state.topMatchesSectionOrder &&
                section !in state.disabledTopMatchesSections
        }
    val deadlineReached =
        rememberTopMatchDeadlineReached(
            query = query,
            isSearchRefreshing = isRefreshing,
            isProviderSearchRefreshing = isProviderRefreshing,
            enabled = true,
        )
    val buffer = remember { StableTopMatchesBuffer() }
    val ranked =
        rememberTopMatches(
            query = query,
            renderingState = settledRendering,
            context = context,
            params = params,
            limit = VOICE_ASSISTANT_MATCH_LIMIT,
            topMatchesSectionOrder = state.topMatchesSectionOrder,
            disabledTopMatchesSections = state.disabledTopMatchesSections,
            secondaryRankingSignal = state.secondaryRankingSignal,
            filterStaleCandidates = isRefreshing,
            enabled = buffer.needsMatches(query, isRefreshing, deadlineReached),
            otherSearchItemIds =
                remember(query, state.pinnedNonAppItemOrder, state.screenTimeState) {
                    OtherSearchItemRegistry.visibleSearchItemIds(
                        query = query,
                        pinnedItemOrder = state.pinnedNonAppItemOrder,
                        screenTimeState = state.screenTimeState,
                    )
                },
        )
    val displayed =
        buffer.displayedValue(
            query = query,
            currentMatches = ranked,
            isSearchRefreshing = isRefreshing,
            deadlineReached = deadlineReached,
            limit = VOICE_ASSISTANT_MATCH_LIMIT,
        )
    val items = remember(displayed.matches) { displayed.matches.toVoiceAssistantRows() }
    val isSearching =
        state.isAppSearchInProgress ||
            state.isSecondarySearchInProgress ||
            state.secondarySearchSectionsInProgress.isNotEmpty()
    return VoiceAssistantMatches(items, params, isSettled = displayed.isReady && !isRefreshing && !isSearching)
}

/** One row per match: a grid of apps becomes separate app rows, and the first [limit] rows stay. */
internal fun List<TopMatchItem>.toVoiceAssistantRows(limit: Int = VOICE_ASSISTANT_MATCH_LIMIT): List<TopMatchItem> =
    flatMap { item ->
        if (item is TopMatchItem.AppGrid) {
            item.apps.map { app ->
                TopMatchItem.App(
                    app = app,
                    priority = item.priority,
                    sectionOrder = item.sectionOrder,
                    secondaryScore = item.secondaryScore,
                    index = item.index,
                )
            }
        } else {
            listOf(item)
        }
    }.take(limit)

/** The user's Quick Answer source, or Wikipedia when no AI provider is set up. */
internal fun voiceAssistantAnswerSource(
    source: QuickAnswerSource,
    hasApiKey: Boolean,
): QuickAnswerSource =
    if (source == QuickAnswerSource.AI_PROVIDER && !hasApiKey) QuickAnswerSource.WIKIPEDIA else source

/** What the voice assistant shows between the spoken text and the blob. */
internal sealed interface VoiceResults {
    /** Results with the same key update in place instead of crossfading. */
    val contentKey: Any get() = this::class

    data object None : VoiceResults

    class Matches(val items: List<TopMatchItem>, val params: SectionRenderParams) : VoiceResults

    class Inline(val result: CalculatorState) : VoiceResults

    /** [state] is kept with it, so the card stays whole while closing clears the search. */
    class Tool(val tool: VoiceTool, val state: SearchUiState) : VoiceResults {
        override val contentKey get() = tool
    }

    class Extension(val state: SearchUiState) : VoiceResults

    class Calling(val call: VoiceCall) : VoiceResults

    class Done(val confirmation: VoiceConfirmation) : VoiceResults {
        override val contentKey get() = confirmation
    }

    class Answer(val answer: QuickAnswerState) : VoiceResults
}

internal fun voiceResults(phase: VoicePhase, matches: VoiceAssistantMatches, state: SearchUiState): VoiceResults =
    when (phase) {
        VoicePhase.Idle -> matchResults(matches.items, matches)
        VoicePhase.Thinking -> VoiceResults.None
        is VoicePhase.Matches -> matchResults(phase.select(matches), matches)
        is VoicePhase.Inline -> VoiceResults.Inline(phase.result)
        is VoicePhase.Tool -> VoiceResults.Tool(phase.tool, state)
        VoicePhase.Extension -> VoiceResults.Extension(state)
        is VoicePhase.Calling -> VoiceResults.Calling(phase.call)
        is VoicePhase.Done -> VoiceResults.Done(phase.confirmation)
        VoicePhase.Answer ->
            if (state.QuickAnswerState.status == QuickAnswerStatus.Idle) {
                VoiceResults.None
            } else {
                VoiceResults.Answer(state.QuickAnswerState)
            }
    }

private fun matchResults(items: List<TopMatchItem>, matches: VoiceAssistantMatches): VoiceResults =
    if (items.isEmpty()) VoiceResults.None else VoiceResults.Matches(items, matches.params)

/** Whether the blob should look busy. Tool cards show their own progress. */
internal fun VoicePhase.isThinking(answer: QuickAnswerState): Boolean =
    when (this) {
        VoicePhase.Thinking, is VoicePhase.Calling -> true
        VoicePhase.Answer -> answer.status == QuickAnswerStatus.Idle || answer.status == QuickAnswerStatus.Loading
        else -> false
    }
