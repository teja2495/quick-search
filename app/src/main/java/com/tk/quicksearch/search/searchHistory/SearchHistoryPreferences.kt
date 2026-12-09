package com.tk.quicksearch.search.searchHistory

import android.content.Context
import com.tk.quicksearch.search.data.preferences.BasePreferences

/**
 * Preferences for recent search queries.
 */
class SearchHistoryPreferences(
    context: Context,
) : BasePreferences(context) {
    companion object {
        private const val MAX_RECENT_QUERIES = 15

        // History is read-modified-written from Main and IO through separate instances; one
        // process-wide lock keeps concurrent writers from dropping each other's entries.
        private val writeLock = Any()
    }

    // ============================================================================
    // Recent Queries Preferences
    // ============================================================================

    /**
     * Get the list of recent search entries (up to 15).
     * Returns an empty list if no recent entries exist.
     */
    fun getRecentItems(): List<RecentSearchEntry> {
        val rawItems =
            com.tk.quicksearch.search.data.preferences.PreferenceUtils.getStringListPref(
                sessionPrefs,
                BasePreferences.KEY_RECENT_QUERIES,
            )
        return rawItems.mapNotNull { RecentSearchEntry.fromRaw(it) }
    }

    /**
     * Add a new recent item to the list.
     * Maintains only the last 15 items, with the newest first.
     * Duplicates are moved to the front rather than being added again.
     */
    fun addRecentItem(entry: RecentSearchEntry) {
        if (!areRecentQueriesEnabled()) return
        if (entry is RecentSearchEntry.Query && entry.trimmedQuery.isBlank()) return

        synchronized(writeLock) { writeRecentItem(entry) }
    }

    private fun writeRecentItem(entry: RecentSearchEntry) {
        val currentItems = getRecentItems().toMutableList()

        currentItems.removeAll { it.stableKey == entry.stableKey }

        currentItems.add(0, entry)

        val limitedItems = currentItems.take(MAX_RECENT_QUERIES)

        val serialized = limitedItems.map { it.toJsonString() }
        com.tk.quicksearch.search.data.preferences.PreferenceUtils.setStringListPref(
            sessionPrefs,
            BasePreferences.KEY_RECENT_QUERIES,
            serialized,
        )
    }

    /**
     * Clear all recent queries.
     */
    fun clearRecentQueries() = synchronized(writeLock) {
        com.tk.quicksearch.search.data.preferences.PreferenceUtils.setStringListPref(
            sessionPrefs,
            BasePreferences.KEY_RECENT_QUERIES,
            emptyList<String>(),
        )
    }

    /**
     * Delete a specific recent item from the list.
     */
    fun deleteRecentItem(entry: RecentSearchEntry) = synchronized(writeLock) {
        val currentItems = getRecentItems().toMutableList()
        currentItems.removeAll { it.stableKey == entry.stableKey }
        val serialized = currentItems.map { it.toJsonString() }
        com.tk.quicksearch.search.data.preferences.PreferenceUtils.setStringListPref(
            sessionPrefs,
            BasePreferences.KEY_RECENT_QUERIES,
            serialized,
        )
    }

    /**
     * Check if recent queries feature is enabled.
     * Default is true.
     */
    fun areRecentQueriesEnabled(): Boolean = getBooleanPref(BasePreferences.KEY_RECENT_QUERIES_ENABLED, true)

    /**
     * Set whether recent queries feature is enabled.
     */
    fun setRecentQueriesEnabled(enabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_RECENT_QUERIES_ENABLED, enabled)
    }

    /** The search history tab last selected in the expanded card; the collapsed card shows it too. */
    fun getSelectedTab(): SearchHistoryTab {
        val raw = prefs.getString(BasePreferences.KEY_SEARCH_HISTORY_SELECTED_TAB, null)
        return SearchHistoryTab.entries.firstOrNull { it.name == raw } ?: SearchHistoryTab.SEARCHES
    }

    fun setSelectedTab(tab: SearchHistoryTab) {
        prefs.edit().putString(BasePreferences.KEY_SEARCH_HISTORY_SELECTED_TAB, tab.name).apply()
    }

}
