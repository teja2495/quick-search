package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer

object AppSearchPolicy {
    private const val INITIALS_MATCH_PRIORITY = SearchRankingUtils.PRIORITY_CONTAINS
    private const val ABBREVIATION_MATCH_PRIORITY = SearchRankingUtils.PRIORITY_CONTAINS

    fun matchPriority(
        appName: String,
        searchAliases: List<String> = emptyList(),
        nickname: String?,
        query: SearchQueryContext,
        initials: List<String> = emptyList(),
        abbreviationTargets: List<String> = emptyList(),
        matcher: SearchMatcher = DefaultSearchMatcher,
    ): Int {
        var bestTextPriority = matcher.match(primaryText = appName, query = query, nickname = nickname)
        if (bestTextPriority != SearchRankingUtils.PRIORITY_STARTS_WITH) {
            for (i in 0 until searchAliases.size) {
                val aliasPriority = matcher.match(primaryText = searchAliases[i], query = query)
                if (aliasPriority < bestTextPriority) {
                    bestTextPriority = aliasPriority
                    if (bestTextPriority == SearchRankingUtils.PRIORITY_STARTS_WITH) break
                }
            }
        }
        if (matcher.isMatch(bestTextPriority)) return bestTextPriority

        for (i in 0 until initials.size) {
            if (matcher.isMatch(matcher.match(primaryText = initials[i], query = query))) {
                return INITIALS_MATCH_PRIORITY
            }
        }
        if (AppNameAbbreviation.matches(query, abbreviationTargets, nickname)) {
            return ABBREVIATION_MATCH_PRIORITY
        }
        return bestTextPriority
    }

    /**
     * Zero-lookup matching path for pre-prepared catalog entries.
     * Avoids per-app [SearchTextCache] lookups, vararg array allocations, and duplicate normalizations.
     */
    internal fun matchPriority(
        prepared: PreparedAppSearchData,
        nickname: String?,
        query: SearchQueryContext,
        textCache: SearchTextCache? = null,
    ): Int {
        var bestTextPriority =
            if (nickname == null) {
                SearchRankingUtils.calculateMatchPriority(prepared.preparedName, query)
            } else if (!NicknameUtils.hasMultiple(nickname)) {
                val preparedNickname = textCache?.prepare(nickname) ?: SearchTextNormalizer.prepareForSearch(nickname)
                SearchRankingUtils.calculateMatchPriorityWithNickname(
                    primaryText = prepared.preparedName,
                    nickname = preparedNickname,
                    query = query,
                )
            } else {
                var best = SearchRankingUtils.calculateMatchPriority(prepared.preparedName, query)
                if (best != SearchRankingUtils.PRIORITY_STARTS_WITH) {
                    val aliases = NicknameUtils.split(nickname)
                    for (i in 0 until aliases.size) {
                        val alias = aliases[i]
                        val preparedAlias = textCache?.prepare(alias) ?: SearchTextNormalizer.prepareForSearch(alias)
                        val candidate =
                            SearchRankingUtils.calculateMatchPriorityWithNickname(
                                primaryText = prepared.preparedName,
                                nickname = preparedAlias,
                                query = query,
                            )
                        if (candidate < best) {
                            best = candidate
                            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) break
                        }
                    }
                }
                best
            }

        if (bestTextPriority != SearchRankingUtils.PRIORITY_STARTS_WITH) {
            val aliases = prepared.preparedAliases
            for (i in 0 until aliases.size) {
                val aliasPriority = SearchRankingUtils.calculateMatchPriority(aliases[i], query)
                if (aliasPriority < bestTextPriority) {
                    bestTextPriority = aliasPriority
                    if (bestTextPriority == SearchRankingUtils.PRIORITY_STARTS_WITH) break
                }
            }
        }
        if (!SearchRankingUtils.isOtherMatch(bestTextPriority)) return bestTextPriority

        val preparedInitials = prepared.preparedInitials
        for (i in 0 until preparedInitials.size) {
            if (!SearchRankingUtils.isOtherMatch(SearchRankingUtils.calculateMatchPriority(preparedInitials[i], query))) {
                return INITIALS_MATCH_PRIORITY
            }
        }
        if (AppNameAbbreviation.matches(query, prepared.abbreviationTargets, nickname, textCache)) {
            return ABBREVIATION_MATCH_PRIORITY
        }
        return bestTextPriority
    }

    fun hasMatch(
        priority: Int,
        matcher: SearchMatcher = DefaultSearchMatcher,
    ): Boolean = matcher.isMatch(priority)

    fun areAllQueryTokensCovered(
        query: SearchQueryContext,
        preparedTokens: Map<String, PreparedAppFuzzyQuery>,
        appName: String,
        searchAliases: List<String> = emptyList(),
        nickname: String?,
        initials: List<String>,
        fuzzySearchStrategy: FuzzyAppSearchStrategy,
    ): Boolean {
        if (query.tokens.size <= 1) return true
        return query.tokens.all { token ->
            fuzzySearchStrategy.isTokenCoveredByApp(
                preparedToken = preparedTokens.getValue(token),
                appName = appName,
                searchAliases = searchAliases,
                nickname = nickname,
                initials = initials,
            )
        }
    }
}
