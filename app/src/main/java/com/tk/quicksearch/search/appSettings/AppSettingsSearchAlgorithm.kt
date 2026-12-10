package com.tk.quicksearch.search.appSettings

import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.fuzzy.FuzzySearchPerformanceLogger
import com.tk.quicksearch.search.fuzzy.FuzzySearchPolicyResolver
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy

private const val FUZZY_CANDIDATE_BUFFER_MULTIPLIER = 12

object AppSettingsSearchAlgorithm {
    fun prepareCatalog(
        fullList: List<AppSettingResult>,
        visibilityRuleClassifier: (AppSettingResult) -> AppSettingVisibilityRule = {
            AppSettingVisibilityRule.ALWAYS_VISIBLE
        },
    ): List<PreparedAppSettingData> =
        fullList.map { setting ->
            PreparedAppSettingData(
                setting = setting,
                visibilityRule = visibilityRuleClassifier(setting),
            )
        }

    fun search(
        fullList: List<AppSettingResult>,
        queryContext: SearchQueryContext,
        recentSettingScores: Map<String, Int> = emptyMap(),
        settingOpenCounts: Map<String, Int> = emptyMap(),
        secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        resultLimit: Int = 25,
        enableFuzzyMatching: Boolean = false,
        isLowRamDevice: Boolean = false,
        matcher: SearchMatcher = DefaultSearchMatcher,
        textCache: SearchTextCache = SearchTextCache(),
    ): List<AppSettingResult> {
        if (fullList.isEmpty()) return emptyList()
        if (queryContext.normalizedQuery.isBlank()) return emptyList()

        if (matcher === DefaultSearchMatcher || matcher is CachedSearchMatcher) {
            return searchPrepared(
                preparedCatalog = prepareCatalog(fullList),
                queryContext = queryContext,
                recentSettingScores = recentSettingScores,
                settingOpenCounts = settingOpenCounts,
                secondaryRankingSignal = secondaryRankingSignal,
                resultLimit = resultLimit,
                enableFuzzyMatching = enableFuzzyMatching,
                isLowRamDevice = isLowRamDevice,
            )
        }

        val exactMatches =
            fullList
                .asSequence()
                .mapNotNull { setting ->
                    val matchResult =
                        AppSettingsSearchPolicy.evaluateMatch(
                            setting = setting,
                            query = queryContext,
                            matcher = matcher,
                        )
                    if (!matchResult.hasMatch) return@mapNotNull null
                    val priority = AppSettingsSearchPolicy.rankingPriority(matchResult)
                    setting to priority
                }.sortedWith(
                    RecentResultRankingUtils.matchThenRecencyThenAlphabeticalComparator(
                        recencyScores = recentSettingScores,
                        openCounts = settingOpenCounts,
                        secondaryRankingSignal = secondaryRankingSignal,
                        keySelector = { it.id },
                        labelSelector = { it.title },
                    ),
                ).take(resultLimit)
                .map { it.first }
                .toList()

        if (!enableFuzzyMatching || exactMatches.size >= resultLimit) return exactMatches
        val prepared = prepareCatalog(fullList)
        val exactMatchIds = exactMatches.mapTo(HashSet(exactMatches.size)) { it.id }
        val matchedByIndex =
            BooleanArray(prepared.size) { idx -> exactMatchIds.contains(prepared[idx].setting.id) }
        return appendFuzzyMatches(
            preparedCatalog = prepared,
            matchedByIndex = matchedByIndex,
            exactMatches = exactMatches,
            queryContext = queryContext,
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            isLowRamDevice = isLowRamDevice,
            isVisible = { true },
        )
    }

