package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.fuzzy.FuzzySearchPerformanceLogger
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale

/** Search fields for one app, normalized once when the catalog loads. Build with [from]. */
class PreparedAppSearchData private constructor(
    val initials: List<String>,
    val abbreviationTargets: List<String>,
    val preparedName: PreparedSearchText,
    val preparedAliases: List<PreparedSearchText>,
    val preparedInitials: List<PreparedSearchText>,
    val alphabeticalKey: String,
    val appKey: String,
    private val rawAppName: String,
) {
    @Volatile
    private var cachedEditDistanceTokens: List<String>? = null

    @Volatile
    private var cachedSubsequenceTarget: AppNameSubsequence.Target? = null

    internal val editDistanceTokens: List<String>
        get() =
            cachedEditDistanceTokens
                ?: com.tk.quicksearch.search.utils.FuzzyMatcher
                    .editDistanceTokens(preparedName.normalized)
                    .also { cachedEditDistanceTokens = it }

    internal val subsequenceTarget: AppNameSubsequence.Target
        get() =
            cachedSubsequenceTarget
                ?: AppNameSubsequence
                    .prepare(rawAppName)
                    .also { cachedSubsequenceTarget = it }

    companion object {
        fun from(
            app: AppInfo,
            textCache: SearchTextCache? = null,
        ): PreparedAppSearchData {
            val preparedName =
                textCache?.prepare(app.appName) ?: SearchTextNormalizer.prepareForSearch(app.appName)
            val preparedAliases =
                if (app.searchAliases.isEmpty()) {
                    emptyList()
                } else {
                    app.searchAliases.map { alias ->
                        textCache?.prepare(alias) ?: SearchTextNormalizer.prepareForSearch(alias)
                    }
                }
            val initials = AppSearchInitials.initialsFor(app)
            val preparedInitials = initials.map(SearchTextNormalizer::prepareForSearch)
            return PreparedAppSearchData(
                initials = initials,
                abbreviationTargets = AppNameAbbreviation.targetsFromCompact(preparedName.compact, preparedAliases),
                preparedName = preparedName,
                preparedAliases = preparedAliases,
                preparedInitials = preparedInitials,
                alphabeticalKey = app.appName.lowercase(Locale.getDefault()),
                appKey = app.launchCountKey(),
                rawAppName = app.appName,
            )
        }
    }
}

object AppSearchAlgorithm {
    fun findMatches(
        query: String,
        source: List<AppInfo>,
        limit: Int,
        fuzzySearchStrategy: FuzzyAppSearchStrategy,
        appNicknames: Map<String, String>,
        secondaryRankingSignal: SecondaryRankingSignal,
        preparedAppData: Array<PreparedAppSearchData>? = null,
        textCache: SearchTextCache? = null,
    ): List<AppInfo> {
        if (query.isBlank()) return emptyList()
        return findMatches(
            queryContext = SearchQueryContext.fromRawQuery(query),
            source = source,
            limit = limit,
            fuzzySearchStrategy = fuzzySearchStrategy,
            appNicknames = appNicknames,
            secondaryRankingSignal = secondaryRankingSignal,
            preparedAppData = preparedAppData,
            textCache = textCache,
        )
    }

