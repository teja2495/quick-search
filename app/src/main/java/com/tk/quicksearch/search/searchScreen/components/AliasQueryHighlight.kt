package com.tk.quicksearch.search.searchScreen.components

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import com.tk.quicksearch.search.utils.lowercaseRange
import com.tk.quicksearch.searchEngines.AliasValidator.splitAliasCodes
import com.tk.quicksearch.tools.quickAnswer.QuickSearchHelp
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
                val combined = HashSet(activeShortcutAliases)
                triggerWords.flatMapTo(combined) { splitAliasCodes(it) }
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
    private val exactSet: Set<String>,
    private val sortedAliases: Array<String>,
) {
    val isEmpty: Boolean get() = sortedAliases.isEmpty()

    fun matchesExactOrPrefix(
        source: String,
        start: Int,
        end: Int,
        allowPrefix: Boolean,
    ): Boolean {
        if (sortedAliases.isEmpty() || start >= end) return false
        val token = source.lowercaseRange(start, end)
        if (token in exactSet) return true
        if (!allowPrefix) return false
        val insertionPoint = -Arrays.binarySearch(sortedAliases, token) - 1
        return insertionPoint < sortedAliases.size && sortedAliases[insertionPoint].startsWith(token)
    }

    companion object {
        val EMPTY = AliasMatchIndex(emptySet(), emptyArray())

        fun from(aliases: Set<String>): AliasMatchIndex {
            val exactSet = aliases.mapNotNullTo(HashSet()) { raw -> raw.lowercase(Locale.getDefault()).ifEmpty { null } }
            if (exactSet.isEmpty()) return EMPTY
            return AliasMatchIndex(exactSet, exactSet.toTypedArray().apply { sort() })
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

        if ((0 until lastWordStart).all { query[it].isWhitespace() }) return null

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