    fun searchPrepared(
        preparedCatalog: List<PreparedAppSettingData>,
        queryContext: SearchQueryContext,
        recentSettingScores: Map<String, Int> = emptyMap(),
        settingOpenCounts: Map<String, Int> = emptyMap(),
        secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        resultLimit: Int = 25,
        enableFuzzyMatching: Boolean = false,
        isLowRamDevice: Boolean = false,
        isVisible: (AppSettingVisibilityRule) -> Boolean = { true },
    ): List<AppSettingResult> {
        if (preparedCatalog.isEmpty() || resultLimit <= 0) return emptyList()
        if (queryContext.normalizedQuery.isBlank()) return emptyList()

        val exactCandidates = ArrayList<ExactCandidate>()
        val matchedByIndex = if (enableFuzzyMatching) BooleanArray(preparedCatalog.size) else null

        for (i in preparedCatalog.indices) {
            val entry = preparedCatalog[i]
            val priority = AppSettingsSearchPolicy.evaluatePreparedMatchPriority(entry, queryContext)
            if (priority == AppSettingsSearchPolicy.NO_MATCH_PRIORITY) continue
            // Evaluate visibility rules lazily AFTER matching so non-matching queries never touch
            // SharedPreferences or system role IPCs for conditional rows.
            if (!isVisible(entry.visibilityRule)) continue

            matchedByIndex?.set(i, true)
            exactCandidates.add(
                ExactCandidate(
                    entry = entry,
                    priority = priority,
                    secondaryScore =
                        RecentResultRankingUtils.secondarySignalScore(
                            key = entry.setting.id,
                            signal = secondaryRankingSignal,
                            recencyScores = recentSettingScores,
                            openCounts = settingOpenCounts,
                        ),
                ),
            )
        }

        if (exactCandidates.size > 1) {
            exactCandidates.sortWith(EXACT_CANDIDATE_COMPARATOR)
        }
        val exactCount = minOf(exactCandidates.size, resultLimit)
        val exactMatches = ArrayList<AppSettingResult>(exactCount)
        for (i in 0 until exactCount) {
            exactMatches.add(exactCandidates[i].entry.setting)
        }

        if (!enableFuzzyMatching || exactMatches.size >= resultLimit || matchedByIndex == null) {
            return exactMatches
        }

        return appendFuzzyMatches(
            preparedCatalog = preparedCatalog,
            matchedByIndex = matchedByIndex,
            exactMatches = exactMatches,
            queryContext = queryContext,
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            isLowRamDevice = isLowRamDevice,
            isVisible = isVisible,
        )
    }

