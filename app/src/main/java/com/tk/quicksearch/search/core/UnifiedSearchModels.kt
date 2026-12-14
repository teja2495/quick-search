package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.models.BookmarkInfo
import com.tk.quicksearch.search.utils.RecentResultRankingUtils

data class UnifiedSearchResults(
        val contactResults: List<ContactInfo> = emptyList(),
        val fileResults: List<DeviceFile> = emptyList(),
        val settingResults: List<com.tk.quicksearch.search.deviceSettings.DeviceSetting> =
                emptyList(),
        val calendarEvents: List<CalendarEventInfo> = emptyList(),
        val reminderResults: List<ReminderInfo> = emptyList(),
        val noteResults: List<NoteInfo> = emptyList(),
        val bookmarkResults: List<BookmarkInfo> = emptyList(),
        val notedResults: List<com.tk.quicksearch.search.models.NotedItem> = emptyList(),
        val appSettingResults: List<AppSettingResult> = emptyList(),
        val appShortcutResults: List<StaticShortcut> = emptyList(),
        val recencyIndex: RecentResultRankingUtils.RecencyIndex =
                RecentResultRankingUtils.RecencyIndex(),
)

data class UnifiedSectionSearchConfig(
        val shouldSearch: Boolean = false,
        val enableFuzzyMatching: Boolean = false,
)

sealed interface UnifiedSectionSearchResult {
        val section: SearchSection

        data class Skipped(override val section: SearchSection) : UnifiedSectionSearchResult

        data class Contacts(val results: List<ContactInfo>) : UnifiedSectionSearchResult {
                override val section = SearchSection.CONTACTS
        }

        data class Files(val results: List<DeviceFile>) : UnifiedSectionSearchResult {
                override val section = SearchSection.FILES
        }

        data class Settings(
                val results: List<com.tk.quicksearch.search.deviceSettings.DeviceSetting>,
        ) : UnifiedSectionSearchResult {
                override val section = SearchSection.SETTINGS
        }

        data class Calendar(val results: List<CalendarEventInfo>) : UnifiedSectionSearchResult {
                override val section = SearchSection.CALENDAR
        }

        data class Reminders(val results: List<ReminderInfo>) : UnifiedSectionSearchResult {
                override val section = SearchSection.REMINDERS
        }

        data class Notes(val results: List<NoteInfo>) : UnifiedSectionSearchResult {
                override val section = SearchSection.NOTES
        }

        data class Bookmarks(val results: List<BookmarkInfo>) : UnifiedSectionSearchResult {
                override val section = SearchSection.BOOKMARKS
        }

        data class Noted(val results: List<com.tk.quicksearch.search.models.NotedItem>) : UnifiedSectionSearchResult {
                override val section = SearchSection.NOTED
        }

        data class AppSettings(val results: List<AppSettingResult>) : UnifiedSectionSearchResult {
                override val section = SearchSection.APP_SETTINGS
        }

        data class AppShortcuts(val results: List<StaticShortcut>) : UnifiedSectionSearchResult {
                override val section = SearchSection.APP_SHORTCUTS
        }
}
