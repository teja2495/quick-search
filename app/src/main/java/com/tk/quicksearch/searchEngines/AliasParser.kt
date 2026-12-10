package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.search.utils.lowercaseRange

data class ParsedAliasMatch<T>(
    val queryWithoutAlias: String,
    val target: T,
)

internal object AliasParser {
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun <T> detectSuffixAlias(
        query: String,
        aliases: Map<String, T>,
        requireTrailingSpace: Boolean = true,
    ): ParsedAliasMatch<T>? {
        val len = query.length
        if (len == 0 || aliases.isEmpty()) return null

        // End aliases trigger only after the user types a trailing space (when enabled).
        if (requireTrailingSpace && !query[len - 1].isWhitespace()) return null

        var end = len - 1
        while (end >= 0 && query[end].isWhitespace()) end--
        if (end < 0) return null

        var lastWordStart = end
        while (lastWordStart > 0 && !query[lastWordStart - 1].isWhitespace()) lastWordStart--
        if (lastWordStart == 0) return null

        val suffix = query.lowercaseRange(lastWordStart, end + 1)
        val match = aliases[suffix] ?: return null
        val rest = query.substring(0, lastWordStart).trim()
        if (rest.isEmpty()) return null
        return ParsedAliasMatch(queryWithoutAlias = rest.replace(WHITESPACE_REGEX, " "), target = match)
    }

    fun <T> detectPrefixAlias(
        query: String,
        aliases: Map<String, T>,
    ): ParsedAliasMatch<T>? {
        val len = query.length
        if (len == 0 || aliases.isEmpty()) return null

        var start = 0
        while (start < len && query[start].isWhitespace()) start++
        if (start == len) return null

        // Start aliases trigger only after the user types a separating space.
        var sep = start
        while (sep < len && !query[sep].isWhitespace()) sep++
        if (sep == len) return null

        val prefix = query.lowercaseRange(start, sep)
        val match = aliases[prefix] ?: return null

        var restStart = sep + 1
        while (restStart < len && query[restStart].isWhitespace()) restStart++

        return ParsedAliasMatch(
            queryWithoutAlias = if (restStart == len) "" else query.substring(restStart),
            target = match,
        )
    }
}
