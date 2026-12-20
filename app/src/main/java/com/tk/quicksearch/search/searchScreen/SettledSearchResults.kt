package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.models.BookmarkInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import kotlinx.coroutines.delay

private const val TOP_MATCH_SETTLE_DEADLINE_MS = 110L
private const val TOP_MATCH_PROVIDER_SETTLE_DEADLINE_MS = 250L

internal class SettledSearchResultsBuffer<T>(private val emptyValue: T) {
    private var settledQuery = ""
    private var settledValue = emptyValue

    fun displayedValue(
        query: String,
        currentValue: T,
        isSearchRefreshing: Boolean,
    ): T {
        if (query.isBlank()) {
            settledQuery = ""
            settledValue = emptyValue
        } else if (!isSearchRefreshing) {
            settledQuery = query
            settledValue = currentValue
        }

        val canReuseSettledValue = queriesAreOnSamePrefixPath(query, settledQuery)
        return if (isSearchRefreshing && !canReuseSettledValue) emptyValue else settledValue
    }
}

private fun queriesAreOnSamePrefixPath(
    first: String,
    second: String,
): Boolean =
    first.isNotBlank() &&
        second.isNotBlank() &&
        (first.startsWith(second, ignoreCase = true) || second.startsWith(first, ignoreCase = true))

internal data class SettledTopMatchesState(
    val matches: List<TopMatchItem> = emptyList(),
    val isReady: Boolean = false,
)

internal class StableTopMatchesBuffer {
    private var activeQuery = ""
    private var state = SettledTopMatchesState()

    /**
     * True only when [displayedValue] will actually consume freshly ranked matches for [query].
     * Callers use this to skip ranking intermediate partial emissions before settle/deadline.
     */
    fun needsMatches(
        query: String,
        isSearchRefreshing: Boolean,
        deadlineReached: Boolean,
    ): Boolean {
        if (query.isBlank()) return false
        if (!isSearchRefreshing) return true
        val isReadyForQuery = query == activeQuery && state.isReady
        return !isReadyForQuery && deadlineReached
    }

    fun displayedValue(
        query: String,
        currentMatches: List<TopMatchItem>,
        isSearchRefreshing: Boolean,
        deadlineReached: Boolean,
        limit: Int,
    ): SettledTopMatchesState {
        if (query.isBlank()) {
            activeQuery = ""
            state = SettledTopMatchesState()
            return state
        }
        if (query != activeQuery) {
            val canReuseSettledMatches = queriesAreOnSamePrefixPath(query, activeQuery)
            activeQuery = query
            state =
                SettledTopMatchesState(
                    matches = if (canReuseSettledMatches) state.matches else emptyList(),
                    isReady = false,
                )
        }

        if (!state.isReady && (!isSearchRefreshing || deadlineReached)) {
            val nextMatches = if (currentMatches.size <= limit) currentMatches else currentMatches.take(limit)
            state = SettledTopMatchesState(nextMatches, isReady = true)
        } else if (state.isReady && !isSearchRefreshing) {
            // The deadline may be reached before slower sources (notably ContactsProvider) return.
            // Once every local search has settled, adopt the final ranked set so a late, stronger
            // match can replace an early result even when the deadline snapshot was already full.
            val nextMatches = if (currentMatches.size <= limit) currentMatches else currentMatches.take(limit)
            if (state.matches !== nextMatches) {
                state = SettledTopMatchesState(nextMatches, isReady = true)
            }
        }
        return state
    }
}

