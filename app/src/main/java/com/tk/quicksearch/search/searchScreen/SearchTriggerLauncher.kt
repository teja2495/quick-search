package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.contacts.models.ContactCardAction
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.data.preferences.ContactActionTriggerKey
import com.tk.quicksearch.search.data.preferences.ResultTrigger
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.searchEngines.AliasValidator
import java.util.Locale

/**
 * Pre-indexed trigger lookup table built once whenever triggers change (not per keystroke).
 * Every non-matching query rejects in O(1) with zero allocations, and matching queries resolve
 * only the specific target keys instead of scanning and deduplicating every catalog.
 */
internal class PreparedTriggerLookup private constructor(
    val words: List<String>,
    private val byWord: Map<String, TriggerWordTargets>,
) {
    val isEmpty: Boolean get() = byWord.isEmpty()

    internal class TriggerWordTargets {
        var appKeys: MutableSet<String>? = null
        var shortcutIds: MutableSet<String>? = null
        var contactIds: MutableSet<Long>? = null
        var hasContactActions: Boolean = false
        var fileUris: MutableSet<String>? = null
        var settingIds: MutableSet<String>? = null
        var noteIds: MutableSet<Long>? = null
    }

    internal class MatchedQuery(
        val targets: TriggerWordTargets,
        val hasTrailingSpace: Boolean,
    )

    fun matchQuery(query: String): MatchedQuery? {
        if (byWord.isEmpty() || query.isEmpty()) return null
        val len = query.length
        val lastChar = query[len - 1]
        val hasTrailingSpace = lastChar == ' '
        val wordEnd = if (hasTrailingSpace) len - 1 else len
        if (wordEnd <= 0) return null

        // Trigger words never contain whitespace, so any whitespace inside the word rules out a match.
        var hasUpperAscii = false
        var hasNonAscii = false
        for (i in 0 until wordEnd) {
            val ch = query[i]
            if (ch.isWhitespace()) return null
            if (ch >= '\u0080') {
                hasNonAscii = true
            } else if (ch in 'A'..'Z') {
                hasUpperAscii = true
            }
        }
        val normalizedWord =
            when {
                hasNonAscii -> query.substring(0, wordEnd).lowercase(Locale.getDefault())
                hasUpperAscii -> {
                    val chars = CharArray(wordEnd)
                    for (i in 0 until wordEnd) {
                        val ch = query[i]
                        chars[i] = if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch
                    }
                    String(chars)
                }
                wordEnd == len -> query
                else -> query.substring(0, wordEnd)
            }
        val targets = byWord[normalizedWord] ?: return null
        return MatchedQuery(targets = targets, hasTrailingSpace = hasTrailingSpace)
    }

    companion object {
        val EMPTY = PreparedTriggerLookup(emptyList(), emptyMap())

        fun from(triggerWordsById: Map<String, String>): PreparedTriggerLookup {
            if (triggerWordsById.isEmpty()) return EMPTY
            val words = ArrayList<String>(triggerWordsById.size)
            val byWord = HashMap<String, TriggerWordTargets>(triggerWordsById.size * 2)
            for ((compositeId, rawWord) in triggerWordsById) {
                words.add(rawWord)
                val codes = AliasValidator.splitAliasCodes(rawWord)
                for (i in codes.indices) {
                    val bucket = byWord.getOrPut(codes[i]) { TriggerWordTargets() }
                    when {
                        compositeId.startsWith("app:") -> {
                            val set = bucket.appKeys ?: HashSet<String>(2).also { bucket.appKeys = it }
                            set.add(compositeId.removePrefix("app:"))
                        }
                        compositeId.startsWith("shortcut:") -> {
                            val set = bucket.shortcutIds ?: HashSet<String>(2).also { bucket.shortcutIds = it }
                            set.add(compositeId.removePrefix("shortcut:"))
                        }
                        compositeId.startsWith("contactAction:") -> {
                            bucket.hasContactActions = true
                        }
                        compositeId.startsWith("contact:") -> {
                            compositeId.removePrefix("contact:").toLongOrNull()?.let { id ->
                                val set = bucket.contactIds ?: HashSet<Long>(2).also { bucket.contactIds = it }
                                set.add(id)
                            }
                        }
                        compositeId.startsWith("file:") -> {
                            val set = bucket.fileUris ?: HashSet<String>(2).also { bucket.fileUris = it }
                            set.add(compositeId.removePrefix("file:"))
                        }
                        compositeId.startsWith("setting:") -> {
                            val set = bucket.settingIds ?: HashSet<String>(2).also { bucket.settingIds = it }
                            set.add(compositeId.removePrefix("setting:"))
                        }
                        compositeId.startsWith("note:") -> {
                            compositeId.removePrefix("note:").toLongOrNull()?.let { id ->
                                val set = bucket.noteIds ?: HashSet<Long>(2).also { bucket.noteIds = it }
                                set.add(id)
                            }
                        }
                    }
                }
            }
            return PreparedTriggerLookup(words = words, byWord = byWord)
        }
    }
}

