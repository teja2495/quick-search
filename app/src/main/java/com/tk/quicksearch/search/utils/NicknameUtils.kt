package com.tk.quicksearch.search.utils

import java.util.concurrent.ConcurrentHashMap

/**
 * Nicknames are stored as a single comma-separated string so that one item can be reached by
 * several aliases ("tv, remote"). Storage stays a plain string for backward compatibility; the
 * split happens on read and is cached for hot search loops.
 */
object NicknameUtils {
    private const val SEPARATOR = ','
    private const val DISPLAY_SEPARATOR = ", "
    private const val MAX_CACHE_SIZE = 1_024

    private val splitCache = ConcurrentHashMap<String, List<String>>()
    private val searchTextCache = ConcurrentHashMap<String, String>()

    /**
     * True when the stored value holds more than one alias and therefore needs splitting. An
     * unbroken run of commas (",", ",,") is itself the nickname; commas only separate when there
     * are other characters.
     */
    fun hasMultiple(nickname: String): Boolean =
        nickname.indexOf(SEPARATOR) >= 0 && !nickname.trim().all { it == SEPARATOR }

    /** Splits a stored nickname into its individual aliases, dropping blanks and duplicates. */
    fun split(nickname: String?): List<String> {
        if (nickname.isNullOrBlank()) return emptyList()
        if (!hasMultiple(nickname)) return listOf(nickname.trim())
        return splitCache.cached(nickname) {
            nickname.split(SEPARATOR).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        }
    }

    /**
     * Normalizes user input for storage: trims each alias, drops blanks and duplicates, and
     * rejoins with ", ". Returns null when nothing usable remains (e.g. input was just commas).
     */
    fun normalizeInput(input: String?): String? =
        split(input).takeIf { it.isNotEmpty() }?.joinToString(DISPLAY_SEPARATOR)

    /**
     * Renders a stored nickname as supporting search text: commas become word boundaries so token
     * coverage and fuzzy matching see separate words rather than one glued token.
     */
    fun searchText(nickname: String?): String? {
        if (nickname.isNullOrBlank()) return null
        if (!hasMultiple(nickname)) return nickname.trim()
        return searchTextCache.cached(nickname) { split(nickname).joinToString(" ") }.ifEmpty { null }
    }

    private fun <V : Any> ConcurrentHashMap<String, V>.cached(key: String, compute: () -> V): V =
        this[key] ?: compute().also {
            if (size >= MAX_CACHE_SIZE) clear()
            this[key] = it
        }
}
