package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Preferences for managing nicknames for apps, app shortcuts, contacts, files, and settings.
 *
 * Reads are served from one process-wide [NicknameIndex], so every instance (the search
 * ViewModels, Settings screens) sees the same data without keeping its own copy. The index is
 * rebuilt lazily when [SearchCustomizationStore.version] shows that any write landed.
 */
class NicknamePreferences(
    context: Context,
) : BasePreferences(context) {
    private val customizationStore = SearchCustomizationStore(context)

    private val index: NicknameIndex get() = NicknameIndexCache.get(customizationStore)

    /** Forces the next read to rebuild the index, e.g. after a settings import. */
    fun reloadCaches() {
        SearchCustomizationStore.markChanged()
    }

    // ============================================================================
    // Nickname Preferences
    // ============================================================================

    // App nicknames are keyed by AppInfo.launchCountKey(): the package name, plus ":<userId>" for
    // cloned and work-profile apps. Rows read this during composition, so it is a map lookup.
    fun getAppNickname(appKey: String): String? = index.apps[appKey]

    fun setAppNickname(
        appKey: String,
        nickname: String?,
    ) {
        write("${BasePreferences.KEY_NICKNAME_APP_PREFIX}$appKey", nickname)
    }

    /** Changes whenever any nickname, trigger or alias entry is written. */
    fun getSearchCustomizationVersion(): Long = SearchCustomizationStore.version

    fun getAllAppNicknames(): Map<String, String> = index.apps

    fun getAppShortcutNickname(shortcutId: String): String? = index.appShortcuts[shortcutId]

    fun setAppShortcutNickname(
        shortcutId: String,
        nickname: String?,
    ) {
        write("${BasePreferences.KEY_NICKNAME_APP_SHORTCUT_PREFIX}$shortcutId", nickname)
    }

    fun getAllAppShortcutNicknames(): Map<String, String> = index.appShortcuts

    fun getAllContactNicknames(): Map<Long, String> = index.contacts

    fun getContactNickname(contactId: Long): String? = index.contacts[contactId]

    fun setContactNickname(
        contactId: Long,
        nickname: String?,
    ) {
        write("${BasePreferences.KEY_NICKNAME_CONTACT_PREFIX}$contactId", nickname)
    }

    fun getAllFileNicknames(): Map<String, String> = index.files

    /** File nicknames pre-indexed by MediaStore ID, computed once per customization write. */
    fun getAllFileNicknamesById(): Map<Long, String> = index.filesByMediaStoreId

    fun getFileNickname(uri: String): String? = index.files[uri]

    fun setFileNickname(
        uri: String,
        nickname: String?,
    ) {
        write("${BasePreferences.KEY_NICKNAME_FILE_PREFIX}$uri", nickname)
    }

    fun getAllSettingNicknames(): Map<String, String> = index.settings

    fun getSettingNickname(id: String): String? = index.settings[id]

    fun setSettingNickname(
        id: String,
        nickname: String?,
    ) {
        write("${BasePreferences.KEY_NICKNAME_SETTING_PREFIX}$id", nickname)
    }

    fun getAllCalendarEventNicknames(): Map<Long, String> = index.calendarEvents

    fun getCalendarEventNickname(eventId: Long): String? = index.calendarEvents[eventId]

    fun setCalendarEventNickname(
        eventId: Long,
        nickname: String?,
    ) {
        write("${BasePreferences.KEY_NICKNAME_CALENDAR_EVENT_PREFIX}$eventId", nickname)
    }

    /** Whether any item of any type has a nickname, without copying the maps. */
    fun hasAnyNickname(): Boolean = index.hasAny

    /** Finds contact IDs that have nicknames matching the query. */
    fun findContactsWithMatchingNickname(query: String): Set<Long> = findMatching(index.contacts, query)

    /** Finds file URIs that have nicknames matching the query. */
    fun findFilesWithMatchingNickname(query: String): Set<String> = findMatching(index.files, query)

    /** Finds settings that have nicknames matching the query. */
    fun findSettingsWithMatchingNickname(query: String): Set<String> = findMatching(index.settings, query)

    /** Finds calendar event IDs that have nicknames matching the query. */
    fun findCalendarEventsWithMatchingNickname(query: String): Set<Long> = findMatching(index.calendarEvents, query)

    // The store bumps its version on every write, so the next read rebuilds the shared index.
    private fun write(
        key: String,
        nickname: String?,
    ) {
        customizationStore.putString(key, NicknameUtils.normalizeInput(nickname))
    }

    private fun <K> findMatching(
        nicknames: Map<K, String>,
        query: String,
    ): Set<K> {
        if (nicknames.isEmpty()) return emptySet()
        val normalizedQuery = SearchTextNormalizer.normalizeForSearch(query).trim()
        if (normalizedQuery.isEmpty()) return emptySet()
        val compactQuery = SearchTextNormalizer.removeSearchWhitespace(normalizedQuery)

        var matching: HashSet<K>? = null
        for ((id, nickname) in nicknames) {
            if (nicknameMatchesQuery(nickname, normalizedQuery, compactQuery)) {
                (matching ?: HashSet<K>(4).also { matching = it }).add(id)
            }
        }
        return matching ?: emptySet()
    }

    private fun nicknameMatchesQuery(
        nickname: String,
        normalizedQuery: String,
        compactQuery: String,
    ): Boolean {
        val aliases = normalizedAliases(nickname)
        for (i in aliases.indices) {
            val alias = aliases[i]
            if (alias.normalized.contains(normalizedQuery) || alias.compact.contains(compactQuery)) {
                return true
            }
        }
        return false
    }

    private class NormalizedAlias(
        val normalized: String,
        val compact: String,
    )

    /** Immutable view of every nickname, built from one store snapshot. */
    private class NicknameIndex(
        val version: Long,
        val source: Any,
        val apps: Map<String, String>,
        val appShortcuts: Map<String, String>,
        val contacts: Map<Long, String>,
        val files: Map<String, String>,
        val filesByMediaStoreId: Map<Long, String>,
        val settings: Map<String, String>,
        val calendarEvents: Map<Long, String>,
    ) {
        val hasAny: Boolean =
            apps.isNotEmpty() || appShortcuts.isNotEmpty() || contacts.isNotEmpty() ||
                files.isNotEmpty() || settings.isNotEmpty() || calendarEvents.isNotEmpty()
    }

    private object NicknameIndexCache {
        private val lock = Any()

        @Volatile
        private var index: NicknameIndex? = null

        fun get(store: SearchCustomizationStore): NicknameIndex {
            val current = index
            if (current != null && isCurrent(current, store)) return current
            return synchronized(lock) {
                index?.takeIf { isCurrent(it, store) }
                    ?: build(store).also { index = it }
            }
        }

        // The source check only matters when the preferences object is replaced (a new
        // Application in tests).
        private fun isCurrent(
            index: NicknameIndex,
            store: SearchCustomizationStore,
        ): Boolean = index.version == SearchCustomizationStore.version && index.source === store.preferencesIdentity

        private fun build(store: SearchCustomizationStore): NicknameIndex {
            // Read the version before the snapshot: a write that lands in between leaves the index
            // stamped older than its data, which costs one extra rebuild instead of a stale read.
            val version = SearchCustomizationStore.version
            val apps = HashMap<String, String>()
            val appShortcuts = HashMap<String, String>()
            val contacts = HashMap<Long, String>()
            val files = HashMap<String, String>()
            val filesByMediaStoreId = HashMap<Long, String>()
            val settings = HashMap<String, String>()
            val calendarEvents = HashMap<Long, String>()
            for ((key, value) in store.rawSnapshot()) {
                if (value !is String) continue
                when {
                    // The shortcut prefix extends the app prefix, so check it first.
                    key.startsWith(BasePreferences.KEY_NICKNAME_APP_SHORTCUT_PREFIX) ->
                        appShortcuts[key.removePrefix(BasePreferences.KEY_NICKNAME_APP_SHORTCUT_PREFIX)] = value

                    key.startsWith(BasePreferences.KEY_NICKNAME_APP_PREFIX) ->
                        apps[key.removePrefix(BasePreferences.KEY_NICKNAME_APP_PREFIX)] = value

                    key.startsWith(BasePreferences.KEY_NICKNAME_CONTACT_PREFIX) ->
                        key.removePrefix(BasePreferences.KEY_NICKNAME_CONTACT_PREFIX).toLongOrNull()?.let {
                            contacts[it] = value
                        }

                    key.startsWith(BasePreferences.KEY_NICKNAME_FILE_PREFIX) -> {
                        val uri = key.removePrefix(BasePreferences.KEY_NICKNAME_FILE_PREFIX)
                        files[uri] = value
                        com.tk.quicksearch.search.data.FileSearchRepository.parseMediaStoreFileId(uri)?.let { id ->
                            filesByMediaStoreId[id] = value
                        }
                    }

                    key.startsWith(BasePreferences.KEY_NICKNAME_SETTING_PREFIX) ->
                        settings[key.removePrefix(BasePreferences.KEY_NICKNAME_SETTING_PREFIX)] = value

                    key.startsWith(BasePreferences.KEY_NICKNAME_CALENDAR_EVENT_PREFIX) ->
                        key.removePrefix(BasePreferences.KEY_NICKNAME_CALENDAR_EVENT_PREFIX).toLongOrNull()?.let {
                            calendarEvents[it] = value
                        }
                }
            }
            return NicknameIndex(
                version = version,
                source = store.preferencesIdentity,
                apps = apps,
                appShortcuts = appShortcuts,
                contacts = contacts,
                files = files,
                filesByMediaStoreId = filesByMediaStoreId,
                settings = settings,
                calendarEvents = calendarEvents,
            )
        }
    }

    private companion object {
        private const val MAX_NORMALIZED_ALIAS_CACHE_SIZE = 2_048
        private val normalizedAliasCache = ConcurrentHashMap<String, List<NormalizedAlias>>()

        /** Normalizing is pure, so each saved nickname is normalized once instead of per query. */
        fun normalizedAliases(nickname: String): List<NormalizedAlias> =
            normalizedAliasCache[nickname] ?: run {
                val aliases = if (NicknameUtils.hasMultiple(nickname)) NicknameUtils.split(nickname) else listOf(nickname)
                val normalized =
                    aliases.map { alias ->
                        val normalizedAlias = SearchTextNormalizer.normalizeForSearch(alias)
                        NormalizedAlias(normalizedAlias, SearchTextNormalizer.removeSearchWhitespace(normalizedAlias))
                    }
                if (normalizedAliasCache.size >= MAX_NORMALIZED_ALIAS_CACHE_SIZE) normalizedAliasCache.clear()
                normalizedAliasCache[nickname] = normalized
                normalized
            }
    }
}
