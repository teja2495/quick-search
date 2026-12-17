package com.tk.quicksearch.search.searchHistory

import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import org.json.JSONObject

enum class SearchHistoryTab {
    SEARCHES,
    RECENTLY_OPENED,
}

/** Search history card callbacks, passed from the route down to the history section. */
data class SearchHistoryActions(
    val onDeleteItem: (RecentSearchEntry) -> Unit = {},
    val onClearAll: () -> Unit = {},
    val onTabSelected: (SearchHistoryTab) -> Unit = {},
)

sealed class RecentSearchEntry {
    abstract val stableKey: String

    data class Query(
        val query: String,
        val aiAnswer: String? = null,
        val aiUsedModelId: String? = null,
        val aiLlmProviderId: QuickAnswerLlmProviderId? = null,
    ) : RecentSearchEntry() {
        val trimmedQuery = query.trim()
        override val stableKey: String = "query:$trimmedQuery"
        val hasAiSnapshot: Boolean =
            !aiAnswer.isNullOrBlank() && aiLlmProviderId != null
    }

    data class Contact(
        val contactId: Long,
    ) : RecentSearchEntry() {
        override val stableKey: String = "contact:$contactId"
    }

    data class File(
        val uri: String,
    ) : RecentSearchEntry() {
        override val stableKey: String = "file:$uri"
    }

    data class Setting(
        val id: String,
    ) : RecentSearchEntry() {
        override val stableKey: String = "setting:$id"
    }

    data class AppShortcut(
        val shortcutKey: String,
    ) : RecentSearchEntry() {
        override val stableKey: String = "app_shortcut:$shortcutKey"
    }

    data class AppSetting(
        val id: String,
    ) : RecentSearchEntry() {
        override val stableKey: String = "app_setting:$id"
    }

    data class Note(
        val noteId: Long,
    ) : RecentSearchEntry() {
        override val stableKey: String = "note:$noteId"
    }

    fun toJsonString(): String {
        val json = JSONObject()
        when (this) {
            is Query -> {
                json.put(FIELD_TYPE, TYPE_QUERY)
                json.put(FIELD_QUERY, trimmedQuery)
                aiAnswer?.takeIf { it.isNotBlank() }?.let { json.put(FIELD_AI_ANSWER, it) }
                aiUsedModelId?.takeIf { it.isNotBlank() }?.let { json.put(FIELD_AI_USED_MODEL_ID, it) }
                aiLlmProviderId?.let { json.put(FIELD_AI_LLM_PROVIDER_ID, it.storageValue) }
            }

            is Contact -> {
                json.put(FIELD_TYPE, TYPE_CONTACT)
                json.put(FIELD_CONTACT_ID, contactId)
            }

            is File -> {
                json.put(FIELD_TYPE, TYPE_FILE)
                json.put(FIELD_FILE_URI, uri)
            }

            is Setting -> {
                json.put(FIELD_TYPE, TYPE_SETTING)
                json.put(FIELD_SETTING_ID, id)
            }

            is AppShortcut -> {
                json.put(FIELD_TYPE, TYPE_APP_SHORTCUT)
                json.put(FIELD_SHORTCUT_KEY, shortcutKey)
            }

            is AppSetting -> {
                json.put(FIELD_TYPE, TYPE_APP_SETTING)
                json.put(FIELD_SETTING_ID, id)
            }

            is Note -> {
                json.put(FIELD_TYPE, TYPE_NOTE)
                json.put(FIELD_NOTE_ID, noteId)
            }
        }
        return json.toString()
    }

