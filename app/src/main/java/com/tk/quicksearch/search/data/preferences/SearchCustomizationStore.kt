package com.tk.quicksearch.search.data.preferences

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.atomic.AtomicLong

/**
 * Small preference store for search indexes that are enumerated as a group.
 *
 * Nicknames, triggers and alias codes live here. Backups put them in the central preference
 * file, and [syncAfterImport] moves restored values into the index.
 */
internal class SearchCustomizationStore private constructor(context: Context, upgradeIndex: Boolean) {
    constructor(context: Context) : this(context, upgradeIndex = true)

    private val appContext = context.applicationContext
    private val indexedPrefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val legacyPrefs =
        appContext.getSharedPreferences(BasePreferences.PREFS_NAME, Context.MODE_PRIVATE)

    init {
        if (upgradeIndex) upgradeDualWrittenIndex()
    }

    /** The backing preferences instance, so process-wide caches can tell when it was replaced. */
    val preferencesIdentity: Any get() = indexedPrefs

    fun snapshot(): Map<String, *> = indexedPrefs.all.filterKeys { it != KEY_SCHEMA_VERSION }

    /** Unfiltered backing snapshot for internal index builders that already filter by key prefix. */
    fun rawSnapshot(): Map<String, *> = indexedPrefs.all

    fun registerChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        indexedPrefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun getString(key: String): String? = indexedPrefs.getString(key, null)

    fun putString(
        key: String,
        value: String?,
    ) {
        // Skip writes that change nothing, so they don't invalidate caches keyed on [version].
        if (value == null) {
            if (!indexedPrefs.contains(key)) return
        } else if (indexedPrefs.getString(key, null) == value) {
            return
        }
        val indexedEditor = indexedPrefs.edit()
        if (value == null) indexedEditor.remove(key) else indexedEditor.putString(key, value)
        // apply() updates the in-memory map before returning, so a reader that sees the new
        // version also reads the new value.
        indexedEditor.apply()
        markChanged()
    }

    private fun upgradeDualWrittenIndex() {
        if (upgradedPreferences === indexedPrefs) return
        if (indexedPrefs.getInt(KEY_SCHEMA_VERSION, 0) != DUAL_WRITTEN_SCHEMA) {
            upgradedPreferences = indexedPrefs
            return
        }
        synchronized(migrationLock) {
            if (indexedPrefs.getInt(KEY_SCHEMA_VERSION, 0) != DUAL_WRITTEN_SCHEMA) {
                upgradedPreferences = indexedPrefs
                return
            }
            // Schema 1 dual-wrote both files, so the index already holds the current values;
            // only copy what it lacks, then drop the legacy copies.
            val legacyKeys = legacyPrefs.all.filterKeys(::isIndexedKey)
            val indexEditor = indexedPrefs.edit()
            legacyKeys.forEach { (key, value) ->
                if (value is String && !indexedPrefs.contains(key)) indexEditor.putString(key, value)
            }
            if (!indexEditor.putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION).commit()) return
            upgradedPreferences = indexedPrefs
            markChanged()
            if (legacyKeys.isNotEmpty()) {
                legacyPrefs.edit().apply { legacyKeys.keys.forEach(::remove) }.commit()
            }
        }
    }

    companion object {
        const val PREFS_NAME = "search_customization_index"
        private const val KEY_SCHEMA_VERSION = "schema_version"
        private const val DUAL_WRITTEN_SCHEMA = 1
        private const val SCHEMA_VERSION = 2
        private val migrationLock = Any()
        private val writeVersion = AtomicLong()

        @Volatile
        private var upgradedPreferences: Any? = null

        /**
         * Process-wide count of writes to the index. Every write goes through this class, so
         * caches compare it instead of copying and diffing the whole store.
         */
        val version: Long get() = writeVersion.get()

        fun markChanged() {
            writeVersion.incrementAndGet()
        }
        private val INDEXED_PREFIXES =
            listOf(
                BasePreferences.KEY_ALIAS_CODE_PREFIX,
                BasePreferences.KEY_NICKNAME_APP_PREFIX,
                BasePreferences.KEY_NICKNAME_CONTACT_PREFIX,
                BasePreferences.KEY_NICKNAME_FILE_PREFIX,
                BasePreferences.KEY_NICKNAME_SETTING_PREFIX,
                BasePreferences.KEY_NICKNAME_CALENDAR_EVENT_PREFIX,
                BasePreferences.KEY_TRIGGER_APP_PREFIX,
                BasePreferences.KEY_TRIGGER_CONTACT_PREFIX,
                BasePreferences.KEY_TRIGGER_FILE_PREFIX,
                BasePreferences.KEY_TRIGGER_SETTING_PREFIX,
                BasePreferences.KEY_TRIGGER_NOTE_PREFIX,
            )

        fun isIndexedKey(key: String): Boolean = INDEXED_PREFIXES.any(key::startsWith)

        /**
         * Backups carry these keys in the central preference file. After a restore wrote them
         * there, move them into the index so they replace the current values. A full restore
         * replaces everything, so it also drops index entries the backup doesn't have.
         */
        fun syncAfterImport(
            context: Context,
            fullRestore: Boolean,
        ) {
            val store = SearchCustomizationStore(context, upgradeIndex = false)
            synchronized(migrationLock) {
                val imported = store.legacyPrefs.all.filterKeys(::isIndexedKey)
                val indexEditor = store.indexedPrefs.edit()
                if (fullRestore) store.snapshot().keys.forEach(indexEditor::remove)
                imported.forEach { (key, value) ->
                    if (value is String) indexEditor.putString(key, value)
                }
                indexEditor.putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
                if (!indexEditor.commit()) error("Failed to import search customizations")
                markChanged()
                if (imported.isNotEmpty()) {
                    store.legacyPrefs.edit().apply { imported.keys.forEach(::remove) }.commit()
                }
            }
        }
    }
}

/**
 * A process-wide value built from one [SearchCustomizationStore] snapshot and rebuilt lazily on the
 * first read after [SearchCustomizationStore.version] changes.
 */
internal class CustomizationIndexCache<T : Any>(
    private val build: (SearchCustomizationStore) -> T,
) {
    private class Entry<T>(val version: Long, val source: Any, val value: T)

    @Volatile
    private var entry: Entry<T>? = null

    fun get(store: SearchCustomizationStore): T {
        entry?.takeIf { it.isCurrent(store) }?.let { return it.value }
        return synchronized(this) {
            entry?.takeIf { it.isCurrent(store) }?.value
                ?: run {
                    // Read the version before the snapshot: a write that lands in between leaves the entry
                    // stamped older than its data, which costs one extra rebuild instead of a stale read.
                    val version = SearchCustomizationStore.version
                    build(store).also { entry = Entry(version, store.preferencesIdentity, it) }
                }
        }
    }

    // The source check only matters when the preferences object is replaced (a new Application in tests).
    private fun Entry<T>.isCurrent(store: SearchCustomizationStore): Boolean =
        version == SearchCustomizationStore.version && source === store.preferencesIdentity
}