@Composable
internal fun rememberTopMatchDeadlineReached(
    query: String,
    isSearchRefreshing: Boolean,
    isProviderSearchRefreshing: Boolean,
    enabled: Boolean = true,
): Boolean {
    var elapsedMs by remember(query) { mutableStateOf(0L) }
    LaunchedEffect(query, isSearchRefreshing, enabled) {
        if (!enabled || query.isBlank() || !isSearchRefreshing) return@LaunchedEffect
        if (elapsedMs < TOP_MATCH_SETTLE_DEADLINE_MS) {
            delay(TOP_MATCH_SETTLE_DEADLINE_MS - elapsedMs)
            elapsedMs = TOP_MATCH_SETTLE_DEADLINE_MS
        }
        if (elapsedMs < TOP_MATCH_PROVIDER_SETTLE_DEADLINE_MS) {
            delay(TOP_MATCH_PROVIDER_SETTLE_DEADLINE_MS - elapsedMs)
            elapsedMs = TOP_MATCH_PROVIDER_SETTLE_DEADLINE_MS
        }
    }
    val deadlineMs =
        if (isProviderSearchRefreshing) TOP_MATCH_PROVIDER_SETTLE_DEADLINE_MS
        else TOP_MATCH_SETTLE_DEADLINE_MS
    return elapsedMs >= deadlineMs
}

@Composable
internal fun rememberSettledTopMatches(
    query: String,
    currentMatches: List<TopMatchItem>,
    isSearchRefreshing: Boolean,
    isProviderSearchRefreshing: Boolean,
    limit: Int,
): SettledTopMatchesState {
    val deadlineReached =
        rememberTopMatchDeadlineReached(
            query = query,
            isSearchRefreshing = isSearchRefreshing,
            isProviderSearchRefreshing = isProviderSearchRefreshing,
        )
    return remember { StableTopMatchesBuffer() }
        .displayedValue(
            query = query,
            currentMatches = currentMatches,
            isSearchRefreshing = isSearchRefreshing,
            deadlineReached = deadlineReached,
            limit = limit,
        )
}

internal fun TopMatchItem.stableKey(): String =
    when (this) {
        is TopMatchItem.App -> "app:${app.packageName}"
        is TopMatchItem.AppGrid -> "app-grid"
        is TopMatchItem.AppShortcut -> "shortcut:${shortcutKey(shortcut)}"
        is TopMatchItem.Contact -> "contact:${contact.contactId}"
        is TopMatchItem.File -> "file:${file.uri}"
        is TopMatchItem.Setting -> "setting:${setting.id}"
        is TopMatchItem.AppSetting -> "app-setting:${setting.id}"
        is TopMatchItem.Calendar -> "calendar:${event.eventId}"
        is TopMatchItem.Reminder -> "reminder:${reminder.reminderId}"
        is TopMatchItem.Bookmark -> "bookmark:${bookmark.bookmarkId}"
        is TopMatchItem.Note -> "note:${note.noteId}"
        is TopMatchItem.Noted -> "noted:${item.key}"
        is TopMatchItem.PM -> "pm:${item.id}"
        is TopMatchItem.Other -> "other:$itemId"
    }

private data class RegularSearchResultsSnapshot(
    val apps: List<AppInfo> = emptyList(),
    val appShortcuts: List<StaticShortcut> = emptyList(),
    val contacts: List<ContactInfo> = emptyList(),
    val files: List<DeviceFile> = emptyList(),
    val settings: List<DeviceSetting> = emptyList(),
    val appSettings: List<AppSettingResult> = emptyList(),
    val calendarEvents: List<CalendarEventInfo> = emptyList(),
    val reminders: List<ReminderInfo> = emptyList(),
    val bookmarks: List<BookmarkInfo> = emptyList(),
    val noted: List<com.tk.quicksearch.search.models.NotedItem> = emptyList(),
    val notes: List<NoteInfo> = emptyList(),
)