    /**
     * [preparedAppData] is aligned index-for-index with [source]; when it is missing (tests) or
     * doesn't line up, it is prepared here.
     */
    fun findMatches(
        queryContext: SearchQueryContext,
        source: List<AppInfo>,
        limit: Int,
        fuzzySearchStrategy: FuzzyAppSearchStrategy,
        appNicknames: Map<String, String>,
        secondaryRankingSignal: SecondaryRankingSignal,
        preparedAppData: Array<PreparedAppSearchData>? = null,
        textCache: SearchTextCache? = null,
        ensureActive: () -> Unit = {},
    ): List<AppInfo> {
        if (queryContext.normalizedQuery.isBlank()) return emptyList()

        val preparedFuzzyQuery = fuzzySearchStrategy.prepareQuery(queryContext)
        val preparedTokenQueries =
            if (queryContext.tokens.size > 1) {
                queryContext.tokens.associateWith(fuzzySearchStrategy::prepareNormalizedToken)
            } else {
                emptyMap()
            }
        val canUseFuzzySearch = preparedFuzzyQuery.policy.enabled
        val fuzzyCandidateLimit =
            if (canUseFuzzySearch) {
                preparedFuzzyQuery.policy.candidateLimit
            } else {
                0
            }
        val prepared =
            preparedAppData?.takeIf { it.size == source.size }
                ?: Array(source.size) { PreparedAppSearchData.from(source[it], textCache) }
        val hasNicknames = appNicknames.isNotEmpty()
        val searchBlock = {
            val matches = ArrayList<AppMatch>()
            // Indices of apps with no exact match, in source order, kept for the fuzzy pass.
            val fuzzyPendingIndices = if (canUseFuzzySearch) IntArray(source.size) else null
            var fuzzyPendingCount = 0
            for (i in 0 until source.size) {
                val app = source[i]
                // A newer keystroke cancels this search; stop instead of finishing the scan.
                ensureActive()
                val appData = prepared[i]
                // Archived apps keep their nickname, but it only matches again once they're restored.
                val nickname =
                    if (!hasNicknames || app.isArchived) {
                        null
                    } else {
                        appNicknames[appData.appKey]
                    }
                val priority =
                    AppSearchPolicy.matchPriority(
                        prepared = appData,
                        nickname = nickname,
                        query = queryContext,
                        textCache = textCache,
                    )
                if (AppSearchPolicy.hasMatch(priority)) {
                    if (
                        AppSearchPolicy.areAllQueryTokensCovered(
                            queryContext,
                            preparedTokenQueries,
                            app.appName,
                            app.searchAliases,
                            nickname,
                            appData.initials,
                            fuzzySearchStrategy,
                        )
                    ) {
                        matches.add(AppMatch(app, priority, 0, false, appData.alphabeticalKey))
                    }
                } else if (fuzzyPendingIndices != null && matches.size < limit) {
                    fuzzyPendingIndices[fuzzyPendingCount++] = i
                }
            }

            // Exact matches always sort ahead of fuzzy ones, so once they fill the limit no fuzzy
            // match can be shown and the typo checks below would be wasted work.
            if (fuzzyPendingIndices != null && fuzzyPendingCount > 0 && matches.size < limit) {
                var fuzzyCandidatesScored = 0
                for (p in 0 until fuzzyPendingCount) {
                    val idx = fuzzyPendingIndices[p]
                    val app = source[idx]
                    ensureActive()
                    // Once the fuzzy budget is spent no further candidate can score.
                    if (fuzzyCandidatesScored >= fuzzyCandidateLimit) break
                    val appData = prepared[idx]
                    val appKey = appData.appKey
                    val nickname = if (!hasNicknames || app.isArchived) null else appNicknames[appKey]
                    val match =
                        fuzzySearchStrategy.scoreTypoCandidate(
                            preparedQuery = preparedFuzzyQuery,
                            app = app,
                            appKey = appKey,
                            nickname = nickname,
                            initials = appData.initials,
                            preparedAppData = appData,
                            canScore = {
                                if (fuzzyCandidatesScored >= fuzzyCandidateLimit) {
                                    false
                                } else {
                                    fuzzyCandidatesScored += 1
                                    true
                                }
                            },
                        ) ?: continue
                    if (
                        AppSearchPolicy.areAllQueryTokensCovered(
                            queryContext,
                            preparedTokenQueries,
                            app.appName,
                            app.searchAliases,
                            nickname,
                            appData.initials,
                            fuzzySearchStrategy,
                        )
                    ) {
                        matches.add(
                            AppMatch(
                                app,
                                match.priority,
                                match.score,
                                true,
                                appData.alphabeticalKey,
                            ),
                        )
                    }
                }
            }

            // Stable sort: exact and fuzzy matches never compare equal, so collecting them in two
            // passes yields the same order as the former single interleaved pass.
            if (matches.size > 1) {
                matches.sortWith(comparatorFor(secondaryRankingSignal))
            }
            val resultCount = minOf(matches.size, limit)
            val result = ArrayList<AppInfo>(resultCount)
            for (i in 0 until resultCount) {
                result.add(matches[i].app)
            }
            result
        }

        if (!canUseFuzzySearch) return searchBlock()

        return FuzzySearchPerformanceLogger.measure(
            section = SearchSection.APPS,
            query = queryContext.normalizedQuery,
            candidateCount = minOf(source.size, fuzzyCandidateLimit),
            block = searchBlock,
        )
    }

    private data class AppMatch(
        val app: AppInfo,
        val priority: Int,
        val fuzzyScore: Int,
        val isFuzzy: Boolean,
        val alphabeticalKey: String,
    )

    private val COMPARATOR_RECENCY = createAppComparator(SecondaryRankingSignal.RECENCY)
    private val COMPARATOR_MOST_OPENED = createAppComparator(SecondaryRankingSignal.MOST_OPENED)
    private val COMPARATOR_NONE = createAppComparator(SecondaryRankingSignal.NONE)

    private fun comparatorFor(secondaryRankingSignal: SecondaryRankingSignal): Comparator<AppMatch> =
        when (secondaryRankingSignal) {
            SecondaryRankingSignal.RECENCY -> COMPARATOR_RECENCY
            SecondaryRankingSignal.MOST_OPENED -> COMPARATOR_MOST_OPENED
            SecondaryRankingSignal.NONE -> COMPARATOR_NONE
        }

    private fun createAppComparator(secondaryRankingSignal: SecondaryRankingSignal): Comparator<AppMatch> {
        return Comparator { first, second ->
            if (first.isFuzzy != second.isFuzzy) {
                return@Comparator if (first.isFuzzy) 1 else -1
            }

            if (!first.isFuzzy) {
                val priorityCompare = first.priority.compareTo(second.priority)
                if (priorityCompare != 0) {
                    return@Comparator priorityCompare
                }
                return@Comparator compareBySecondarySignalOrName(first, second, secondaryRankingSignal)
            }

            val fuzzyCompare = second.fuzzyScore.compareTo(first.fuzzyScore)
            if (fuzzyCompare != 0) {
                return@Comparator fuzzyCompare
            }
            compareBySecondarySignalOrName(first, second, secondaryRankingSignal)
        }
    }

    private fun compareBySecondarySignalOrName(
        first: AppMatch,
        second: AppMatch,
        secondaryRankingSignal: SecondaryRankingSignal,
    ): Int {
        val secondaryCompare =
            when (secondaryRankingSignal) {
                SecondaryRankingSignal.RECENCY -> second.app.lastUsedTime.compareTo(first.app.lastUsedTime)
                SecondaryRankingSignal.MOST_OPENED -> second.app.launchCount.compareTo(first.app.launchCount)
                SecondaryRankingSignal.NONE -> 0
            }
        return secondaryCompare.takeIf { it != 0 }
            ?: first.alphabeticalKey.compareTo(second.alphabeticalKey)
    }
}
