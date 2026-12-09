package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.fuzzy.FuzzySearchPerformanceLogger
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale

data class PreparedAppSearchData(
    val initials: List<String>,
    val abbreviationTargets: List<String> = emptyList(),
    val preparedName: PreparedSearchText = SearchTextNormalizer.prepareNormalizedForSearch(""),
    val preparedAliases: List<PreparedSearchText> = emptyList(),
    val preparedInitials: List<PreparedSearchText> = emptyList(),
    val alphabeticalKey: String = "",
    val appKey: String = "",
    private val rawAppName: String = "",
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
            val preparedInitials =
                if (initials.isEmpty()) {
                    emptyList()
                } else {
                    initials.map { initial -> prepareInitial(initial) }
                }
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

        private fun prepareInitial(initial: String): PreparedSearchText {
            if (initial.isEmpty()) return SearchTextNormalizer.prepareNormalizedForSearch("")
            for (i in 0 until initial.length) {
                val c = initial[i]
                if (!((c in 'a'..'z') || (c in '0'..'9'))) {
                    return SearchTextNormalizer.prepareForSearch(initial)
                }
            }
            val single = listOf(initial)
            return PreparedSearchText(
                normalized = initial,
                compact = initial,
                words = single,
                fuzzyTokens = single,
                acronym = initial[0].toString(),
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
        matcher: SearchMatcher = DefaultSearchMatcher,
        preparedAppData: Map<String, PreparedAppSearchData> = emptyMap(),
    ): List<AppInfo> {
        if (query.isBlank()) return emptyList()
        return findMatches(
            queryContext = SearchQueryContext.fromRawQuery(query),
            source = source,
            limit = limit,
            fuzzySearchStrategy = fuzzySearchStrategy,
            appNicknames = appNicknames,
            secondaryRankingSignal = secondaryRankingSignal,
            matcher = matcher,
            preparedAppData = preparedAppData,
        )
    }

    fun findMatches(
        queryContext: SearchQueryContext,
        source: List<AppInfo>,
        limit: Int,
        fuzzySearchStrategy: FuzzyAppSearchStrategy,
        appNicknames: Map<String, String>,
        secondaryRankingSignal: SecondaryRankingSignal,
        matcher: SearchMatcher = DefaultSearchMatcher,
        preparedAppData: Map<String, PreparedAppSearchData> = emptyMap(),
        ensureActive: () -> Unit = {},
    ): List<AppInfo> =
        findMatchesInternal(
            queryContext = queryContext,
            source = source,
            limit = limit,
            fuzzySearchStrategy = fuzzySearchStrategy,
            appNicknames = appNicknames,
            secondaryRankingSignal = secondaryRankingSignal,
            matcher = matcher,
            preparedAppData = preparedAppData,
            alignedPreparedData = null,
            ensureActive = ensureActive,
        )

    internal fun findMatchesInternal(
        queryContext: SearchQueryContext,
        source: List<AppInfo>,
        limit: Int,
        fuzzySearchStrategy: FuzzyAppSearchStrategy,
        appNicknames: Map<String, String>,
        secondaryRankingSignal: SecondaryRankingSignal,
        matcher: SearchMatcher = DefaultSearchMatcher,
        preparedAppData: Map<String, PreparedAppSearchData> = emptyMap(),
        alignedPreparedData: Array<PreparedAppSearchData>? = null,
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
        val usePreparedFastPath = matcher === DefaultSearchMatcher || matcher is CachedSearchMatcher
        val textCache = (matcher as? CachedSearchMatcher)?.textCache
        val hasNicknames = appNicknames.isNotEmpty()
        val hasAlignedData = alignedPreparedData != null && alignedPreparedData.size == source.size
        val searchBlock = {
            val matches = ArrayList<AppMatch>()
            // Indices of apps with no exact match, in source order, kept for the fuzzy pass.
            val fuzzyPendingIndices = if (canUseFuzzySearch) IntArray(source.size) else null
            var fuzzyPendingCount = 0
            val resolvedPrepared =
                if (hasAlignedData) {
                    alignedPreparedData
                } else if (canUseFuzzySearch) {
                    arrayOfNulls<PreparedAppSearchData>(source.size)
                } else {
                    null
                }
            for (i in 0 until source.size) {
                val app = source[i]
                // A newer keystroke cancels this search; stop instead of finishing the scan.
                ensureActive()
                val appData =
                    if (hasAlignedData) {
                        alignedPreparedData[i]
                    } else {
                        val key = app.launchCountKey()
                        (preparedAppData[key] ?: PreparedAppSearchData.from(app, textCache)).also {
                            if (resolvedPrepared != null) {
                                @Suppress("UNCHECKED_CAST")
                                (resolvedPrepared as Array<PreparedAppSearchData?>)[i] = it
                            }
                        }
                    }
                // Archived apps keep their nickname, but it only matches again once they're restored.
                val nickname =
                    if (!hasNicknames || app.isArchived) {
                        null
                    } else {
                        appNicknames[appData.appKey.ifEmpty { app.launchCountKey() }]
                    }
                val priority =
                    if (usePreparedFastPath) {
                        AppSearchPolicy.matchPriority(
                            prepared = appData,
                            nickname = nickname,
                            query = queryContext,
                            textCache = textCache,
                        )
                    } else {
                        AppSearchPolicy.matchPriority(
                            appName = app.appName,
                            searchAliases = app.searchAliases,
                            nickname = nickname,
                            query = queryContext,
                            initials = appData.initials,
                            abbreviationTargets = appData.abbreviationTargets,
                            matcher = matcher,
                        )
                    }
                if (AppSearchPolicy.hasMatch(priority, matcher)) {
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
                    val appData =
                        if (hasAlignedData) {
                            alignedPreparedData[idx]
                        } else {
                            @Suppress("UNCHECKED_CAST")
                            (resolvedPrepared as Array<PreparedAppSearchData?>)[idx]!!
                        }
                    val appKey = appData.appKey.ifEmpty { app.launchCountKey() }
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
