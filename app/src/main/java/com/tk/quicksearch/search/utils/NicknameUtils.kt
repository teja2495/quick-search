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
    fun hasMultiple(nickname: String): Boolean {
        val firstComma = nickname.indexOf(SEPARATOR)
        if (firstComma < 0) return false
        val len = nickname.length
        var start = 0
        while (start < len && nickname[start].isWhitespace()) start++
        var end = len - 1
        while (end >= start && nickname[end].isWhitespace()) end--
        for (i in start..end) {
            if (nickname[i] != SEPARATOR) return true
        }
        return false
    }

    /** Splits a stored nickname into its individual aliases, dropping blanks and duplicates. */
    fun split(nickname: String?): List<String> {
        if (nickname.isNullOrBlank()) return emptyList()
        splitCache[nickname]?.let { return it }

        val result =
            if (!hasMultiple(nickname)) {
                val trimmed = nickname.trim()
                if (trimmed.isEmpty()) emptyList() else listOf(trimmed)
            } else {
                splitCommaSeparated(nickname)
            }
        if (splitCache.size >= MAX_CACHE_SIZE) splitCache.clear()
        splitCache[nickname] = result
        return result
    }

    /**
     * Normalizes user input for storage: trims each alias, drops blanks and duplicates, and
     * rejoins with ", ". Returns null when nothing usable remains (e.g. input was just commas).
     */
    fun normalizeInput(input: String?): String? {
        val parts = split(input)
        return when (parts.size) {
            0 -> null
            1 -> parts[0]
            else -> parts.joinToString(DISPLAY_SEPARATOR)
        }
    }

    /**
     * Renders a stored nickname as supporting search text: commas become word boundaries so token
     * coverage and fuzzy matching see separate words rather than one glued token.
     */
    fun searchText(nickname: String?): String? {
        if (nickname.isNullOrBlank()) return null
        if (!hasMultiple(nickname)) {
            return if (!nickname[0].isWhitespace() && !nickname[nickname.lastIndex].isWhitespace()) {
                nickname
            } else {
                nickname.trim().takeIf { it.isNotEmpty() }
            }
        }
        searchTextCache[nickname]?.let { return it.ifEmpty { null } }
        val joined = split(nickname).joinToString(" ")
        if (searchTextCache.size >= MAX_CACHE_SIZE) searchTextCache.clear()
        searchTextCache[nickname] = joined
        return joined.ifEmpty { null }
    }

    private fun splitCommaSeparated(nickname: String): List<String> {
        val len = nickname.length
        val result = ArrayList<String>(4)
        var start = 0
        while (start <= len) {
            val comma = nickname.indexOf(SEPARATOR, start).let { if (it < 0) len else it }
            var left = start
            while (left < comma && nickname[left].isWhitespace()) left++
            var right = comma
            while (right > left && nickname[right - 1].isWhitespace()) right--
            if (left < right) {
                val part = nickname.substring(left, right)
                if (!result.contains(part)) result.add(part)
            }
            if (comma == len) break
            start = comma + 1
        }
        return result
    }
}