internal fun openMatchingSearchTrigger(
    query: String,
    state: SearchUiState,
    renderingState: SectionRenderingState,
    appsParams: AppsSectionParams,
    appShortcutsParams: AppShortcutsSectionParams,
    contactsParams: ContactsSectionParams,
    filesParams: FilesSectionParams,
    settingsParams: SettingsSectionParams,
    notesParams: NotesSectionParams,
    getAllContactActionTriggers: () -> Map<ContactActionTriggerKey, ResultTrigger>,
    triggerLookup: PreparedTriggerLookup,
    onContactActionTrigger: (Long, ContactCardAction) -> Unit,
    onAppClick: (AppInfo) -> Unit,
): Boolean {
    val matched = triggerLookup.matchQuery(query) ?: return false
    val targets = matched.targets
    val hasTrailingSpace = matched.hasTrailingSpace

    // 1. Apps (allApps first, then displayApps; archived apps keep their trigger until restored).
    targets.appKeys?.let { appKeys ->
        val matchedApp =
            findMatchingItem(state.allApps, renderingState.displayApps) { app ->
                !app.isArchived &&
                    app.launchCountKey() in appKeys &&
                    appsParams.getAppTrigger(app.launchCountKey())?.triggerAfterSpace == hasTrailingSpace
            }
        if (matchedApp != null) {
            onAppClick(matchedApp)
            return true
        }
    }

    // 2. App shortcuts.
    targets.shortcutIds?.let { shortcutIds ->
        val matchedShortcut =
            findMatchingItem(state.allAppShortcuts, renderingState.appShortcutResults) { shortcut ->
                val key = shortcutKey(shortcut)
                key in shortcutIds &&
                    appShortcutsParams.getShortcutTrigger(key)?.triggerAfterSpace == hasTrailingSpace
            }
        if (matchedShortcut != null) {
            appShortcutsParams.onShortcutClick(matchedShortcut)
            return true
        }
    }

    // 3. Contacts.
    targets.contactIds?.let { contactIds ->
        val matchedContact =
            findMatchingItem(renderingState.contactResults, state.pinnedContacts) { contact ->
                contact.contactId in contactIds &&
                    contactsParams.getContactTrigger(contact.contactId)?.triggerAfterSpace == hasTrailingSpace
            }
        if (matchedContact != null) {
            if (matchedContact.hasContactMethods) {
                contactsParams.onShowContactMethods(matchedContact)
            } else {
                contactsParams.onContactClick(matchedContact)
            }
            return true
        }
    }

    // 4. Contact actions.
    if (targets.hasContactActions) {
        val normalizedQuery = query.lowercase()
        getAllContactActionTriggers().entries.firstOrNull { (_, trigger) ->
            trigger.triggerAfterSpace == hasTrailingSpace &&
                matchesNormalizedQuery(normalizedQuery, trigger.word, hasTrailingSpace)
        }?.key?.let { key ->
            onContactActionTrigger(key.contactId, key.action)
            return true
        }
    }

    // 5. Files.
    targets.fileUris?.let { fileUris ->
        val matchedFile =
            findMatchingItem(renderingState.fileResults, state.pinnedFiles) { file ->
                val uri = file.uri.toString()
                uri in fileUris &&
                    filesParams.getFileTrigger(uri)?.triggerAfterSpace == hasTrailingSpace
            }
        if (matchedFile != null) {
            filesParams.onFileClick(matchedFile)
            return true
        }
    }

    // 6. Device settings.
    targets.settingIds?.let { settingIds ->
        val matchedSetting =
            findMatchingItem(state.allDeviceSettings, renderingState.settingResults) { setting ->
                setting.id in settingIds &&
                    settingsParams.getSettingTrigger(setting.id)?.triggerAfterSpace == hasTrailingSpace
            }
        if (matchedSetting != null) {
            settingsParams.onSettingClick(matchedSetting)
            return true
        }
    }

    // 7. Notes.
    targets.noteIds?.let { noteIds ->
        val matchedNote =
            findMatchingItem(renderingState.noteResults, state.pinnedNotes) { note ->
                note.noteId in noteIds &&
                    notesParams.getNoteTrigger(note.noteId)?.triggerAfterSpace == hasTrailingSpace
            }
        if (matchedNote != null) {
            notesParams.onNoteClick(matchedNote)
            return true
        }
    }

    // 8. Unavailable shortcut trigger (only relevant when a shortcut trigger matched this word).
    if (targets.shortcutIds != null) {
        val normalizedQuery = query.lowercase()
        if (
            appShortcutsParams.onUnavailableShortcutTrigger { trigger ->
                trigger.triggerAfterSpace == hasTrailingSpace &&
                    matchesNormalizedQuery(normalizedQuery, trigger.word, hasTrailingSpace)
            }
        ) {
            return true
        }
    }

    return false
}

