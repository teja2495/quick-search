package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.search.core.*
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.folders.homeFolders
import com.tk.quicksearch.search.folders.resolveAppFolders
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.util.getAppGridColumns

/** Enum representing which section is currently expanded. */
enum class ExpandedSection {
    NONE,
    APP_SHORTCUTS,
    CONTACTS,
    FILES,
    SETTINGS,
    APP_SETTINGS,
    CALENDAR,
    REMINDERS,
    BOOKMARKS,
    NOTES,
}

/** Constants for search screen layout. */
internal object SearchScreenConstants {
    const val INITIAL_RESULT_COUNT = 1
    const val ROW_COUNT = 2
    val EXPANDED_CARD_MAX_HEIGHT = 600.dp
}

/** Data class holding all derived state calculations. */
internal data class DerivedState(
    val isSearching: Boolean,
    val hasPinnedContacts: Boolean,
    val hasPinnedFiles: Boolean,
    val hasPinnedSettings: Boolean,
    val hasPinnedCalendarEvents: Boolean,
    val hasPinnedNotes: Boolean,
    val hasPinnedReminders: Boolean,
    val hasPinnedAppShortcuts: Boolean,
    val visibleRowCount: Int,
    val visibleAppLimit: Int,
    val displayApps: List<AppInfo>,
    val pinnedAndRecentApps: List<AppInfo>,
    val keyboardRecentApps: List<AppInfo>,
    val newOrUpdatedApps: List<AppInfo>,
    val mostUsedApps: List<AppInfo>,
    val pinnedPackageNames: Set<String>,
    val pinnedSettingIds: Set<String>,
    val pinnedAppShortcutIds: Set<String>,
    val hasAppResults: Boolean,
    /** See [hasPinnedGridItemsBesidesApps]. */
    val hasPinnedGridItemsBesidesApps: Boolean,
    val hasContactResults: Boolean,
    val hasFileResults: Boolean,
    val hasSettingResults: Boolean,
    val hasAppSettingResults: Boolean,
    val hasAppShortcutResults: Boolean,
    val hasCalendarResults: Boolean,
    val hasNoteResults: Boolean,
    val hasReminderResults: Boolean,
    val hasBookmarkResults: Boolean,
    val hasNotedResults: Boolean,
    val pinnedContactIds: Set<Long>,
    val pinnedFileUris: Set<String>,
    val hasMultipleExpandableSections: Boolean,
    val orderedSections: List<SearchSection>,
    val shouldShowApps: Boolean,
    val shouldShowContacts: Boolean,
    val shouldShowFiles: Boolean,
    val shouldShowSettings: Boolean,
    val shouldShowCalendar: Boolean,
    val shouldShowNotes: Boolean,
    val shouldShowReminders: Boolean,
    val shouldShowBookmarks: Boolean,
    val shouldShowAppShortcuts: Boolean,
)

