package com.tk.quicksearch.search.core

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** A query the user just entered, which may open its top result once. */
internal data class AutoOpenQuery(val text: String, val isSpoken: Boolean)

/**
 * The query the user last typed or spoke and that may still open its top result. Only the search
 * field and voice input set it, so a retained, restored, or tapped query never opens anything.
 */
@Stable
internal class AutoOpenQueryTracker {
    var pendingQuery by mutableStateOf<AutoOpenQuery?>(null)
        private set

    fun onTyped(previousQuery: String, query: String) {
        pendingQuery = if (isAutoOpenEdit(previousQuery, query)) AutoOpenQuery(query, isSpoken = false) else null
    }

    fun onSpoken(query: String) {
        pendingQuery = if (query.isNotBlank()) AutoOpenQuery(query, isSpoken = true) else null
    }

    fun consume() {
        pendingQuery = null
    }
}

/** Deleting text only clears the way for the next word, so it doesn't count as finishing a query. */
private fun isAutoOpenEdit(previousQuery: String, query: String): Boolean =
    query.isNotBlank() && !previousQuery.startsWith(query)

/** The tracker of the surface's [SearchViewModel], which also hears voice input started outside the screen. */
internal val LocalAutoOpenQueryTracker = staticCompositionLocalOf { AutoOpenQueryTracker() }