    private fun appendFuzzyMatches(
        preparedCatalog: List<PreparedAppSettingData>,
        matchedByIndex: BooleanArray,
        exactMatches: List<AppSettingResult>,
        queryContext: SearchQueryContext,
        recentSettingScores: Map<String, Int>,
        settingOpenCounts: Map<String, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        resultLimit: Int,
        isLowRamDevice: Boolean,
        isVisible: (AppSettingVisibilityRule) -> Boolean,
    ): List<AppSettingResult> {
        val fuzzyPolicy =
            FuzzySearchPolicyResolver.effectivePolicy(
                section = SearchSection.APP_SETTINGS,
                query = queryContext.normalizedQuery,
                isLowRamDevice = isLowRamDevice,
            )
        if (!fuzzyPolicy.enabled) return exactMatches

        val remainingSlots = (resultLimit - exactMatches.size).coerceAtLeast(0)
        if (remainingSlots == 0) return exactMatches

        val fuzzyCandidateBudget =
            (remainingSlots * FUZZY_CANDIDATE_BUFFER_MULTIPLIER).coerceAtLeast(remainingSlots)
        val fuzzyCandidateLimit =
            minOf(
                preparedCatalog.size,
                fuzzyPolicy.candidateLimit,
                fuzzyCandidateBudget,
            )
        if (fuzzyCandidateLimit == 0) return exactMatches

        val preparedQuery = FuzzyMatcher.prepareText(queryContext.normalizedQuery)
        val preparedQueryTokens =
            if (queryContext.tokens.size > 1) {
                queryContext.tokens.map(FuzzyMatcher::prepareText)
            } else {
                null
            }

        val fuzzyCandidates =
            FuzzySearchPerformanceLogger.measure(
                section = SearchSection.APP_SETTINGS,
                query = queryContext.normalizedQuery,
                candidateCount = fuzzyCandidateLimit,
            ) {
                val collected = ArrayList<FuzzyCandidate>()
                var visibleOrdinal = 0
                for (i in preparedCatalog.indices) {
                    val entry = preparedCatalog[i]
                    if (matchedByIndex[i]) {
                        // Already verified visible during the exact pass.
                        if (visibleOrdinal >= fuzzyCandidateLimit) break
                        visibleOrdinal++
                        continue
                    }
                    if (!isVisible(entry.visibilityRule)) continue
                    if (visibleOrdinal >= fuzzyCandidateLimit) break
                    visibleOrdinal++

                    val fuzzyScore =
                        FuzzyMatcher.score(
                            query = preparedQuery,
                            primaryTarget = entry.fuzzyTitle,
                            secondaryTarget = entry.fuzzySupporting,
                            maxEditDistance = fuzzyPolicy.maximumEditDistance,
                        )
                    if (fuzzyScore < fuzzyPolicy.minimumScore) continue

                    if (
                        preparedQueryTokens != null &&
                        !SearchTokenCoveragePolicy.areAllTokensCoveredPrepared(
                            preparedQueryTokens = preparedQueryTokens,
                            normalizedPrimary = entry.preparedTitle.normalized,
                            preparedPrimary = entry.fuzzyTitle,
                            normalizedSupporting = entry.fuzzySupportingNormalized,
                            preparedSupporting = entry.fuzzySupporting,
                            fuzzyMinScore = fuzzyPolicy.minimumScore,
                            fuzzyMaxEditDistance = fuzzyPolicy.maximumEditDistance,
                        )
                    ) {
                        continue
                    }

                    collected.add(
                        FuzzyCandidate(
                            entry = entry,
                            score = fuzzyScore,
                            secondaryScore =
                                RecentResultRankingUtils.secondarySignalScore(
                                    key = entry.setting.id,
                                    signal = secondaryRankingSignal,
                                    recencyScores = recentSettingScores,
                                    openCounts = settingOpenCounts,
                                ),
                        ),
                    )
                }
                if (collected.size > 1) {
                    collected.sortWith(FUZZY_CANDIDATE_COMPARATOR)
                }
                collected
            }

        if (fuzzyCandidates.isEmpty()) return exactMatches
        val fuzzyTakeCount = minOf(fuzzyCandidates.size, remainingSlots)
        val combined = ArrayList<AppSettingResult>(exactMatches.size + fuzzyTakeCount)
        combined.addAll(exactMatches)
        for (i in 0 until fuzzyTakeCount) {
            combined.add(fuzzyCandidates[i].entry.setting)
        }
        return combined
    }

    private class ExactCandidate(
        val entry: PreparedAppSettingData,
        val priority: Int,
        val secondaryScore: Int,
    )

    private class FuzzyCandidate(
        val entry: PreparedAppSettingData,
        val score: Int,
        val secondaryScore: Int,
    )

    private val EXACT_CANDIDATE_COMPARATOR =
        Comparator<ExactCandidate> { a, b ->
            val priorityCmp = a.priority.compareTo(b.priority)
            if (priorityCmp != 0) return@Comparator priorityCmp
            val secondaryCmp = b.secondaryScore.compareTo(a.secondaryScore)
            if (secondaryCmp != 0) return@Comparator secondaryCmp
            a.entry.alphabeticalKey.compareTo(b.entry.alphabeticalKey)
        }

    private val FUZZY_CANDIDATE_COMPARATOR =
        Comparator<FuzzyCandidate> { a, b ->
            val scoreCmp = b.score.compareTo(a.score)
            if (scoreCmp != 0) return@Comparator scoreCmp
            val secondaryCmp = b.secondaryScore.compareTo(a.secondaryScore)
            if (secondaryCmp != 0) return@Comparator secondaryCmp
            a.entry.alphabeticalKey.compareTo(b.entry.alphabeticalKey)
        }
}
