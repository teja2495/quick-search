package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale

/**
 * Centralized validation and normalization for search engine shortcuts. Consolidates all shortcut
 * validation logic to ensure consistency across the app.
 *
 * An alias or trigger can hold several words separated by commas ("yt,tube"); each one works on
 * its own. They are stored as one comma-joined string.
 */
object AliasValidator {
    const val ALIAS_SEPARATOR = ','

    /** Lowercases and removes whitespace, keeping commas. */
    fun sanitizeAliasInput(input: String): String = sanitizeAliasRange(input, 0, input.length)

    /**
     * Splits a comma-separated alias string into its distinct, non-empty aliases. An unbroken run of
     * commas (",", ",,") is itself the alias; commas only separate when there are other characters.
     */
    fun splitAliasCodes(input: String): List<String> {
        val len = input.length
        if (len == 0) return emptyList()
        val firstComma = input.indexOf(ALIAS_SEPARATOR)
        if (firstComma < 0 || isOnlyCommas(input)) {
            val sanitized = sanitizeAliasRange(input, 0, len)
            return if (sanitized.isEmpty()) emptyList() else listOf(sanitized)
        }
        val result = ArrayList<String>(4)
        var start = 0
        var comma = firstComma
        while (true) {
            val part = sanitizeAliasRange(input, start, comma)
            if (part.isNotEmpty() && !result.contains(part)) {
                result.add(part)
            }
            start = comma + 1
            if (start >= len) break
            comma = input.indexOf(ALIAS_SEPARATOR, start)
            if (comma < 0) {
                val tail = sanitizeAliasRange(input, start, len)
                if (tail.isNotEmpty() && !result.contains(tail)) {
                    result.add(tail)
                }
                break
            }
        }
        return result
    }

    /**
     * Normalizes shortcut input for storage: lowercased, whitespace removed, and every alias in a
     * comma-separated list kept once with empty entries dropped.
     */
    fun normalizeShortcutCodeInput(input: String): String {
        val codes = splitAliasCodes(input)
        return when (codes.size) {
            0 -> ""
            1 -> codes[0]
            else -> codes.joinToString(ALIAS_SEPARATOR.toString())
        }
    }

    /** Validates non-search-engine aliases. Any non-empty normalized code is allowed. */
    fun isValidGeneralAliasCode(input: String): Boolean {
        val len = input.length
        var start = 0
        while (start < len && input[start].isWhitespace()) start++
        if (start == len) return false
        var end = len - 1
        while (end > start && input[end].isWhitespace()) end--
        var allCommas = true
        for (i in start..end) {
            val ch = input[i]
            if (ch != ALIAS_SEPARATOR && !ch.isWhitespace()) return true
            if (ch != ALIAS_SEPARATOR) allCommas = false
        }
        return allCommas
    }

    /** Returns true when any of the new aliases exactly matches an existing alias (case/whitespace-insensitive). */
    fun hasExactAliasConflict(
        newAlias: String,
        existingAliases: Map<String, String>,
    ): Boolean {
        val newCodes = splitAliasCodes(newAlias)
        if (newCodes.isEmpty()) return false
        if (newCodes.size == 1) {
            val target = newCodes[0]
            for (existing in existingAliases.values) {
                if (splitAliasCodes(existing).contains(target)) return true
            }
            return false
        }
        val newSet = HashSet<String>(newCodes.size * 2).apply { addAll(newCodes) }
        for (existing in existingAliases.values) {
            val existingCodes = splitAliasCodes(existing)
            for (i in existingCodes.indices) {
                if (existingCodes[i] in newSet) return true
            }
        }
        return false
    }

    /** Returns true when any of the new aliases would use the same leading token as an existing trigger. */
    fun hasTriggerAliasConflict(
        newAlias: String,
        triggerWords: Collection<String>,
    ): Boolean {
        val newCodes = splitAliasCodes(newAlias)
        if (newCodes.isEmpty() || triggerWords.isEmpty()) return false
        val aliasTokens = HashSet<String>(newCodes.size * 2)
        for (i in newCodes.indices) {
            conflictToken(newCodes[i])?.let(aliasTokens::add)
        }
        if (aliasTokens.isEmpty()) return false

        for (triggerWord in triggerWords) {
            val triggerCodes = splitAliasCodes(triggerWord)
            for (i in triggerCodes.indices) {
                val token = conflictToken(triggerCodes[i])
                if (token != null && token in aliasTokens) return true
            }
        }
        return false
    }

    private fun sanitizeAliasRange(
        input: String,
        start: Int,
        end: Int,
    ): String {
        if (start >= end) return ""
        var needsRewrite = false
        for (i in start until end) {
            val ch = input[i]
            if (ch >= '\u0080') {
                val slice = if (start == 0 && end == input.length) input else input.substring(start, end)
                return slice.lowercase(Locale.getDefault()).filterNot { it.isWhitespace() }
            }
            if (ch in 'A'..'Z' || ch.isWhitespace()) {
                needsRewrite = true
            }
        }
        if (!needsRewrite) {
            return if (start == 0 && end == input.length) input else input.substring(start, end)
        }
        val sb = StringBuilder(end - start)
        for (i in start until end) {
            val ch = input[i]
            if (!ch.isWhitespace()) {
                sb.append(if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch)
            }
        }
        return sb.toString()
    }

    private fun isOnlyCommas(input: String): Boolean {
        val len = input.length
        var start = 0
        while (start < len && input[start].isWhitespace()) start++
        var end = len - 1
        while (end >= start && input[end].isWhitespace()) end--
        for (i in start..end) {
            if (input[i] != ALIAS_SEPARATOR) return false
        }
        return true
    }

    private fun conflictToken(word: String): String? =
        SearchTextNormalizer.normalizeForSearch(word).trim().substringBefore(' ').takeIf { it.isNotBlank() }
}
