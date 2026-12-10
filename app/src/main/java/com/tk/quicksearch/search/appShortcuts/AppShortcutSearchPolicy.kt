package com.tk.quicksearch.search.appShortcuts

import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy

object AppShortcutSearchPolicy {
    /** Match priority of a shortcut against [query], from fields prepared once per catalog load. */
    fun matchPriority(
        prepared: PreparedAppShortcutData,
        nickname: String?,
        query: SearchQueryContext,
        textCache: SearchTextCache? = null,
    ): Int {
        var best = SearchRankingUtils.calculateMatchPriority(prepared.preparedDisplayName, query)
        if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best

        if (!nickname.isNullOrBlank()) {
            val nicknamePriority = SearchRankingUtils.calculateNicknamePriority(nickname, query, textCache)
            if (nicknamePriority < best) best = nicknamePriority
        }

        val appLabelPriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedAppLabel, query)
        if (appLabelPriority < best) {
            best = appLabelPriority
            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
        }

        val nameAppPriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedNameApp, query)
        if (nameAppPriority < best) {
            best = nameAppPriority
            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
        }

        val appNamePriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedAppName, query)
        if (appNamePriority < best) {
            best = appNamePriority
            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
        }

        if (!nickname.isNullOrBlank()) {
            val aliases = NicknameUtils.split(nickname)
            val appLabel = prepared.shortcut.appLabel
            for (i in aliases.indices) {
                val alias = aliases[i]
                val p1 =
                    SearchRankingUtils.calculateMatchPriority(
                        prepareText("$alias $appLabel", textCache),
                        query,
                    )
                if (p1 < best) {
                    best = p1
                    if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
                }
                val p2 =
                    SearchRankingUtils.calculateMatchPriority(
                        prepareText("$appLabel $alias", textCache),
                        query,
                    )
                if (p2 < best) {
                    best = p2
                    if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
                }
            }
        }

        return best
    }

    private fun prepareText(
        text: String,
        textCache: SearchTextCache?,
    ) = textCache?.prepare(text) ?: SearchTextNormalizer.prepareForSearch(text)

    internal fun areAllQueryTokensCovered(
        query: SearchQueryContext,
        prepared: PreparedAppShortcutData,
        nickname: String?,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        textCache: SearchTextCache? = null,
    ): Boolean {
        if (query.tokens.size <= 1) return true
        val nicknameSearchText = NicknameUtils.searchText(nickname)
        val preparedSupporting =
            if (nicknameSearchText == null) {
                prepared.preparedAppLabel.takeIf { prepared.shortcut.appLabel.isNotBlank() }
            } else {
                val supportingText = "${prepared.shortcut.appLabel} $nicknameSearchText"
                supportingText.takeIf { it.isNotBlank() }?.let { prepareText(it, textCache) }
            }
        return SearchTokenCoveragePolicy.areAllTokensCovered(
            query = query,
            primaryText = prepared.preparedDisplayName,
            supportingText = preparedSupporting,
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
        )
    }
}
