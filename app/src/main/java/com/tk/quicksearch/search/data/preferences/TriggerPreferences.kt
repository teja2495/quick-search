package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.search.contacts.models.ContactCardAction
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.searchEngines.AliasValidator
import org.json.JSONObject

/** [word] holds one trigger word, or several separated by commas ("yt,tube"); each one works. */
data class ResultTrigger(
    val word: String,
    val triggerAfterSpace: Boolean,
) {
    val words: List<String> get() = AliasValidator.splitAliasCodes(word)
}

/**
 * Preferences for managing auto-open triggers across apps, shortcuts, contacts, files, settings,
 * and notes.
 *
 * Reads are served from one process-wide immutable [TriggerIndex] built in a single snapshot pass
 * and rebuilt lazily when [SearchCustomizationStore.version] changes.
 */
class TriggerPreferences(
    context: Context,
) : BasePreferences(context) {
    private val customizationStore = SearchCustomizationStore(context)

    private val index: TriggerIndex get() = TriggerIndexCache.get(customizationStore)

    /** Whether any item has a trigger; O(1) read from the cached trigger index. */
    fun hasAnyTrigger(): Boolean = index.hasAnyTrigger

    /** O(1) read of every trigger word keyed by `"<category>:<id>"`. */
    fun getAllTriggerWordsById(): Map<String, String> = index.allTriggerWordsById

    fun getAllAppTriggers(): Map<String, ResultTrigger> = index.apps

    fun getAllAppShortcutTriggers(): Map<String, ResultTrigger> = index.appShortcuts

    fun getAllContactTriggers(): Map<Long, ResultTrigger> = index.contacts

    fun getAllContactActionTriggers(): Map<ContactActionTriggerKey, ResultTrigger> = index.contactActions

    fun getAllFileTriggers(): Map<String, ResultTrigger> = index.files

    fun getAllSettingTriggers(): Map<String, ResultTrigger> = index.settings

    fun getAllNoteTriggers(): Map<Long, ResultTrigger> = index.notes

    fun getAppTrigger(packageName: String): ResultTrigger? = index.apps[packageName]

    fun setAppTrigger(
        packageName: String,
        trigger: ResultTrigger?,
    ) = writeTrigger("${BasePreferences.KEY_TRIGGER_APP_PREFIX}$packageName", trigger)

    fun getAppShortcutTrigger(shortcutId: String): ResultTrigger? = index.appShortcuts[shortcutId]

    fun setAppShortcutTrigger(
        shortcutId: String,
        trigger: ResultTrigger?,
    ) = writeTrigger("${BasePreferences.KEY_TRIGGER_APP_SHORTCUT_PREFIX}$shortcutId", trigger)

    fun getContactTrigger(contactId: Long): ResultTrigger? = index.contacts[contactId]

    fun setContactTrigger(
        contactId: Long,
        trigger: ResultTrigger?,
    ) = writeTrigger("${BasePreferences.KEY_TRIGGER_CONTACT_PREFIX}$contactId", trigger)

    fun getContactActionTrigger(
        contactId: Long,
        action: ContactCardAction,
    ): ResultTrigger? = index.contactActions[ContactActionTriggerKey(contactId, action)]

    fun setContactActionTrigger(
        contactId: Long,
        action: ContactCardAction,
        trigger: ResultTrigger?,
    ) = writeTrigger(contactActionTriggerKey(contactId, action), trigger)

    fun getFileTrigger(uri: String): ResultTrigger? = index.files[uri]

    fun setFileTrigger(
        uri: String,
        trigger: ResultTrigger?,
    ) = writeTrigger("${BasePreferences.KEY_TRIGGER_FILE_PREFIX}$uri", trigger)

    fun getSettingTrigger(id: String): ResultTrigger? = index.settings[id]

    fun setSettingTrigger(
        id: String,
        trigger: ResultTrigger?,
    ) = writeTrigger("${BasePreferences.KEY_TRIGGER_SETTING_PREFIX}$id", trigger)

    fun getNoteTrigger(noteId: Long): ResultTrigger? = index.notes[noteId]

    fun setNoteTrigger(
        noteId: Long,
        trigger: ResultTrigger?,
    ) = writeTrigger("${BasePreferences.KEY_TRIGGER_NOTE_PREFIX}$noteId", trigger)

    fun findContactsWithMatchingTrigger(query: String): Set<Long> =
        lookupTriggerWord(query, index.contactIdsByWord)

    fun findFilesWithMatchingTrigger(query: String): Set<String> =
        lookupTriggerWord(query, index.fileUrisByWord)

    fun findSettingsWithMatchingTrigger(query: String): Set<String> =
        lookupTriggerWord(query, index.settingIdsByWord)

    fun findNotesWithMatchingTrigger(query: String): Set<Long> =
        lookupTriggerWord(query, index.noteIdsByWord)

    private fun <T> lookupTriggerWord(
        query: String,
        byWord: Map<String, Set<T>>,
    ): Set<T> {
        if (byWord.isEmpty()) return emptySet()
        val normalizedQuery = normalizeWord(query)
        if (normalizedQuery.isEmpty()) return emptySet()
        return byWord[normalizedQuery].orEmpty()
    }

    private fun writeTrigger(
        key: String,
        trigger: ResultTrigger?,
    ) {
        val word =
            trigger?.word?.let(::normalizeWords).orEmpty().joinToString(AliasValidator.ALIAS_SEPARATOR.toString())
        if (word.isBlank()) {
            customizationStore.putString(key, null)
            return
        }
        val json =
            JSONObject()
                .put(KEY_WORD, word)
                .put(KEY_AFTER_SPACE, trigger?.triggerAfterSpace == true)
        customizationStore.putString(key, json.toString())
    }

    private fun contactActionTriggerKey(
        contactId: Long,
        action: ContactCardAction,
    ): String =
        "${BasePreferences.KEY_TRIGGER_CONTACT_ACTION_PREFIX}$contactId$KEY_SEPARATOR${action.toSerializedString()}"

    private class TriggerIndex(
        val version: Long,
        val source: Any,
        val hasAnyTrigger: Boolean,
        val apps: Map<String, ResultTrigger>,
        val appShortcuts: Map<String, ResultTrigger>,
        val contacts: Map<Long, ResultTrigger>,
        val contactActions: Map<ContactActionTriggerKey, ResultTrigger>,
        val files: Map<String, ResultTrigger>,
        val settings: Map<String, ResultTrigger>,
        val notes: Map<Long, ResultTrigger>,
        val allTriggerWordsById: Map<String, String>,
        val contactIdsByWord: Map<String, Set<Long>>,
        val fileUrisByWord: Map<String, Set<String>>,
        val settingIdsByWord: Map<String, Set<String>>,
        val noteIdsByWord: Map<String, Set<Long>>,
    )

    private object TriggerIndexCache {
        private val lock = Any()

        @Volatile
        private var index: TriggerIndex? = null

        fun get(store: SearchCustomizationStore): TriggerIndex {
            val current = index
            if (current != null && isCurrent(current, store)) return current
            return synchronized(lock) {
                index?.takeIf { isCurrent(it, store) }
                    ?: build(store).also { index = it }
            }
        }

        private fun isCurrent(
            index: TriggerIndex,
            store: SearchCustomizationStore,
        ): Boolean = index.version == SearchCustomizationStore.version && index.source === store.preferencesIdentity

        private fun build(store: SearchCustomizationStore): TriggerIndex {
            // Read the version before the snapshot so a concurrent write forces a rebuild on the next read.
            val version = SearchCustomizationStore.version
            val apps = HashMap<String, ResultTrigger>()
            val appShortcuts = HashMap<String, ResultTrigger>()
            val contacts = HashMap<Long, ResultTrigger>()
            val contactActions = LinkedHashMap<ContactActionTriggerKey, ResultTrigger>()
            val files = HashMap<String, ResultTrigger>()
            val settings = HashMap<String, ResultTrigger>()
            val notes = HashMap<Long, ResultTrigger>()
            val allTriggerWordsById = LinkedHashMap<String, String>()
            val contactIdsByWord = HashMap<String, MutableSet<Long>>()
            val fileUrisByWord = HashMap<String, MutableSet<String>>()
            val settingIdsByWord = HashMap<String, MutableSet<String>>()
            val noteIdsByWord = HashMap<String, MutableSet<Long>>()
            var hasAnyTrigger = false

            for ((key, value) in store.rawSnapshot()) {
                if (!key.startsWith(KEY_TRIGGER_COMMON_PREFIX)) continue
                val trigger = parseTriggerValue(value as? String ?: continue) ?: continue
                hasAnyTrigger = true
                when {
                    // Longer prefixes that share a base prefix must be checked first.
                    key.startsWith(BasePreferences.KEY_TRIGGER_APP_SHORTCUT_PREFIX) -> {
                        val id = key.removePrefix(BasePreferences.KEY_TRIGGER_APP_SHORTCUT_PREFIX)
                        appShortcuts[id] = trigger
                        allTriggerWordsById["shortcut:$id"] = trigger.word
                    }
                    key.startsWith(BasePreferences.KEY_TRIGGER_APP_PREFIX) -> {
                        val id = key.removePrefix(BasePreferences.KEY_TRIGGER_APP_PREFIX)
                        apps[id] = trigger
                        allTriggerWordsById["app:$id"] = trigger.word
                    }
                    key.startsWith(BasePreferences.KEY_TRIGGER_CONTACT_ACTION_PREFIX) -> {
                        val raw = key.removePrefix(BasePreferences.KEY_TRIGGER_CONTACT_ACTION_PREFIX)
                        val separatorIndex = raw.indexOf(KEY_SEPARATOR)
                        if (separatorIndex > 0 && separatorIndex < raw.lastIndex) {
                            val contactId = raw.take(separatorIndex).toLongOrNull()
                            val action = ContactCardAction.fromSerializedString(raw.drop(separatorIndex + 1))
                            if (contactId != null && action != null) {
                                contactActions[ContactActionTriggerKey(contactId, action)] = trigger
                                allTriggerWordsById["contactAction:$contactId:${action.toSerializedString()}"] =
                                    trigger.word
                                indexWords(contactIdsByWord, trigger.word, contactId)
                            }
                        }
                    }
                    key.startsWith(BasePreferences.KEY_TRIGGER_CONTACT_PREFIX) -> {
                        val contactId = key.removePrefix(BasePreferences.KEY_TRIGGER_CONTACT_PREFIX).toLongOrNull()
                        if (contactId != null) {
                            contacts[contactId] = trigger
                            allTriggerWordsById["contact:$contactId"] = trigger.word
                            indexWords(contactIdsByWord, trigger.word, contactId)
                        }
                    }
                    key.startsWith(BasePreferences.KEY_TRIGGER_FILE_PREFIX) -> {
                        val uri = key.removePrefix(BasePreferences.KEY_TRIGGER_FILE_PREFIX)
                        files[uri] = trigger
                        allTriggerWordsById["file:$uri"] = trigger.word
                        indexWords(fileUrisByWord, trigger.word, uri)
                    }
                    key.startsWith(BasePreferences.KEY_TRIGGER_SETTING_PREFIX) -> {
                        val id = key.removePrefix(BasePreferences.KEY_TRIGGER_SETTING_PREFIX)
                        settings[id] = trigger
                        allTriggerWordsById["setting:$id"] = trigger.word
                        indexWords(settingIdsByWord, trigger.word, id)
                    }
                    key.startsWith(BasePreferences.KEY_TRIGGER_NOTE_PREFIX) -> {
                        val noteId = key.removePrefix(BasePreferences.KEY_TRIGGER_NOTE_PREFIX).toLongOrNull()
                        if (noteId != null) {
                            notes[noteId] = trigger
                            allTriggerWordsById["note:$noteId"] = trigger.word
                            indexWords(noteIdsByWord, trigger.word, noteId)
                        }
                    }
                }
            }

            return TriggerIndex(
                version = version,
                source = store.preferencesIdentity,
                hasAnyTrigger = hasAnyTrigger,
                apps = apps,
                appShortcuts = appShortcuts,
                contacts = contacts,
                contactActions = contactActions,
                files = files,
                settings = settings,
                notes = notes,
                allTriggerWordsById = allTriggerWordsById,
                contactIdsByWord = contactIdsByWord,
                fileUrisByWord = fileUrisByWord,
                settingIdsByWord = settingIdsByWord,
                noteIdsByWord = noteIdsByWord,
            )
        }

        private fun <T> indexWords(
            target: HashMap<String, MutableSet<T>>,
            rawWord: String,
            id: T,
        ) {
            val words = normalizeWords(rawWord)
            for (i in words.indices) {
                target.getOrPut(words[i]) { LinkedHashSet() }.add(id)
            }
        }
    }

    private companion object {
        // Shared by every BasePreferences.KEY_TRIGGER_*_PREFIX.
        const val KEY_TRIGGER_COMMON_PREFIX = "trigger_"
        const val KEY_SEPARATOR = "|"
        const val KEY_WORD = "word"
        const val KEY_AFTER_SPACE = "afterSpace"

        fun normalizeWord(word: String): String {
            val normalized = SearchTextNormalizer.normalizeForSearch(word)
            val start = normalized.indexOfFirst { !it.isWhitespace() }
            if (start < 0) return ""
            var end = normalized.length - 1
            while (end > start && normalized[end].isWhitespace()) end--
            val spaceIdx = normalized.indexOf(' ', startIndex = start)
            val stop = if (spaceIdx in start..end) spaceIdx else end + 1
            return if (start == 0 && stop == normalized.length) normalized else normalized.substring(start, stop)
        }

        /** Every word of a possibly comma-separated trigger, normalized and deduplicated. */
        fun normalizeWords(word: String): List<String> {
            val codes = AliasValidator.splitAliasCodes(word)
            if (codes.isEmpty()) return emptyList()
            if (codes.size == 1) {
                val single = normalizeWord(codes[0])
                return if (single.isEmpty()) emptyList() else listOf(single)
            }
            val result = ArrayList<String>(codes.size)
            for (i in codes.indices) {
                val normalized = normalizeWord(codes[i])
                if (normalized.isNotEmpty() && !result.contains(normalized)) {
                    result.add(normalized)
                }
            }
            return result
        }

        fun parseTriggerValue(stored: String): ResultTrigger? =
            runCatching {
                val json = JSONObject(stored)
                val word = json.optString(KEY_WORD).trim()
                if (word.isBlank()) {
                    null
                } else {
                    ResultTrigger(
                        word = word,
                        triggerAfterSpace = json.optBoolean(KEY_AFTER_SPACE, false),
                    )
                }
            }.getOrNull()
    }
}

data class ContactActionTriggerKey(
    val contactId: Long,
    val action: ContactCardAction,
)
