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

internal fun SearchResultsState.withSecondarySectionResult(
    result: UnifiedSectionSearchResult,
    recencyIndex: RecentResultRankingUtils.RecencyIndex,
): SearchResultsState {
    val remainingSections = secondarySearchSectionsInProgress - result.section
    val inProgress = remainingSections.isNotEmpty()
    return when (result) {
        is UnifiedSectionSearchResult.Contacts ->
            copy(
                contactResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.Files ->
            copy(
                fileResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.Settings ->
            copy(
                settingResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.Calendar ->
            copy(
                calendarEvents = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.Reminders ->
            copy(
                reminderResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.Bookmarks ->
            copy(
                bookmarkResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.Notes ->
            copy(
                noteResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.Noted ->
            copy(
                notedResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.AppSettings ->
            copy(
                appSettingResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
        is UnifiedSectionSearchResult.AppShortcuts ->
            copy(
                appShortcutResults = result.results,
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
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
            }.copy(
                recentResultRecencyIndex = recencyIndex,
                secondarySearchSectionsInProgress = remainingSections,
                isSecondarySearchInProgress = inProgress,
            )
    }
}

internal fun SearchResultsState.withoutSecondaryResultsAndStaged(): SearchResultsState =
    copy(
        contactResults = emptyList(),
        fileResults = emptyList(),
        settingResults = emptyList(),
        calendarEvents = emptyList(),
        reminderResults = emptyList(),
        bookmarkResults = emptyList(),
        notedResults = emptyList(),
        noteResults = emptyList(),
        appSettingResults = emptyList(),
        appShortcutResults = emptyList(),
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        webSuggestionsLoading = false,
        searchResults = emptyList(),
        pendingSearchResults = null,
    )

internal fun SearchResultsState.flushSecondarySearchIdle(): SearchResultsState =
    copy(
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        webSuggestionsLoading = false,
        searchResults = pendingSearchResults ?: searchResults,
        pendingSearchResults = null,
    )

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

internal fun SearchUiState.withoutSecondaryResultsAndStaged(): SearchUiState =
    copy(
        contactResults = emptyList(),
        fileResults = emptyList(),
        settingResults = emptyList(),
        calendarEvents = emptyList(),
        reminderResults = emptyList(),
        bookmarkResults = emptyList(),
        notedResults = emptyList(),
        noteResults = emptyList(),
        appSettingResults = emptyList(),
        appShortcutResults = emptyList(),
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        webSuggestionsLoading = false,
        searchResults = emptyList(),
        pendingSearchResults = null,
    )

internal fun SearchUiState.flushSecondarySearchIdle(): SearchUiState =
    copy(
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        webSuggestionsLoading = false,
        searchResults = pendingSearchResults ?: searchResults,
        pendingSearchResults = null,
    )

internal fun SearchUiState.finishSecondarySearch(
    recencyIndex: RecentResultRankingUtils.RecencyIndex,
    clearWebSuggestions: Boolean,
): SearchUiState =
    copy(
        recentResultRecencyIndex = recencyIndex,
        isSecondarySearchInProgress = false,
        secondarySearchSectionsInProgress = emptySet(),
        searchResults = pendingSearchResults ?: searchResults,
        pendingSearchResults = null,
        webSuggestions = if (clearWebSuggestions) emptyList() else webSuggestions,
        webSuggestionsLoading = if (clearWebSuggestions) false else webSuggestionsLoading,
    )

internal fun SearchUiState.prepareForSecondarySearch(
    pendingSections: Set<SearchSection>,
): SearchUiState =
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

internal fun SearchUiState.withSecondarySectionResult(
    result: UnifiedSectionSearchResult,
    recencyIndex: RecentResultRankingUtils.RecencyIndex,
): SearchUiState {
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
