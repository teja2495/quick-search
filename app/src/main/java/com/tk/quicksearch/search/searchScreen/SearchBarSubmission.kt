package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SectionRenderParams
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.noted.NotedToDoListAlias
import com.tk.quicksearch.shared.util.isLikelyWebUrl
import com.tk.quicksearch.searchEngines.defaultBrowserTarget
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState

internal fun submitSearchBarAction(
    state: SearchUiState,
    renderingState: SectionRenderingState,
    isNonSubmittableSuggestionsTab: Boolean,
    isOtherSearchResultVisible: Boolean,
    enabledTargets: List<SearchTarget>,
    onSearchTargetClick: (String, SearchTarget) -> Unit,
    isQuickSearchHelpQuery: Boolean,
    onQuickSearchHelpClick: () -> Unit,
    showCurrencyConverterSearchCard: Boolean,
    onCurrencyConversionClick: () -> Unit,
    showDictionarySearchCard: Boolean,
    onDictionarySearchClick: () -> Unit,
    showWeatherSearchCard: Boolean,
    onWeatherSearchClick: () -> Unit,
    showPlaceFinderSearchCard: Boolean,
    onPlaceFinderClick: () -> Unit,
    /** Null unless an extension's alias is active with something typed. */
    onExtensionSearch: (() -> Unit)?,
    /** Null unless the query is a phrase asking for a notification summary. */
    onNotificationSummary: (() -> Unit)?,
    showCustomToolSearchCard: Boolean,
    onCustomToolSearchClick: () -> Unit,
    showTaskerIntentCard: Boolean,
    onTaskerIntentClick: () -> Unit,
    showWorldClockSearchCard: Boolean,
    /** Shows the world clock card; false when the query names no known place. */
    onWorldClockSearchClick: () -> Boolean,
    firstSubmittableGridApp: com.tk.quicksearch.search.models.AppInfo?,
    onAppClick: (com.tk.quicksearch.search.models.AppInfo) -> Unit,
    shouldSubmitTopMatch: Boolean,
    topMatchesForSubmit: List<TopMatchItem>,
    selectedTopMatchIndex: Int?,
    topMatchSubmitParams: SectionRenderParams,
    openMatchingTrigger: (String) -> Boolean,
    onQueryChanged: (String) -> Unit,
    appShortcutsParams: AppShortcutsSectionParams,
    contactsParams: ContactsSectionParams,
    filesParams: FilesSectionParams,
    settingsParams: SettingsSectionParams,
    calendarParams: CalendarSectionParams,
    notesParams: NotesSectionParams,
    isCalculatorMode: Boolean,
    suffixAliasMatchIgnoringTrailingSpace: Pair<String, SearchTarget>?,
    context: android.content.Context,
): Boolean {

                    if (isNonSubmittableSuggestionsTab) {
                        return true
                    }
                    if (isOtherSearchResultVisible && !state.topMatchesEnabled) {
                        return true
                    }
                    // The to-do list is on screen; what the query matched is hidden behind it.
                    if (NotedToDoListAlias.isShowing(state.query)) {
                        return true // keep keyboard open
                    }
                    // An explicit @help question is never meant for a web search engine.
                    if (isQuickSearchHelpQuery) {
                        if (state.QuickAnswerState.status == QuickAnswerStatus.Idle) onQuickSearchHelpClick()
                        return true // keep keyboard open
                    }

                    if (!state.openTopResultUsingKeyboardEnabled) {
                        val query = state.query.trim()
                        enabledTargets.firstOrNull()?.let { target ->
                            if (query.isNotBlank()) onSearchTargetClick(query, target)
                        }
                        return false
                    }

                    // Tool prompt cards take priority: Done triggers the card action.
                    // When no card is visible, fall through to the search engine.
                    if (showCurrencyConverterSearchCard) {
                        onCurrencyConversionClick()
                        return true // keep keyboard open
                    }
                    if (showDictionarySearchCard) {
                        onDictionarySearchClick()
                        return true // keep keyboard open
                    }
                    if (showWeatherSearchCard) {
                        onWeatherSearchClick()
                        return true
                    }
                    if (showPlaceFinderSearchCard) {
                        onPlaceFinderClick()
                        return true
                    }
                    if (onExtensionSearch != null) {
                        onExtensionSearch()
                        return true
                    }
                    if (onNotificationSummary != null) {
                        onNotificationSummary()
                        return true
                    }
                    if (showCustomToolSearchCard) {
                        onCustomToolSearchClick()
                        return true // keep keyboard open
                    }
                    if (showTaskerIntentCard) {
                        onTaskerIntentClick()
                        return true
                    }
                    // An unknown place falls through and is searched like any other query.
                    if (showWorldClockSearchCard && onWorldClockSearchClick()) {
                        return true // keep keyboard open
                    }

                    // Top Matches show above everything else, so Done opens the highlighted match.
                    if (shouldSubmitTopMatch) {
                        openTopMatch(
                                item = topMatchesForSubmit.getOrNull(selectedTopMatchIndex ?: 0) ?: topMatchesForSubmit.first(),
                                params = topMatchSubmitParams,
                        )?.let { keepKeyboardOpen ->
                            return keepKeyboardOpen
                        }
                    }

                    // Without settled Top Matches, the app grid is the primary result surface.
                    val firstApp = firstSubmittableGridApp
                    if (firstApp != null) {
                        onAppClick(firstApp)
                        return false
                    }

                    val trimmedQuery = state.query.trim()
                    if (openMatchingTrigger(state.query)) {
                        return false
                    }

                    val isUrlQuery = isLikelyWebUrl(trimmedQuery)

                    // If query has trailing/leading spaces, trim it first
                    if (state.query != trimmedQuery) {
                        onQueryChanged(trimmedQuery)
                    }

                    if (isUrlQuery && trimmedQuery.isNotBlank()) {
                        val defaultBrowserPackage = state.defaultBrowserPackage
                        val browserTarget =
                                defaultBrowserTarget(state.searchTargetsOrder, defaultBrowserPackage)
                        if (browserTarget != null) {
                            onSearchTargetClick(trimmedQuery, browserTarget)
                            return false
                        }
                    }

                    openFirstSectionResult(
                        renderingState = renderingState,
                        appShortcutsParams = appShortcutsParams,
                        contactsParams = contactsParams,
                        filesParams = filesParams,
                        settingsParams = settingsParams,
                        calendarParams = calendarParams,
                        notesParams = notesParams,
                    )?.let { keepKeyboardOpen ->
                        return keepKeyboardOpen
                    }

                    // Check if a shortcut is detected
                    if (isCalculatorMode) {
                        return false
                    } else if (state.detectedShortcutTarget != null) {
                        // Query already has shortcut stripped by ViewModel when
                        // shortcut-at-start is detected
                        onSearchTargetClick(trimmedQuery, state.detectedShortcutTarget)
                    } else {
                        val shouldResolveSuffixAliasOnDone =
                                state.isAliasSuffixEnabled &&
                                        state.isAliasTriggerAfterSpaceEnabled &&
                                        state.query.lastOrNull()?.isWhitespace() == false
                        if (shouldResolveSuffixAliasOnDone) {
                            val suffixAliasMatch = suffixAliasMatchIgnoringTrailingSpace
                            if (suffixAliasMatch != null) {
                                val aliasQuery = suffixAliasMatch.first.trim()
                                if (aliasQuery.isNotBlank()) {
                                    onQueryChanged(aliasQuery)
                                    onSearchTargetClick(aliasQuery, suffixAliasMatch.second)
                                    return false
                                }
                            }
                        }
                        val primaryTarget = enabledTargets.firstOrNull()
                        if (primaryTarget != null && trimmedQuery.isNotBlank()) {
                            onSearchTargetClick(trimmedQuery, primaryTarget)
                        }
                    }
                    return false
}