@Composable
internal fun rememberSettledRegularSearchRenderingState(
    query: String,
    currentState: SectionRenderingState,
    isAppSearchRefreshing: Boolean,
    secondarySectionsRefreshing: Set<SearchSection>,
): SectionRenderingState {
    val displayedSnapshot =
        RegularSearchResultsSnapshot(
            apps =
                remember { SettledSearchResultsBuffer(emptyList<AppInfo>()) }
                    .displayedValue(query, currentState.displayApps, isAppSearchRefreshing),
            appShortcuts =
                remember { SettledSearchResultsBuffer(emptyList<StaticShortcut>()) }
                    .displayedValue(
                        query,
                        currentState.appShortcutResults,
                        SearchSection.APP_SHORTCUTS in secondarySectionsRefreshing,
                    ),
            contacts =
                remember { SettledSearchResultsBuffer(emptyList<ContactInfo>()) }
                    .displayedValue(
                        query,
                        currentState.contactResults,
                        SearchSection.CONTACTS in secondarySectionsRefreshing,
                    ),
            files =
                remember { SettledSearchResultsBuffer(emptyList<DeviceFile>()) }
                    .displayedValue(
                        query,
                        currentState.fileResults,
                        SearchSection.FILES in secondarySectionsRefreshing,
                    ),
            settings =
                remember { SettledSearchResultsBuffer(emptyList<DeviceSetting>()) }
                    .displayedValue(
                        query,
                        currentState.settingResults,
                        SearchSection.SETTINGS in secondarySectionsRefreshing,
                    ),
            appSettings =
                remember { SettledSearchResultsBuffer(emptyList<AppSettingResult>()) }
                    .displayedValue(
                        query,
                        currentState.appSettingResults,
                        SearchSection.APP_SETTINGS in secondarySectionsRefreshing,
                    ),
            calendarEvents =
                remember { SettledSearchResultsBuffer(emptyList<CalendarEventInfo>()) }
                    .displayedValue(
                        query,
                        currentState.calendarEvents,
                        SearchSection.CALENDAR in secondarySectionsRefreshing,
                    ),
            reminders =
                remember { SettledSearchResultsBuffer(emptyList<ReminderInfo>()) }
                    .displayedValue(
                        query,
                        currentState.reminderResults,
                        SearchSection.REMINDERS in secondarySectionsRefreshing,
                    ),
            bookmarks =
                remember { SettledSearchResultsBuffer(emptyList<BookmarkInfo>()) }
                    .displayedValue(
                        query,
                        currentState.bookmarkResults,
                        SearchSection.BOOKMARKS in secondarySectionsRefreshing,
                    ),
            noted =
                remember { SettledSearchResultsBuffer(emptyList<com.tk.quicksearch.search.models.NotedItem>()) }
                    .displayedValue(
                        query,
                        currentState.notedResults,
                        SearchSection.NOTED in secondarySectionsRefreshing,
                    ),
            notes =
                remember { SettledSearchResultsBuffer(emptyList<NoteInfo>()) }
                    .displayedValue(
                        query,
                        currentState.noteResults,
                        SearchSection.NOTES in secondarySectionsRefreshing,
                    ),
        )

    if (query.isBlank()) return currentState

    return currentState.copy(
        hasAppResults = displayedSnapshot.apps.isNotEmpty(),
        hasAppShortcutResults = displayedSnapshot.appShortcuts.isNotEmpty(),
        hasContactResults = displayedSnapshot.contacts.isNotEmpty(),
        hasFileResults = displayedSnapshot.files.isNotEmpty(),
        hasSettingResults = displayedSnapshot.settings.isNotEmpty(),
        hasAppSettingResults = displayedSnapshot.appSettings.isNotEmpty(),
        hasCalendarResults = displayedSnapshot.calendarEvents.isNotEmpty(),
        hasReminderResults = displayedSnapshot.reminders.isNotEmpty(),
        hasBookmarkResults = displayedSnapshot.bookmarks.isNotEmpty(),
        hasNotedResults = displayedSnapshot.noted.isNotEmpty(),
        hasNoteResults = displayedSnapshot.notes.isNotEmpty(),
        displayApps = displayedSnapshot.apps,
        appShortcutResults = displayedSnapshot.appShortcuts,
        contactResults = displayedSnapshot.contacts,
        fileResults = displayedSnapshot.files,
        settingResults = displayedSnapshot.settings,
        appSettingResults = displayedSnapshot.appSettings,
        calendarEvents = displayedSnapshot.calendarEvents,
        reminderResults = displayedSnapshot.reminders,
        bookmarkResults = displayedSnapshot.bookmarks,
        notedResults = displayedSnapshot.noted,
        noteResults = displayedSnapshot.notes,
    )
}