/** Calculates all derived state from SearchUiState. */
@Composable
internal fun rememberDerivedState(state: SearchUiState): DerivedState {
    val isSearching = state.query.isNotBlank()
    val hasPinnedContacts = state.pinnedContacts.isNotEmpty() && state.hasContactPermission
    val hasPinnedFiles = state.pinnedFiles.isNotEmpty() && state.hasFilePermission
    val hasPinnedSettings = state.pinnedSettings.isNotEmpty()
    val hasPinnedCalendarEvents = state.pinnedCalendarEvents.isNotEmpty() && state.hasCalendarPermission
    val hasPinnedNotes = state.pinnedNotes.isNotEmpty()
    val hasPinnedReminders = state.pinnedReminders.isNotEmpty()
    // Pinned shortcuts shown in the app grid do not also render as a pinned section.
    val hasPinnedAppShortcuts =
        state.pinnedAppShortcuts.isNotEmpty() && !state.pinnedAppShortcutsInAppGrid
    val columns = getAppGridColumns(state.appGridColumns)
    val visibleRowCount =
        if (isSearching) {
            state.appResultRowCount
        } else {
            SearchScreenConstants.ROW_COUNT
        }
    // Load a large number of apps to ensure the grid is always filled
    val visibleAppLimit = visibleRowCount * columns

    val displayApps =
        remember(
            state.query,
            state.recentApps,
            state.searchResults,
            state.pinnedApps,
            visibleAppLimit,
        ) {
            if (!isSearching) {
                val pinnedPackages = state.pinnedApps.map { it.launchCountKey() }.toSet()
                (
                    state.pinnedApps +
                        state.recentApps.filterNot {
                            pinnedPackages.contains(it.launchCountKey())
                        }
                ).take(visibleAppLimit)
            } else {
                state.searchResults.take(visibleAppLimit)
            }
        }
    val pinnedAndRecentApps =
        remember(state.recentApps, state.pinnedApps, visibleAppLimit) {
            state.recentApps.take(visibleAppLimit)
        }
    val keyboardRecentApps =
        remember(state.keyboardRecentApps, visibleAppLimit) {
            state.keyboardRecentApps.take(visibleAppLimit)
        }
    val newOrUpdatedApps =
        remember(state.newOrUpdatedApps, visibleAppLimit) {
            state.newOrUpdatedApps.take(visibleAppLimit)
        }
    val mostUsedApps =
        remember(state.mostUsedApps, visibleAppLimit) {
            state.mostUsedApps.take(visibleAppLimit)
        }

    val pinnedPackageNames =
        remember(state.pinnedApps) { state.pinnedApps.map { it.launchCountKey() }.toSet() }
    val hasAppResults = displayApps.isNotEmpty()
    // Only matters while no app would show the grid anyway, so the folders are resolved only then.
    val hasPinnedGridItemsBesidesApps =
        !isSearching &&
            !hasAppResults &&
            remember(
                state.pinnedAppShortcutsInAppGrid,
                state.pinnedAppShortcuts,
                state.appFolders,
                state.allApps,
                state.suggestionExcludedApps,
                state.allAppShortcuts,
                state.disabledAppShortcutIds,
            ) { hasPinnedGridItemsBesidesApps(state) }
    val hasContactResults = state.contactResults.isNotEmpty()
    val hasFileResults = state.fileResults.isNotEmpty()
    val hasSettingResults = state.settingResults.isNotEmpty()
    val hasAppSettingResults = state.appSettingResults.isNotEmpty()
    val hasAppShortcutResults = state.appShortcutResults.isNotEmpty()
    val hasCalendarResults = state.calendarEvents.isNotEmpty() ||
        (!isSearching && state.todayCalendarEvents.isNotEmpty())
    val hasNoteResults = state.noteResults.isNotEmpty()
    val hasReminderResults = state.reminderResults.isNotEmpty()
    val hasBookmarkResults = state.bookmarkResults.isNotEmpty()
    val hasNotedResults = state.notedResults.isNotEmpty()
    val pinnedContactIds =
        remember(state.pinnedContacts) { state.pinnedContacts.map { it.contactId }.toSet() }
    val pinnedFileUris =
        remember(state.pinnedFiles) { state.pinnedFiles.map { it.uri.toString() }.toSet() }
    val pinnedSettingIds =
        remember(state.pinnedSettings) { state.pinnedSettings.map { it.id }.toSet() }
    val pinnedAppShortcutIds =
        remember(state.pinnedAppShortcuts) {
            state.pinnedAppShortcuts.map { shortcutKey(it) }.toSet()
        }
    val hasMultipleExpandableSections =
        listOf(
            hasContactResults,
            hasFileResults,
            hasSettingResults || hasAppSettingResults,
            hasCalendarResults,
            hasReminderResults,
            hasBookmarkResults,
            hasNotedResults,
            hasNoteResults,
            hasAppShortcutResults,
        )
            .count { it } > 1

    val orderedSections =
        remember(
            isSearching,
            state.disabledSections,
            state.detectedAliasSearchSection,
            hasAppSettingResults,
        ) {
            ItemPriorityConfig.getSearchResultsPriority().filter { section ->
                !isSearching ||
                    section !in state.disabledSections ||
                    state.detectedAliasSearchSection == section ||
                    (section == SearchSection.SETTINGS && hasAppSettingResults) ||
                    section == SearchSection.NOTES
            }
        }

    val isAppsSectionEnabledForCurrentQuery =
        !isSearching ||
            SearchSection.APPS !in state.disabledSections ||
            state.detectedAliasSearchSection == SearchSection.APPS
    val shouldShowApps =
        isAppsSectionEnabledForCurrentQuery &&
            (hasAppResults || hasPinnedGridItemsBesidesApps ||
                (!isSearching && state.showAllAppsButton && state.allApps.any { it.hasLaunchIntent }))
    val shouldShowAppShortcuts =
        (
            !isSearching ||
                SearchSection.APP_SHORTCUTS !in state.disabledSections ||
                state.detectedAliasSearchSection == SearchSection.APP_SHORTCUTS
        ) &&
            (hasAppShortcutResults || hasPinnedAppShortcuts)
    val shouldShowContacts =
        (
            !isSearching ||
                SearchSection.CONTACTS !in state.disabledSections ||
                state.detectedAliasSearchSection == SearchSection.CONTACTS
        ) &&
            (!state.hasContactPermission || hasContactResults || hasPinnedContacts)
    val shouldShowFiles =
        (
            !isSearching ||
                SearchSection.FILES !in state.disabledSections ||
                state.detectedAliasSearchSection == SearchSection.FILES
        ) &&
            (!state.hasFilePermission || hasFileResults || hasPinnedFiles)
    val shouldShowSettings =
        hasAppSettingResults ||
            (
            !isSearching ||
                SearchSection.SETTINGS !in state.disabledSections ||
                state.detectedAliasSearchSection == SearchSection.SETTINGS
        ) &&
            (hasSettingResults || hasPinnedSettings)
    val shouldShowCalendar =
        (
            !isSearching ||
                SearchSection.CALENDAR !in state.disabledSections ||
                state.detectedAliasSearchSection == SearchSection.CALENDAR
        ) &&
            (!state.hasCalendarPermission || hasCalendarResults || hasPinnedCalendarEvents)
    val shouldShowNotes =
            (
            !isSearching ||
                SearchSection.NOTES !in state.disabledSections ||
                state.detectedAliasSearchSection == SearchSection.NOTES
        ) &&
            (hasNoteResults || hasPinnedNotes)
    val shouldShowReminders =
        (
            !isSearching ||
                SearchSection.REMINDERS !in state.disabledSections ||
                state.detectedAliasSearchSection == SearchSection.REMINDERS
        ) &&
            (hasReminderResults || hasPinnedReminders)
    val shouldShowBookmarks =
        isSearching &&
            (
                SearchSection.BOOKMARKS !in state.disabledSections ||
                    state.detectedAliasSearchSection == SearchSection.BOOKMARKS
            ) &&
            hasBookmarkResults

    return DerivedState(
        isSearching = isSearching,
        hasPinnedContacts = hasPinnedContacts,
        hasPinnedFiles = hasPinnedFiles,
        hasPinnedSettings = hasPinnedSettings,
        hasPinnedCalendarEvents = hasPinnedCalendarEvents,
        hasPinnedNotes = hasPinnedNotes,
        hasPinnedReminders = hasPinnedReminders,
        hasPinnedAppShortcuts = hasPinnedAppShortcuts,
        visibleRowCount = visibleRowCount,
        visibleAppLimit = visibleAppLimit,
        displayApps = displayApps,
        pinnedAndRecentApps = pinnedAndRecentApps,
        keyboardRecentApps = keyboardRecentApps,
        newOrUpdatedApps = newOrUpdatedApps,
        mostUsedApps = mostUsedApps,
        pinnedPackageNames = pinnedPackageNames,
        pinnedSettingIds = pinnedSettingIds,
        pinnedAppShortcutIds = pinnedAppShortcutIds,
        hasAppResults = hasAppResults,
        hasPinnedGridItemsBesidesApps = hasPinnedGridItemsBesidesApps,
        hasContactResults = hasContactResults,
        hasFileResults = hasFileResults,
        hasSettingResults = hasSettingResults,
        hasAppSettingResults = hasAppSettingResults,
        hasAppShortcutResults = hasAppShortcutResults,
        hasCalendarResults = hasCalendarResults,
        hasNoteResults = hasNoteResults,
        hasReminderResults = hasReminderResults,
        hasBookmarkResults = hasBookmarkResults,
        hasNotedResults = hasNotedResults,
        pinnedContactIds = pinnedContactIds,
        pinnedFileUris = pinnedFileUris,
        hasMultipleExpandableSections = hasMultipleExpandableSections,
        orderedSections = orderedSections,
        shouldShowApps = shouldShowApps,
        shouldShowContacts = shouldShowContacts,
        shouldShowFiles = shouldShowFiles,
        shouldShowSettings = shouldShowSettings,
        shouldShowCalendar = shouldShowCalendar,
        shouldShowNotes = shouldShowNotes,
        shouldShowReminders = shouldShowReminders,
        shouldShowBookmarks = shouldShowBookmarks,
        shouldShowAppShortcuts = shouldShowAppShortcuts,
    )
}

/**
 * Whether the Home app grid has pinned folders or shortcuts to show. Folder members are not in
 * [SearchUiState.pinnedApps], so the grid can have content while there are no apps to list.
 */
internal fun hasPinnedGridItemsBesidesApps(state: SearchUiState): Boolean {
    if (state.pinnedAppShortcutsInAppGrid && state.pinnedAppShortcuts.isNotEmpty()) return true
    val folders = state.appFolders.homeFolders()
    if (folders.isEmpty()) return false
    val excludedKeys = state.suggestionExcludedApps.mapTo(HashSet()) { it.launchCountKey() }
    val apps = state.allApps.filter { it.hasLaunchIntent && it.launchCountKey() !in excludedKeys }
    return resolveAppFolders(folders, apps, state.allAppShortcuts, state.disabledAppShortcutIds).isNotEmpty()
}
