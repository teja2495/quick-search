package com.tk.quicksearch.search.searchScreen.components

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import com.tk.quicksearch.searchEngines.AliasValidator.splitAliasCodes
import com.tk.quicksearch.tools.aiSearch.QuickSearchHelp
import java.util.Arrays
import java.util.Locale

@Composable
internal fun rememberAliasHighlightOutputTransformation(
    activeShortcutAliases: Set<String>,
    triggerWords: Collection<String>,
    isAliasSuffixEnabled: Boolean,
    highlightColor: Color,
): OutputTransformation {
    val suffixIndex =
        remember(activeShortcutAliases) {
            AliasMatchIndex.from(activeShortcutAliases)
        }
    val prefixIndex =
        remember(activeShortcutAliases, triggerWords) {
            if (triggerWords.isEmpty()) {
                suffixIndex
            } else {
                val combined = HashSet<String>(activeShortcutAliases.size + triggerWords.size * 2)
                combined.addAll(activeShortcutAliases)
                for (word in triggerWords) {
                    val split = splitAliasCodes(word)
                    for (i in split.indices) combined.add(split[i])
                }
                AliasMatchIndex.from(combined)
            }
        }
    return remember(prefixIndex, suffixIndex, isAliasSuffixEnabled, highlightColor) {
        AliasHighlightOutputTransformation(
            prefixIndex = prefixIndex,
            suffixIndex = suffixIndex,
            highlightColor = highlightColor,
            highlightSuffixAlias = isAliasSuffixEnabled,
        )
    }
}

/**
 * Compact O(1) exact + O(log N) prefix lookup table for search-bar alias highlighting.
 * Built once when aliases/triggers change so every keystroke avoids linear scans.
 */
@Stable
internal class AliasMatchIndex private constructor(
    private val exactSet: HashSet<String>,
    private val sortedAliases: Array<String>,
    private val hasNonAscii: Boolean,
) {
    val isEmpty: Boolean get() = sortedAliases.isEmpty()

    fun matchesExactOrPrefix(
        source: String,
        start: Int,
        end: Int,
        allowPrefix: Boolean,
    ): Boolean {
        if (sortedAliases.isEmpty() || start >= end) return false
        var hasUpperAscii = false
        var tokenHasNonAscii = false
        for (i in start until end) {
            val ch = source[i]
            if (ch >= '\u0080') {
                tokenHasNonAscii = true
                break
            }
            if (ch in 'A'..'Z') hasUpperAscii = true
        }
        if (tokenHasNonAscii || hasNonAscii) {
            val token = source.substring(start, end)
            for (i in sortedAliases.indices) {
                val alias = sortedAliases[i]
                if (token.equals(alias, ignoreCase = true) ||
                    (allowPrefix && alias.startsWith(token, ignoreCase = true))
                ) {
                    return true
                }
            }
            return false
        }
        val lowerToken =
            if (!hasUpperAscii) {
                if (start == 0 && end == source.length) source else source.substring(start, end)
            } else {
                val chars = CharArray(end - start)
                for (i in start until end) {
                    val ch = source[i]
                    chars[i - start] = if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch
                }
                String(chars)
            }
        if (exactSet.contains(lowerToken)) return true
        if (!allowPrefix) return false
        val idx = Arrays.binarySearch(sortedAliases, lowerToken)
        if (idx >= 0) return true
        val insertionPoint = -idx - 1
        return insertionPoint < sortedAliases.size && sortedAliases[insertionPoint].startsWith(lowerToken)
    }

    companion object {
        val EMPTY = AliasMatchIndex(HashSet(0), emptyArray(), hasNonAscii = false)

        fun from(aliases: Set<String>): AliasMatchIndex {
            if (aliases.isEmpty()) return EMPTY
            val exactSet = HashSet<String>(aliases.size * 2)
            var hasNonAscii = false
            for (raw in aliases) {
                if (raw.isEmpty()) continue
                var rawHasNonAscii = false
                for (i in 0 until raw.length) {
                    if (raw[i] >= '\u0080') {
                        rawHasNonAscii = true
                        hasNonAscii = true
                        break
                    }
                }
                val normalized =
                    if (rawHasNonAscii) raw.lowercase(Locale.getDefault()) else raw.lowercase(Locale.ROOT)
                exactSet.add(normalized)
            }
            if (exactSet.isEmpty()) return EMPTY
            val sorted = exactSet.toTypedArray()
            Arrays.sort(sorted)
            return AliasMatchIndex(exactSet = exactSet, sortedAliases = sorted, hasNonAscii = hasNonAscii)
        }
    }
}

/** Colors the alias the query starts or ends with; the text and cursor are left as typed. */
@Stable
private class AliasHighlightOutputTransformation(
    private val prefixIndex: AliasMatchIndex,
    private val suffixIndex: AliasMatchIndex,
    private val highlightColor: Color,
    private val highlightSuffixAlias: Boolean,
) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val highlightRange = resolveHighlightRange(asCharSequence().toString()) ?: return
        addStyle(SpanStyle(color = highlightColor), highlightRange.first, highlightRange.last + 1)
    }

    private fun resolveHighlightRange(query: String): IntRange? {
        val len = query.length
        if (len == 0) return null
        var leadingWhitespace = 0
        while (leadingWhitespace < len && query[leadingWhitespace].isWhitespace()) leadingWhitespace++
        if (leadingWhitespace == len) return null

        // The built-in @help alias wins; no other alias is highlighted alongside it.
        QuickSearchHelp.aliasRange(query)?.let { return it }

        var firstWhitespace = leadingWhitespace
        while (firstWhitespace < len && !query[firstWhitespace].isWhitespace()) firstWhitespace++
        val hasOnlyFirstToken = firstWhitespace == len

        if (prefixIndex.matchesExactOrPrefix(
                source = query,
                start = leadingWhitespace,
                end = firstWhitespace,
                allowPrefix = hasOnlyFirstToken,
            )
        ) {
            return leadingWhitespace until firstWhitespace
        }

        if (!highlightSuffixAlias || suffixIndex.isEmpty) return null
        return resolveSuffixRange(query)
    }

    private fun resolveSuffixRange(query: String): IntRange? {
        var end = query.length - 1
        while (end >= 0 && query[end].isWhitespace()) end--
        if (end < 0) return null

        val lastSpace = query.lastIndexOf(' ', startIndex = end)
        val lastWordStart = lastSpace + 1
        if (lastWordStart <= 0) return null

        var hasPrefixContent = false
        for (i in 0 until lastWordStart) {
            if (!query[i].isWhitespace()) {
                hasPrefixContent = true
                break
            }
        }
        if (!hasPrefixContent) return null

        val tokenEnd = end + 1
        if (suffixIndex.matchesExactOrPrefix(
                source = query,
                start = lastWordStart,
                end = tokenEnd,
                allowPrefix = true,
            )
        ) {
            return lastWordStart until tokenEnd
        }
        return null
    }
}
