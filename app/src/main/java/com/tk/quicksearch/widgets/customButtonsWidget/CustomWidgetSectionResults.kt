package com.tk.quicksearch.widgets.customButtonsWidget

import android.content.Context
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.ContactRepository
import com.tk.quicksearch.search.data.FileSearchRepository
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.data.appShortcutRepository.AppShortcutRepository
import com.tk.quicksearch.search.data.appShortcutRepository.isShortcutDisabled
import com.tk.quicksearch.search.data.appShortcutRepository.isUserCreatedShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.withQueryCancellation
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsRepository
import com.tk.quicksearch.search.files.FileSearchAlgorithm
import com.tk.quicksearch.search.searchHistory.RecentSearchEntry
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Files are listed newest first, and a device can hold far more than anyone would scroll through. */
private const val MAX_LISTED_FILES = 200

/**
 * Everything a picker tab lists before a query is typed. Like a narrowed search, recently opened
 * items come first and the rest follow in the section's own order, without excluded items.
 */
internal suspend fun loadCustomWidgetSectionResults(
    section: SearchSection,
    state: SearchUiState,
    context: Context,
): List<CustomWidgetSearchResult> =
    withContext(Dispatchers.IO) {
        val preferences = UserAppPreferences(context.applicationContext)
        when (section) {
            SearchSection.APPS -> appResults(state)
            SearchSection.APP_SHORTCUTS -> appShortcutResults(context, preferences)
            SearchSection.CONTACTS -> contactResults(context, preferences)
            SearchSection.FILES -> fileResults(context, preferences, state)
            SearchSection.SETTINGS -> settingResults(context, preferences)
            SearchSection.NOTES -> noteResults(context, preferences)
            else -> emptyList()
        }.distinctBy { it.stableKey }
    }

private fun appResults(state: SearchUiState): List<CustomWidgetSearchResult> {
    val hiddenKeys = state.resultExcludedApps.mapTo(HashSet()) { it.launchCountKey() }
    return state.allApps
        .filter { it.hasLaunchIntent && !it.isArchived && it.launchCountKey() !in hiddenKeys }
        .sortedBy { it.appName.lowercase(Locale.getDefault()) }
        .map { CustomWidgetSearchResult.App(it) }
}

private suspend fun appShortcutResults(
    context: Context,
    preferences: UserAppPreferences,
): List<CustomWidgetSearchResult> {
    val excludedKeys = preferences.getExcludedAppShortcutIds()
    val disabledKeys = preferences.getDisabledAppShortcutIds()
    val iconOverrides = preferences.getAllAppShortcutIconOverrides()
    val recentKeys = preferences.recentKeys<RecentSearchEntry.AppShortcut> { it.shortcutKey }
    return AppShortcutRepository
        .getInstance(context)
        .loadCachedShortcuts()
        .orEmpty()
        .filter { it.enabled && shortcutKey(it) !in excludedKeys && !isShortcutDisabled(it, disabledKeys) }
        .sortedWith(
            compareBy(
                { it.appLabel.lowercase(Locale.getDefault()) },
                { it.shortLabel.orEmpty().lowercase(Locale.getDefault()) },
            ),
        ).recentFirst(recentKeys) { shortcutKey(it) }
        .map { shortcut ->
            val icon = if (isUserCreatedShortcut(shortcut)) null else iconOverrides[shortcutKey(shortcut)]
            CustomWidgetSearchResult.AppShortcut(if (icon == null) shortcut else shortcut.copy(iconBase64 = icon))
        }
}

private fun contactResults(
    context: Context,
    preferences: UserAppPreferences,
): List<CustomWidgetSearchResult> {
    val excludedIds = preferences.getExcludedContactIds()
    val recentIds = preferences.recentKeys<RecentSearchEntry.Contact> { it.contactId }
    return ContactRepository(context)
        .getRecentContacts(Int.MAX_VALUE)
        .filter { it.contactId !in excludedIds }
        .recentFirst(recentIds) { it.contactId }
        .map { CustomWidgetSearchResult.Contact(it) }
}

private suspend fun fileResults(
    context: Context,
    preferences: UserAppPreferences,
    state: SearchUiState,
): List<CustomWidgetSearchResult> {
    val repository = FileSearchRepository(context)
    if (!repository.hasPermission()) return emptyList()
    val isVisible =
        FileSearchAlgorithm.visibilityPredicate(
            enabledFileTypes = state.enabledFileTypes,
            excludedFileUris = preferences.getExcludedFileUris(),
            excludedFileExtensions = state.excludedFileExtensions,
            folderWhitelistPatterns = state.folderWhitelistPatterns,
            folderBlacklistPatterns = state.folderBlacklistPatterns,
            showFolders = state.showFolders,
            showSystemFiles = state.showSystemFiles,
        )
    // Opened files may be older than the newest ones listed, so they are read separately.
    val recentUris = preferences.recentKeys<RecentSearchEntry.File> { it.uri }
    val openedFiles = repository.getFilesByUris(recentUris.toSet()).filter(isVisible)
    val newestFiles =
        withQueryCancellation { signal -> repository.getRecentFiles(MAX_LISTED_FILES, signal, isVisible) }
    return (openedFiles + newestFiles)
        .recentFirst(recentUris) { it.uri.toString() }
        .map { CustomWidgetSearchResult.File(it) }
}

private fun settingResults(
    context: Context,
    preferences: UserAppPreferences,
): List<CustomWidgetSearchResult> {
    val excludedIds = preferences.getExcludedSettingIds()
    val recentIds = preferences.recentKeys<RecentSearchEntry.Setting> { it.id }
    return DeviceSettingsRepository(context.applicationContext)
        .loadShortcuts()
        .filter { it.id !in excludedIds }
        .sortedBy { it.title.lowercase(Locale.getDefault()) }
        .recentFirst(recentIds) { it.id }
        .map { CustomWidgetSearchResult.Setting(it) }
}

private fun noteResults(
    context: Context,
    preferences: UserAppPreferences,
): List<CustomWidgetSearchResult> {
    val repository = NotesRepository(context)
    val recentIds = preferences.recentKeys<RecentSearchEntry.Note> { it.noteId }
    return repository
        .getAllNotes()
        .filterNot { repository.isQuickNote(it.noteId) }
        .recentFirst(recentIds) { it.noteId }
        .map { CustomWidgetSearchResult.Note(it) }
}

/** Keys of the recently opened items of one type, newest first. */
private inline fun <reified E : RecentSearchEntry> UserAppPreferences.recentKeys(key: (E) -> Any): List<String> =
    getRecentResultOpens().filterIsInstance<E>().map { key(it).toString() }

/** Moves the items in [recentKeys] to the top, in that order, and leaves the others as they are. */
internal fun <T> List<T>.recentFirst(
    recentKeys: List<String>,
    key: (T) -> Any,
): List<T> {
    if (recentKeys.isEmpty()) return this
    val positions = HashMap<String, Int>(recentKeys.size)
    recentKeys.forEachIndexed { index, recentKey -> positions.putIfAbsent(recentKey, index) }
    return sortedBy { positions[key(it).toString()] ?: Int.MAX_VALUE }
}
