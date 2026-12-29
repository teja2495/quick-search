package com.tk.quicksearch.search.core

internal class SearchVisibilityStateResolver {
    fun apply(state: SearchUiState): SearchUiState =
        state.copy(
            screenState = computeScreenVisibilityState(state.query, state.recentApps, state.pinnedApps, state.hasUsagePermission, state.appFolders, state.isInitializing, state.isLoading, state.errorMessage),
            appsSectionState = computeAppsSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.isInitializing, state.isLoading, state.recentApps, state.pinnedApps, state.appFolders, state.pinnedAppShortcutsInAppGrid && state.pinnedAppShortcuts.isNotEmpty(), state.showAllAppsButton, state.allApps, state.searchResults),
            appShortcutsSectionState = computeAppShortcutsSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.appShortcutResults, state.pinnedAppShortcuts),
            contactsSectionState = computeContactsSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.hasContactPermission, state.contactResults, state.pinnedContacts),
            filesSectionState = computeFilesSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.hasFilePermission, state.fileResults, state.pinnedFiles),
            settingsSectionState = computeSettingsSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.appSettingResults, state.pinnedSettings, state.settingResults),
            calendarSectionState = computeCalendarSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.hasCalendarPermission, state.calendarEvents, state.todayCalendarEvents, state.pinnedCalendarEvents),
            remindersSectionState = computeRemindersSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.reminderResults, state.pinnedReminders),
            notesSectionState = computeNotesSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.noteResults, state.pinnedNotes),
            bookmarksSectionState = computeBookmarksSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.bookmarkResults),
            notedSectionState = computeNotedSectionVisibility(state.query, state.detectedAliasSearchSection, state.disabledSections, state.notedResults),
            searchEnginesState = computeSearchEnginesVisibility(state.detectedShortcutTarget, state.detectedAliasSearchSection, state.isSearchEngineCompactMode),
        )

    /**
     * Resolves all section visibility states directly onto [SearchResultsState] without building
     * intermediate 200-field [SearchUiState] copies on every keystroke.
     */
    fun applyToResults(
        results: SearchResultsState,
        permissions: SearchPermissionState,
        features: SearchFeatureState,
        config: SearchUiConfigState,
    ): SearchResultsState {
        val query = results.query
        val aliasSection = results.detectedAliasSearchSection
        val disabled = features.disabledSections
        val screenState =
            computeScreenVisibilityState(
                query = query,
                recentApps = results.recentApps,
                pinnedApps = results.pinnedApps,
                hasUsagePermission = permissions.hasUsagePermission,
                appFolders = features.appFolders,
                isInitializing = config.isInitializing,
                isLoading = config.isLoading,
                errorMessage = config.errorMessage,
            )
        val appsSectionState =
            computeAppsSectionVisibility(
                query = query,
                detectedAliasSearchSection = aliasSection,
                disabledSections = disabled,
                isInitializing = config.isInitializing,
                isLoading = config.isLoading,
                recentApps = results.recentApps,
                pinnedApps = results.pinnedApps,
                appFolders = features.appFolders,
                hasPinnedGridShortcuts = features.pinnedAppShortcutsInAppGrid && results.pinnedAppShortcuts.isNotEmpty(),
                showAllAppsButton = config.showAllAppsButton,
                allApps = results.allApps,
                searchResults = results.searchResults,
            )
        val appShortcutsSectionState =
            computeAppShortcutsSectionVisibility(query, aliasSection, disabled, results.appShortcutResults, results.pinnedAppShortcuts)
        val contactsSectionState =
            computeContactsSectionVisibility(query, aliasSection, disabled, permissions.hasContactPermission, results.contactResults, results.pinnedContacts)
        val filesSectionState =
            computeFilesSectionVisibility(query, aliasSection, disabled, permissions.hasFilePermission, results.fileResults, results.pinnedFiles)
        val settingsSectionState =
            computeSettingsSectionVisibility(query, aliasSection, disabled, results.appSettingResults, results.pinnedSettings, results.settingResults)
        val calendarSectionState =
            computeCalendarSectionVisibility(query, aliasSection, disabled, permissions.hasCalendarPermission, results.calendarEvents, results.todayCalendarEvents, results.pinnedCalendarEvents)
        val remindersSectionState =
            computeRemindersSectionVisibility(query, aliasSection, disabled, results.reminderResults, results.pinnedReminders)
        val notesSectionState =
            computeNotesSectionVisibility(query, aliasSection, disabled, results.noteResults, results.pinnedNotes)
        val bookmarksSectionState =
            computeBookmarksSectionVisibility(query, aliasSection, disabled, results.bookmarkResults)
        val notedSectionState =
            computeNotedSectionVisibility(query, aliasSection, disabled, results.notedResults)
        val searchEnginesState =
            computeSearchEnginesVisibility(results.detectedShortcutTarget, aliasSection, features.isSearchEngineCompactMode)

        if (
            screenState == results.screenState &&
            appsSectionState == results.appsSectionState &&
            appShortcutsSectionState == results.appShortcutsSectionState &&
            contactsSectionState == results.contactsSectionState &&
            filesSectionState == results.filesSectionState &&
            settingsSectionState == results.settingsSectionState &&
            calendarSectionState == results.calendarSectionState &&
            remindersSectionState == results.remindersSectionState &&
            notesSectionState == results.notesSectionState &&
            bookmarksSectionState == results.bookmarksSectionState &&
            notedSectionState == results.notedSectionState &&
            searchEnginesState == results.searchEnginesState
        ) {
            return results
        }

        return results.copy(
            screenState = screenState,
            appsSectionState = appsSectionState,
            appShortcutsSectionState = appShortcutsSectionState,
            contactsSectionState = contactsSectionState,
            filesSectionState = filesSectionState,
            settingsSectionState = settingsSectionState,
            calendarSectionState = calendarSectionState,
            remindersSectionState = remindersSectionState,
            notesSectionState = notesSectionState,
            bookmarksSectionState = bookmarksSectionState,
            notedSectionState = notedSectionState,
            searchEnginesState = searchEnginesState,
        )
    }

    private fun computeScreenVisibilityState(
        query: String,
        recentApps: List<com.tk.quicksearch.search.models.AppInfo>,
        pinnedApps: List<com.tk.quicksearch.search.models.AppInfo>,
        hasUsagePermission: Boolean,
        appFolders: List<com.tk.quicksearch.search.folders.AppFolder>,
        isInitializing: Boolean,
        isLoading: Boolean,
        errorMessage: String?,
    ): ScreenVisibilityState =
        when {
            isInitializing -> ScreenVisibilityState.Initializing
            isLoading -> ScreenVisibilityState.Loading
            errorMessage != null -> ScreenVisibilityState.Error(errorMessage, canRetry = true)
            !hasUsagePermission -> ScreenVisibilityState.NoPermissions
            query.isBlank() &&
                recentApps.isEmpty() &&
                pinnedApps.isEmpty() &&
                appFolders.all { it.inWidgetsPanel } ->
                ScreenVisibilityState.Empty
            else -> ScreenVisibilityState.Content
        }

    private fun computeAppsSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        isInitializing: Boolean,
        isLoading: Boolean,
        recentApps: List<com.tk.quicksearch.search.models.AppInfo>,
        pinnedApps: List<com.tk.quicksearch.search.models.AppInfo>,
        appFolders: List<com.tk.quicksearch.search.folders.AppFolder>,
        hasPinnedGridShortcuts: Boolean,
        showAllAppsButton: Boolean,
        allApps: List<com.tk.quicksearch.search.models.AppInfo>,
        searchResults: List<com.tk.quicksearch.search.models.AppInfo>,
    ): AppsSectionVisibility {
        val sectionEnabled = isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.APPS)

        return when {
            !sectionEnabled -> AppsSectionVisibility.Hidden
            isInitializing || isLoading -> AppsSectionVisibility.Loading
            query.isBlank() -> {
                val hasContent =
                    recentApps.isNotEmpty() ||
                        pinnedApps.isNotEmpty() ||
                        appFolders.any { !it.inWidgetsPanel } ||
                        hasPinnedGridShortcuts ||
                        (showAllAppsButton && allApps.any { it.hasLaunchIntent })
                if (hasContent) {
                    AppsSectionVisibility.ShowingResults(hasPinned = pinnedApps.isNotEmpty())
                } else {
                    AppsSectionVisibility.NoResults
                }
            }
            else -> {
                if (searchResults.isNotEmpty()) {
                    AppsSectionVisibility.ShowingResults(hasPinned = false)
                } else {
                    AppsSectionVisibility.NoResults
                }
            }
        }
    }

    private fun computeAppShortcutsSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        appShortcutResults: List<*>,
        pinnedAppShortcuts: List<*>,
    ): AppShortcutsSectionVisibility {
        if (!isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.APP_SHORTCUTS)) {
            return AppShortcutsSectionVisibility.Hidden
        }
        val hasPinned = pinnedAppShortcuts.isNotEmpty()
        return if (appShortcutResults.isNotEmpty() || hasPinned) {
            AppShortcutsSectionVisibility.ShowingResults(hasPinned = hasPinned)
        } else {
            AppShortcutsSectionVisibility.NoResults
        }
    }

    private fun computeContactsSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        hasContactPermission: Boolean,
        contactResults: List<*>,
        pinnedContacts: List<*>,
    ): ContactsSectionVisibility {
        if (!isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.CONTACTS)) {
            return ContactsSectionVisibility.Hidden
        }
        if (!hasContactPermission) return ContactsSectionVisibility.NoPermission
        val hasPinned = pinnedContacts.isNotEmpty()
        return if (contactResults.isNotEmpty() || hasPinned) {
            ContactsSectionVisibility.ShowingResults(hasPinned = hasPinned)
        } else {
            ContactsSectionVisibility.NoResults
        }
    }

    private fun computeFilesSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        hasFilePermission: Boolean,
        fileResults: List<*>,
        pinnedFiles: List<*>,
    ): FilesSectionVisibility {
        if (!isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.FILES)) {
            return FilesSectionVisibility.Hidden
        }
        if (!hasFilePermission) return FilesSectionVisibility.NoPermission
        val hasPinned = pinnedFiles.isNotEmpty()
        return if (fileResults.isNotEmpty() || hasPinned) {
            FilesSectionVisibility.ShowingResults(hasPinned = hasPinned)
        } else {
            FilesSectionVisibility.NoResults
        }
    }

    private fun computeSettingsSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        appSettingResults: List<*>,
        pinnedSettings: List<*>,
        settingResults: List<*>,
    ): SettingsSectionVisibility {
        val hasPinned = pinnedSettings.isNotEmpty()
        if (appSettingResults.isNotEmpty()) return SettingsSectionVisibility.ShowingResults(hasPinned = hasPinned)
        if (!isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.SETTINGS)) {
            return SettingsSectionVisibility.Hidden
        }
        return if (settingResults.isNotEmpty() || hasPinned) {
            SettingsSectionVisibility.ShowingResults(hasPinned = hasPinned)
        } else {
            SettingsSectionVisibility.NoResults
        }
    }

    private fun computeCalendarSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        hasCalendarPermission: Boolean,
        calendarEvents: List<*>,
        todayCalendarEvents: List<*>,
        pinnedCalendarEvents: List<*>,
    ): CalendarSectionVisibility {
        if (!isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.CALENDAR)) {
            return CalendarSectionVisibility.Hidden
        }
        if (!hasCalendarPermission) return CalendarSectionVisibility.NoPermission
        val hasResults = calendarEvents.isNotEmpty() || (query.isBlank() && todayCalendarEvents.isNotEmpty())
        val hasPinned = pinnedCalendarEvents.isNotEmpty()
        return if (hasResults || hasPinned) {
            CalendarSectionVisibility.ShowingResults(hasPinned = hasPinned)
        } else {
            CalendarSectionVisibility.NoResults
        }
    }

    private fun computeRemindersSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        reminderResults: List<*>,
        pinnedReminders: List<*>,
    ): RemindersSectionVisibility {
        if (!isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.REMINDERS)) {
            return RemindersSectionVisibility.Hidden
        }
        val hasPinned = pinnedReminders.isNotEmpty()
        return if (reminderResults.isNotEmpty() || hasPinned) {
            RemindersSectionVisibility.ShowingResults(hasPinned = hasPinned)
        } else {
            RemindersSectionVisibility.NoResults
        }
    }

    private fun computeBookmarksSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        bookmarkResults: List<*>,
    ): BookmarksSectionVisibility =
        when {
            !isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.BOOKMARKS) ->
                BookmarksSectionVisibility.Hidden
            bookmarkResults.isNotEmpty() -> BookmarksSectionVisibility.ShowingResults
            else -> BookmarksSectionVisibility.NoResults
        }

    private fun computeNotedSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        notedResults: List<*>,
    ): NotedSectionVisibility =
        when {
            !isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.NOTED) ->
                NotedSectionVisibility.Hidden
            notedResults.isNotEmpty() -> NotedSectionVisibility.ShowingResults
            else -> NotedSectionVisibility.NoResults
        }

    private fun computeNotesSectionVisibility(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        noteResults: List<*>,
        pinnedNotes: List<*>,
    ): NotesSectionVisibility {
        if (!isSectionEnabledForCurrentQuery(query, detectedAliasSearchSection, disabledSections, SearchSection.NOTES)) {
            return NotesSectionVisibility.Hidden
        }
        val hasPinned = pinnedNotes.isNotEmpty()
        return if (noteResults.isNotEmpty() || hasPinned) {
            NotesSectionVisibility.ShowingResults(hasPinned = hasPinned)
        } else {
            NotesSectionVisibility.NoResults
        }
    }

    private fun computeSearchEnginesVisibility(
        detectedShortcutTarget: SearchTarget?,
        detectedAliasSearchSection: SearchSection?,
        isSearchEngineCompactMode: Boolean,
    ): SearchEnginesVisibility =
        when {
            detectedShortcutTarget != null -> SearchEnginesVisibility.ShortcutDetected(detectedShortcutTarget)
            detectedAliasSearchSection != null -> SearchEnginesVisibility.Hidden
            isSearchEngineCompactMode -> SearchEnginesVisibility.Compact
            else -> SearchEnginesVisibility.Hidden
        }

    private fun isSectionEnabledForCurrentQuery(
        query: String,
        detectedAliasSearchSection: SearchSection?,
        disabledSections: Set<SearchSection>,
        section: SearchSection,
    ): Boolean {
        if (detectedAliasSearchSection == section) return true
        if (query.isBlank()) return true
        return section !in disabledSections
    }
}
