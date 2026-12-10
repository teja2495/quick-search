package com.tk.quicksearch.searchEngines

import java.util.Locale

data class ParsedAliasMatch<T>(
    val queryWithoutAlias: String,
    val target: T,
)

internal object AliasParser {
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

        var prevWordEnd = lastWordStart - 1
        while (prevWordEnd >= 0 && query[prevWordEnd].isWhitespace()) prevWordEnd--
        if (prevWordEnd < 0) return null

        val suffix = lowercaseSlice(query, lastWordStart, end + 1)
        val match = aliases[suffix] ?: return null

        var firstNonWs = 0
        while (firstNonWs < prevWordEnd && query[firstNonWs].isWhitespace()) firstNonWs++

        return ParsedAliasMatch(
            queryWithoutAlias = collapseWhitespaceSlice(query, firstNonWs, prevWordEnd + 1),
            target = match,
        )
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

        val prefix = lowercaseSlice(query, start, sep)
        val match = aliases[prefix] ?: return null

        var restStart = sep + 1
        while (restStart < len && query[restStart].isWhitespace()) restStart++

        return ParsedAliasMatch(
            queryWithoutAlias = if (restStart == len) "" else query.substring(restStart),
            target = match,
        )
    }

    private fun lowercaseSlice(
        source: String,
        start: Int,
        end: Int,
    ): String {
        var hasUpperAscii = false
        for (i in start until end) {
            val ch = source[i]
            if (ch >= '\u0080') {
                return source.substring(start, end).lowercase(Locale.getDefault())
            }
            if (ch in 'A'..'Z') hasUpperAscii = true
        }
        if (!hasUpperAscii) {
            return if (start == 0 && end == source.length) source else source.substring(start, end)
        }
        val chars = CharArray(end - start)
        for (i in start until end) {
            val ch = source[i]
            chars[i - start] = if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch
        }
        return String(chars)
    }

    private fun collapseWhitespaceSlice(
        source: String,
        start: Int,
        end: Int,
    ): String {
        var needsCollapse = false
        var prevSpace = false
        for (i in start until end) {
            val ch = source[i]
            if (ch.isWhitespace()) {
                if (ch != ' ' || prevSpace) {
                    needsCollapse = true
                    break
                }
                prevSpace = true
            } else {
                prevSpace = false
            }
        }
        if (!needsCollapse) return source.substring(start, end)
        val sb = StringBuilder(end - start)
        var inSpace = false
        for (i in start until end) {
            val ch = source[i]
            if (ch.isWhitespace()) {
                if (!inSpace) {
                    sb.append(' ')
                    inSpace = true
                }
            } else {
                sb.append(ch)
                inSpace = false
            }
        }
        return sb.toString()
    }
}