private inline fun <T> findMatchingItem(
    primary: List<T>,
    secondary: List<T>,
    predicate: (T) -> Boolean,
): T? {
    for (i in primary.indices) {
        val item = primary[i]
        if (predicate(item)) return item
    }
    for (i in secondary.indices) {
        val item = secondary[i]
        if (predicate(item)) return item
    }
    return null
}

private fun matchesNormalizedQuery(
    normalizedQuery: String,
    word: String,
    triggerAfterSpace: Boolean,
): Boolean {
    if (word.isBlank()) return false
    val wordToMatch =
        if (triggerAfterSpace) normalizedQuery.substring(0, normalizedQuery.length - 1) else normalizedQuery
    return AliasValidator.splitAliasCodes(word).contains(wordToMatch)
}

/**
 * Opens the result whose trigger word matches the query, once per query: re-checks as results load
 * but does not fire again for the same query after it opened something.
 */
@Composable
internal fun AutoOpenMatchingTrigger(
    state: SearchUiState,
    renderingState: SectionRenderingState,
    triggerLookup: PreparedTriggerLookup,
    openMatchingTrigger: (String) -> Boolean,
) {
    var lastTriggeredQuery by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(
        state.query,
        state.allApps,
        renderingState.displayApps,
        state.allAppShortcuts,
        renderingState.appShortcutResults,
        renderingState.contactResults,
        state.pinnedContacts,
        renderingState.fileResults,
        state.pinnedFiles,
        renderingState.settingResults,
        state.allDeviceSettings,
        renderingState.calendarEvents,
        renderingState.noteResults,
        state.pinnedNotes,
        triggerLookup,
    ) {
        if (triggerLookup.isEmpty) return@LaunchedEffect
        if (state.query == lastTriggeredQuery) return@LaunchedEffect
        lastTriggeredQuery = null
        if (state.query.isBlank()) return@LaunchedEffect
        if (openMatchingTrigger(state.query)) {
            lastTriggeredQuery = state.query
        }
    }
}
