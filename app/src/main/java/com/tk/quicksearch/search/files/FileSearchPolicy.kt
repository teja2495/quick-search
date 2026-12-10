package com.tk.quicksearch.search.files

import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FileSearchTextNormalizer
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy

object FileSearchPolicy {
    /**
     * File-search query pre-normalized once per search so tight candidate loops skip per-file
     * normalization, tokenization, and compact-query allocation.
     */
    class PreparedFileQuery internal constructor(
        val fileQuery: String,
        val queryTokens: List<String>,
        val compactQuery: String,
    ) {
        val isBlank: Boolean get() = fileQuery.isBlank()
    }

    fun prepareQuery(query: SearchQueryContext): PreparedFileQuery {
        val fileQuery = FileSearchTextNormalizer.normalizeAlreadyNormalizedForFileSearch(query.normalizedQuery)
        if (fileQuery.isBlank()) {
            return PreparedFileQuery(fileQuery = "", queryTokens = emptyList(), compactQuery = "")
        }
        val queryTokens = FileSearchTextNormalizer.splitNormalizedFileTokens(fileQuery)
        val compactQuery = SearchTextNormalizer.removeSearchWhitespace(fileQuery)
        return PreparedFileQuery(
            fileQuery = fileQuery,
            queryTokens = queryTokens,
            compactQuery = compactQuery,
        )
    }

    /** Prepares a file display name (already normalized via [SearchTextNormalizer.normalizeForSearch]) for ranking. */
    fun prepareNormalizedDisplayName(normalizedDisplayName: String): PreparedSearchText {
        val fileNormalized =
            FileSearchTextNormalizer.normalizeAlreadyNormalizedForFileSearch(normalizedDisplayName)
        return SearchTextNormalizer.prepareNormalizedForSearch(fileNormalized)
    }

    fun matchPriority(
        displayName: String,
        nickname: String?,
        query: SearchQueryContext,
        matcher: SearchMatcher = DefaultSearchMatcher,
    ): Int {
        if (matcher != DefaultSearchMatcher) {
            return matcher.match(primaryText = displayName, query = query, nickname = nickname)
        }
        return matchPriority(
            displayName = displayName,
            nickname = nickname,
            preparedQuery = prepareQuery(query),
        )
    }

    fun matchPriority(
        displayName: String,
        nickname: String?,
        preparedQuery: PreparedFileQuery,
    ): Int {
        if (preparedQuery.isBlank) {
            return SearchRankingUtils.PRIORITY_NO_MATCH
        }
        val preparedName =
            prepareNormalizedDisplayName(SearchTextNormalizer.normalizeForSearch(displayName))
        return matchPriorityPrepared(
            preparedName = preparedName,
            nickname = nickname,
            preparedQuery = preparedQuery,
        )
    }

    fun matchPriorityPrepared(
        preparedName: PreparedSearchText,
        nickname: String?,
        preparedQuery: PreparedFileQuery,
        prepareAlias: (String) -> PreparedSearchText = { alias ->
            SearchTextNormalizer.prepareNormalizedForSearch(
                FileSearchTextNormalizer.normalizeForFileSearch(alias),
            )
        },
    ): Int {
        if (preparedQuery.isBlank) {
            return SearchRankingUtils.PRIORITY_NO_MATCH
        }
        val primaryPriority =
            SearchRankingUtils.calculateMatchPriority(
                text = preparedName,
                normalizedQuery = preparedQuery.fileQuery,
                queryTokens = preparedQuery.queryTokens,
                compactQuery = preparedQuery.compactQuery,
            )
        if (primaryPriority == SearchRankingUtils.PRIORITY_STARTS_WITH || nickname.isNullOrBlank()) {
            return primaryPriority
        }

        // File normalization turns commas into spaces, so split the aliases before normalizing.
        val aliases = NicknameUtils.split(nickname)
        if (aliases.isEmpty()) return primaryPriority

        var best = primaryPriority
        for (i in aliases.indices) {
            val preparedAlias = prepareAlias(aliases[i])
            val aliasPriority =
                if (preparedAlias.normalized == preparedQuery.fileQuery ||
                    (preparedQuery.compactQuery.isNotBlank() && preparedAlias.compact == preparedQuery.compactQuery)
                ) {
                    2 // PRIORITY_NICKNAME_STARTS_WITH
                } else {
                    val base =
                        SearchRankingUtils.calculateMatchPriority(
                            text = preparedAlias,
                            normalizedQuery = preparedQuery.fileQuery,
                            queryTokens = preparedQuery.queryTokens,
                            compactQuery = preparedQuery.compactQuery,
                        )
                    if (base == SearchRankingUtils.PRIORITY_NO_MATCH) {
                        SearchRankingUtils.PRIORITY_NO_MATCH
                    } else {
                        base + 1
                    }
                }
            if (aliasPriority < best) {
                best = aliasPriority
                if (best == 2) break
            }
        }
        return best
    }

    fun areAllQueryTokensCovered(
        query: SearchQueryContext,
        displayName: String,
        nickname: String?,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
    ): Boolean {
        return SearchTokenCoveragePolicy.areAllTokensCovered(
            query = query,
            primaryText = displayName,
            supportingText = NicknameUtils.searchText(nickname),
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
        )
    }

    /**
     * Same result as [areAllQueryTokensCovered], with [normalize] standing in for
     * [com.tk.quicksearch.search.utils.SearchTextNormalizer.normalizeForSearch] so callers can reuse
     * normalized names across keystrokes.
     */
    fun areAllQueryTokensCovered(
        query: SearchQueryContext,
        displayName: String,
        nickname: String?,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        normalize: (String) -> String,
    ): Boolean {
        if (query.tokens.size <= 1) return true
        return SearchTokenCoveragePolicy.areAllTokensCoveredNormalized(
            query = query,
            normalizedPrimary = normalize(displayName),
            normalizedSupporting =
                NicknameUtils.searchText(nickname)
                    ?.takeIf { it.isNotBlank() }
                    ?.let(normalize),
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
        )
    }

    /** Pre-tokenized overload for tight fuzzy loops where targets are already prepared. */
    fun areAllQueryTokensCoveredPrepared(
        queryTokens: List<FuzzyMatcher.PreparedText>,
        normalizedPrimary: String,
        preparedPrimary: FuzzyMatcher.PreparedText,
        normalizedSupporting: String?,
        preparedSupporting: FuzzyMatcher.PreparedText?,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
    ): Boolean {
        if (queryTokens.size <= 1) return true
        return SearchTokenCoveragePolicy.areAllTokensCoveredPrepared(
            preparedQueryTokens = queryTokens,
            normalizedPrimary = normalizedPrimary,
            preparedPrimary = preparedPrimary,
            normalizedSupporting = normalizedSupporting,
            preparedSupporting = preparedSupporting,
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
        )
    }
}