/**
 * Opens the first result below the app grid, in the order Enter checks the sections. Returns whether
 * to keep the keyboard open, or null when there was nothing to open.
 */
internal fun openFirstSectionResult(
    renderingState: SectionRenderingState,
    appShortcutsParams: AppShortcutsSectionParams,
    contactsParams: ContactsSectionParams,
    filesParams: FilesSectionParams,
    settingsParams: SettingsSectionParams,
    calendarParams: CalendarSectionParams,
    notesParams: NotesSectionParams,
    allowSettingToggles: Boolean = true,
): Boolean? {
    val firstAppShortcut = renderingState.appShortcutResults.firstOrNull()
    if (firstAppShortcut != null) {
        appShortcutsParams.onShortcutClick(firstAppShortcut)
        return false
    }

    val firstContact = renderingState.contactResults.firstOrNull()
    if (firstContact != null) {
        if (firstContact.hasContactMethods) {
            contactsParams.onShowContactMethods(firstContact)
        } else {
            contactsParams.onContactClick(firstContact)
        }
        return false
    }

    val firstFile = renderingState.fileResults.firstOrNull()
    if (firstFile != null) {
        filesParams.onFileClick(firstFile)
        return false
    }

    val firstSetting = renderingState.settingResults.firstOrNull()
    if (firstSetting != null) {
        settingsParams.onSettingClick(firstSetting)
        return false
    }

    val firstCalendarEvent = renderingState.calendarEvents.firstOrNull()
    if (firstCalendarEvent != null) {
        calendarParams.onEventClick(firstCalendarEvent)
        return false
    }

    val firstNote = renderingState.noteResults.firstOrNull()
    if (firstNote != null) {
        notesParams.onNoteClick(firstNote)
        return false
    }

    val firstAppSetting = renderingState.appSettingResults.firstOrNull()
    if (firstAppSetting != null) {
        if (firstAppSetting.isToggleAction) {
            if (!allowSettingToggles) return null
            val currentValue = settingsParams.isAppSettingToggleChecked(firstAppSetting)
            settingsParams.onAppSettingToggle(firstAppSetting, !currentValue)
            return true // keep keyboard open for toggles
        } else {
            settingsParams.onAppSettingClick(firstAppSetting)
            return false
        }
    }

    return null
}
