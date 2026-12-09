package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextNormalizer

/**
 * Matches app names and nicknames abbreviated by keeping their start and end and skipping the
 * middle, e.g. "oban" -> "Obsidian" or "myes" -> nickname "MyNotes".
 */
object AppNameAbbreviation {
    private const val MIN_QUERY_LENGTH = 4
    private const val MIN_EDGE_LENGTH = 2

    // Skipping a single character is a typo, which stays with fuzzy search and its settings.
    private const val MIN_SKIPPED_LENGTH = 2

    /** Compact (separator-free, normalized) app name and aliases, precomputed per app. */
    fun targetsFor(app: AppInfo): List<String> {
        val minTargetLength = MIN_QUERY_LENGTH + MIN_SKIPPED_LENGTH
        if (app.searchAliases.isEmpty()) {
            val compacted = compact(app.appName)
            return if (compacted.length >= minTargetLength) listOf(compacted) else emptyList()
        }
        return sequenceOf(app.appName)
            .plus(app.searchAliases.asSequence())
            .map(::compact)
            .filter { it.length >= minTargetLength }
            .distinct()
            .toList()
    }

    /** Builds abbreviation targets from already-compacted name and alias texts without re-normalizing. */
    internal fun targetsFromCompact(
        compactName: String,
        preparedAliases: List<com.tk.quicksearch.search.utils.PreparedSearchText>,
    ): List<String> {
        val minTargetLength = MIN_QUERY_LENGTH + MIN_SKIPPED_LENGTH
        if (preparedAliases.isEmpty()) {
            return if (compactName.length >= minTargetLength) listOf(compactName) else emptyList()
        }
        val result = ArrayList<String>(1 + preparedAliases.size)
        if (compactName.length >= minTargetLength) {
            result.add(compactName)
        }
        for (i in 0 until preparedAliases.size) {
            val aliasCompact = preparedAliases[i].compact
            if (aliasCompact.length >= minTargetLength && aliasCompact !in result) {
                result.add(aliasCompact)
            }
        }
        return result
    }

    fun matches(
        query: SearchQueryContext,
        targets: List<String>,
        nickname: String?,
        textCache: com.tk.quicksearch.search.utils.SearchTextCache? = null,
    ): Boolean {
        if (query.tokens.size != 1) return false
        val compactQuery = query.compactQuery
        if (compactQuery.length < MIN_QUERY_LENGTH) return false
        for (i in 0 until targets.size) {
            if (matchesTarget(compactQuery, targets[i])) return true
        }
        if (nickname.isNullOrBlank()) return false
        if (!NicknameUtils.hasMultiple(nickname)) {
            val compacted = textCache?.prepare(nickname)?.compact ?: compact(nickname)
            return matchesTarget(compactQuery, compacted)
        }
        val aliases = NicknameUtils.split(nickname)
        for (i in 0 until aliases.size) {
            val compacted = textCache?.prepare(aliases[i])?.compact ?: compact(aliases[i])
            if (matchesTarget(compactQuery, compacted)) return true
        }
        return false
    }

    private fun matchesTarget(
        compactQuery: String,
        target: String,
    ): Boolean {
        val queryLength = compactQuery.length
        if (target.length < queryLength + MIN_SKIPPED_LENGTH) return false
        for (prefixLength in MIN_EDGE_LENGTH..queryLength - MIN_EDGE_LENGTH) {
            val suffixLength = queryLength - prefixLength
            if (
                target.regionMatches(0, compactQuery, 0, prefixLength) &&
                target.regionMatches(target.length - suffixLength, compactQuery, prefixLength, suffixLength)
            ) {
                return true
            }
        }
        return false
    }

    private fun compact(text: String): String =
        SearchTextNormalizer.compactForSearch(SearchTextNormalizer.normalizeForSearch(text))
}
