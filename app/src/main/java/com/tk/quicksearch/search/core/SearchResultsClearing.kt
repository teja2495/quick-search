package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.utils.RecentResultRankingUtils

/** Clears every secondary section's results and web suggestions, leaving app results and tools as they are. */
internal fun SearchResultsState.withoutSecondaryResults(): SearchResultsState =
    copy(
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
        webSuggestions = emptyList(),
        webSuggestionsLoading = false,
    )

/** Keeps results only for [pendingSections] (they stay visible until replaced) and marks them in progress. */
internal fun SearchResultsState.prepareForSecondarySearch(
    pendingSections: Set<SearchSection>,
): SearchResultsState =
    copy(
        contactResults = contactResults.takeIf { SearchSection.CONTACTS in pendingSections }.orEmpty(),
        fileResults = fileResults.takeIf { SearchSection.FILES in pendingSections }.orEmpty(),
        settingResults = settingResults.takeIf { SearchSection.SETTINGS in pendingSections }.orEmpty(),
        calendarEvents = calendarEvents.takeIf { SearchSection.CALENDAR in pendingSections }.orEmpty(),
        reminderResults = reminderResults.takeIf { SearchSection.REMINDERS in pendingSections }.orEmpty(),
        bookmarkResults = bookmarkResults.takeIf { SearchSection.BOOKMARKS in pendingSections }.orEmpty(),
        noteResults = noteResults.takeIf { SearchSection.NOTES in pendingSections }.orEmpty(),
        notedResults = notedResults.takeIf { SearchSection.NOTED in pendingSections }.orEmpty(),
        appSettingResults =
            appSettingResults.takeIf { SearchSection.APP_SETTINGS in pendingSections }.orEmpty(),
        appShortcutResults =
            appShortcutResults.takeIf { SearchSection.APP_SHORTCUTS in pendingSections }.orEmpty(),
        isSecondarySearchInProgress = pendingSections.isNotEmpty(),
        secondarySearchSectionsInProgress = pendingSections,
    )

/** Applies one section's result and removes that section from the in-progress set. */
internal fun SearchResultsState.withSecondarySectionResult(
    result: UnifiedSectionSearchResult,
    recencyIndex: RecentResultRankingUtils.RecencyIndex,
): SearchResultsState {
    val withResults =
        when (result) {
            is UnifiedSectionSearchResult.Contacts -> copy(contactResults = result.results)
            is UnifiedSectionSearchResult.Files -> copy(fileResults = result.results)
            is UnifiedSectionSearchResult.Settings -> copy(settingResults = result.results)
            is UnifiedSectionSearchResult.Calendar -> copy(calendarEvents = result.results)
            is UnifiedSectionSearchResult.Reminders -> copy(reminderResults = result.results)
            is UnifiedSectionSearchResult.Bookmarks -> copy(bookmarkResults = result.results)
            is UnifiedSectionSearchResult.Notes -> copy(noteResults = result.results)
            is UnifiedSectionSearchResult.Noted -> copy(notedResults = result.results)
            is UnifiedSectionSearchResult.AppSettings -> copy(appSettingResults = result.results)
            is UnifiedSectionSearchResult.AppShortcuts -> copy(appShortcutResults = result.results)
            is UnifiedSectionSearchResult.Skipped ->
                when (result.section) {
                    SearchSection.CONTACTS -> copy(contactResults = emptyList())
                    SearchSection.FILES -> copy(fileResults = emptyList())
                    SearchSection.SETTINGS -> copy(settingResults = emptyList())
                    SearchSection.CALENDAR -> copy(calendarEvents = emptyList())
                    SearchSection.REMINDERS -> copy(reminderResults = emptyList())
                    SearchSection.BOOKMARKS -> copy(bookmarkResults = emptyList())
                    SearchSection.NOTES -> copy(noteResults = emptyList())
                    SearchSection.NOTED -> copy(notedResults = emptyList())
                    SearchSection.APP_SETTINGS -> copy(appSettingResults = emptyList())
                    SearchSection.APP_SHORTCUTS -> copy(appShortcutResults = emptyList())
                    SearchSection.APPS -> this
                }
        }
    val remainingSections = withResults.secondarySearchSectionsInProgress - result.section
    return withResults.copy(
        recentResultRecencyIndex = recencyIndex,
        secondarySearchSectionsInProgress = remainingSections,
        isSecondarySearchInProgress = remainingSections.isNotEmpty(),
    )
}

/** Clears secondary results and the staged app results (the query was cleared). Keeps web suggestions. */
internal fun SearchResultsState.withoutSecondaryResultsAndStaged(): SearchResultsState =
    withoutSecondaryResults().copy(
        webSuggestions = webSuggestions,
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        searchResults = emptyList(),
        pendingSearchResults = null,
    )

/** No secondary search will complete: publish any staged app results now. */
internal fun SearchResultsState.flushSecondarySearchIdle(): SearchResultsState =
    copy(
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        webSuggestionsLoading = false,
        searchResults = pendingSearchResults ?: searchResults,
        pendingSearchResults = null,
    )

/** Ends a secondary search, publishing staged app results together with the secondary ones. */
internal fun SearchResultsState.finishSecondarySearch(
    recencyIndex: RecentResultRankingUtils.RecencyIndex,
    clearWebSuggestions: Boolean,
): SearchResultsState {
    val needsClearSuggestions = clearWebSuggestions && (webSuggestions.isNotEmpty() || webSuggestionsLoading)
    val needsCopy =
        recentResultRecencyIndex != recencyIndex ||
            isSecondarySearchInProgress ||
            secondarySearchSectionsInProgress.isNotEmpty() ||
            pendingSearchResults != null ||
            needsClearSuggestions
    if (!needsCopy) return this
    return copy(
        recentResultRecencyIndex = recencyIndex,
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        searchResults = pendingSearchResults ?: searchResults,
        pendingSearchResults = null,
        webSuggestions = if (clearWebSuggestions) emptyList() else webSuggestions,
        webSuggestionsLoading = if (clearWebSuggestions) false else webSuggestionsLoading,
    )
}

/** Clears web suggestions, returning the same instance when there is nothing to clear. */
internal fun SearchResultsState.withoutWebSuggestions(): SearchResultsState =
    if (webSuggestions.isEmpty() && !webSuggestionsLoading) {
        this
    } else {
        copy(webSuggestions = emptyList(), webSuggestionsLoading = false)
    }