    companion object {
        private const val FIELD_TYPE = "type"
        private const val FIELD_QUERY = "query"
        private const val FIELD_CONTACT_ID = "contactId"
        private const val FIELD_FILE_URI = "fileUri"
        private const val FIELD_SETTING_ID = "settingId"
        private const val FIELD_SHORTCUT_KEY = "shortcutKey"
        private const val FIELD_NOTE_ID = "noteId"
        private const val FIELD_AI_ANSWER = "aiAnswer"
        private const val FIELD_AI_USED_MODEL_ID = "aiUsedModelId"
        private const val FIELD_AI_LLM_PROVIDER_ID = "aiLlmProviderId"

        private const val TYPE_QUERY = "query"
        private const val TYPE_CONTACT = "contact"
        private const val TYPE_FILE = "file"
        private const val TYPE_SETTING = "setting"
        private const val TYPE_APP_SHORTCUT = "app_shortcut"
        private const val TYPE_APP_SETTING = "app_setting"
        private const val TYPE_NOTE = "note"

        fun fromRaw(raw: String): RecentSearchEntry? {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return null
            // Entries saved before the JSON format are plain query strings.
            val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return Query(trimmed)
            // Valid JSON with a missing or invalid field is dropped rather than shown as a query.
            return runCatching {
                when (json.optString(FIELD_TYPE)) {
                    TYPE_QUERY -> {
                        json
                            .optString(FIELD_QUERY)
                            .takeIf { it.isNotBlank() }
                            ?.let { query ->
                                Query(
                                    query = query,
                                    aiAnswer =
                                        json.optString(FIELD_AI_ANSWER).takeIf { it.isNotBlank() },
                                    aiUsedModelId =
                                        json
                                            .optString(FIELD_AI_USED_MODEL_ID)
                                            .takeIf { it.isNotBlank() },
                                    aiLlmProviderId =
                                        json
                                            .optString(FIELD_AI_LLM_PROVIDER_ID)
                                            .takeIf { it.isNotBlank() }
                                            ?.let(QuickAnswerLlmProviderId::fromStorageValue),
                                )
                            }
                    }

                    TYPE_CONTACT -> {
                        json
                            .optLong(FIELD_CONTACT_ID, -1L)
                            .takeIf { it >= 0L }
                            ?.let { Contact(it) }
                    }

                    TYPE_FILE -> {
                        json
                            .optString(FIELD_FILE_URI)
                            .takeIf { it.isNotBlank() }
                            ?.let { File(it) }
                    }

                    TYPE_SETTING -> {
                        json
                            .optString(FIELD_SETTING_ID)
                            .takeIf { it.isNotBlank() }
                            ?.let { Setting(it) }
                    }

                    TYPE_APP_SHORTCUT -> {
                        json
                            .optString(FIELD_SHORTCUT_KEY)
                            .takeIf { it.isNotBlank() }
                            ?.let { AppShortcut(it) }
                    }

                    TYPE_APP_SETTING -> {
                        json
                            .optString(FIELD_SETTING_ID)
                            .takeIf { it.isNotBlank() }
                            ?.let { AppSetting(it) }
                    }

                    TYPE_NOTE -> {
                        json
                            .optLong(FIELD_NOTE_ID, -1L)
                            .takeIf { it > 0L }
                            ?.let { Note(it) }
                    }

                    else -> {
                        null
                    }
                }
            }.getOrNull()
        }
    }
}

sealed class RecentSearchItem(
    open val entry: RecentSearchEntry,
) {
    data class Query(
        override val entry: RecentSearchEntry.Query,
    ) : RecentSearchItem(entry) {
        val value: String
            get() = entry.trimmedQuery
    }

    data class Contact(
        override val entry: RecentSearchEntry.Contact,
        val contact: ContactInfo,
    ) : RecentSearchItem(entry)

    data class File(
        override val entry: RecentSearchEntry.File,
        val file: DeviceFile,
    ) : RecentSearchItem(entry)

    data class Setting(
        override val entry: RecentSearchEntry.Setting,
        val setting: DeviceSetting,
    ) : RecentSearchItem(entry)

    data class AppShortcut(
        override val entry: RecentSearchEntry.AppShortcut,
        val shortcut: StaticShortcut,
    ) : RecentSearchItem(entry)

    data class AppSetting(
        override val entry: RecentSearchEntry.AppSetting,
        val setting: AppSettingResult,
    ) : RecentSearchItem(entry)

    data class Note(
        override val entry: RecentSearchEntry.Note,
        val note: NoteInfo,
    ) : RecentSearchItem(entry)
}
