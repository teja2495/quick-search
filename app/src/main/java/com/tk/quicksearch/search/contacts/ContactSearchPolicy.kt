package com.tk.quicksearch.search.contacts

import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.PhoneNumberUtils
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy

object ContactSearchPolicy {
    fun matchPriority(
        displayName: String,
        nickname: String?,
        query: SearchQueryContext,
        phoneNumbers: List<String> = emptyList(),
        allowNumberSearch: Boolean = false,
        matcher: SearchMatcher = DefaultSearchMatcher,
    ): Int {
        val namePriority = matcher.match(primaryText = displayName, query = query, nickname = nickname)
        if (!allowNumberSearch ||
            namePriority <= SearchRankingUtils.PRIORITY_STARTS_WITH ||
            query.normalizedQuery.none(Char::isDigit)
        ) {
            return namePriority
        }

        val queryDigits = PhoneNumberUtils.extractDigits(query.normalizedQuery)
        if (queryDigits.isEmpty()) return namePriority
        var phonePriority = SearchRankingUtils.PRIORITY_NO_MATCH
        for (i in phoneNumbers.indices) {
            val digits = PhoneNumberUtils.extractDigits(phoneNumbers[i])
            if (digits.startsWith(queryDigits)) {
                phonePriority = SearchRankingUtils.PRIORITY_STARTS_WITH
                break
            }
            if (phonePriority > SearchRankingUtils.PRIORITY_CONTAINS && digits.contains(queryDigits)) {
                phonePriority = SearchRankingUtils.PRIORITY_CONTAINS
            }
        }
        return minOf(namePriority, phonePriority)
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
}
