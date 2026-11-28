package com.tk.quicksearch.search.core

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
