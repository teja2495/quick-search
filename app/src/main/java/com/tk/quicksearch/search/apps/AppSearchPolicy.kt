package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextCache

object AppSearchPolicy {
    private const val INITIALS_MATCH_PRIORITY = SearchRankingUtils.PRIORITY_CONTAINS
    private const val ABBREVIATION_MATCH_PRIORITY = SearchRankingUtils.PRIORITY_CONTAINS

    /** Match priority of an app against [query], from fields prepared once per catalog load. */
    fun matchPriority(
        prepared: PreparedAppSearchData,
        nickname: String?,
        query: SearchQueryContext,
        textCache: SearchTextCache? = null,
    ): Int {
        var bestTextPriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedName, query)
        if (bestTextPriority == SearchRankingUtils.PRIORITY_STARTS_WITH) return bestTextPriority
        if (!nickname.isNullOrBlank()) {
            val nicknamePriority = SearchRankingUtils.calculateNicknamePriority(nickname, query, textCache)
            if (nicknamePriority < bestTextPriority) bestTextPriority = nicknamePriority
        }
        val aliases = prepared.preparedAliases
        for (i in 0 until aliases.size) {
            val aliasPriority = SearchRankingUtils.calculateMatchPriority(aliases[i], query)
            if (aliasPriority < bestTextPriority) {
                bestTextPriority = aliasPriority
                if (bestTextPriority == SearchRankingUtils.PRIORITY_STARTS_WITH) break
            }
        }
        if (hasMatch(bestTextPriority)) return bestTextPriority

        val preparedInitials = prepared.preparedInitials
        for (i in 0 until preparedInitials.size) {
            if (hasMatch(SearchRankingUtils.calculateMatchPriority(preparedInitials[i], query))) {
                return INITIALS_MATCH_PRIORITY
            }
        }
        if (AppNameAbbreviation.matches(query, prepared.abbreviationTargets, nickname, textCache)) {
            return ABBREVIATION_MATCH_PRIORITY
        }
        return bestTextPriority
    }

    fun hasMatch(priority: Int): Boolean = !SearchRankingUtils.isOtherMatch(priority)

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
