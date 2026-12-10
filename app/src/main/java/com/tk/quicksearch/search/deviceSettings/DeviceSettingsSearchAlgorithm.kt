package com.tk.quicksearch.search.deviceSettings

import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.fuzzy.FuzzySearchPerformanceLogger
import com.tk.quicksearch.search.fuzzy.FuzzySearchPolicyResolver
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy

private const val FUZZY_CANDIDATE_BUFFER_MULTIPLIER = 12

object DeviceSettingsSearchAlgorithm {
    fun prepareCatalog(fullList: List<DeviceSetting>): List<PreparedDeviceSettingData> =
        fullList.map(::PreparedDeviceSettingData)

    fun search(
        fullList: List<DeviceSetting>,
        query: String,
        excludedIds: Set<String>,
        matchingNicknameIds: Set<String>,
        nicknameCache: Map<String, String?>,
        recentSettingScores: Map<String, Int> = emptyMap(),
        settingOpenCounts: Map<String, Int> = emptyMap(),
        secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        resultLimit: Int = 25,
        enableFuzzyMatching: Boolean = false,
        isLowRamDevice: Boolean = false,
        matcher: SearchMatcher = DefaultSearchMatcher,
        textCache: SearchTextCache = SearchTextCache(),
    ): List<DeviceSetting> {
        if (fullList.isEmpty()) return emptyList()
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        return search(
            fullList = fullList,
            queryContext = SearchQueryContext.fromRawQuery(trimmed),
            excludedIds = excludedIds,
            matchingNicknameIds = matchingNicknameIds,
            nicknameCache = nicknameCache,
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            enableFuzzyMatching = enableFuzzyMatching,
            isLowRamDevice = isLowRamDevice,
            matcher = matcher,
            textCache = textCache,
        )
    }

    fun search(
        fullList: List<DeviceSetting>,
        queryContext: SearchQueryContext,
        excludedIds: Set<String>,
        matchingNicknameIds: Set<String>,
        nicknameCache: Map<String, String?>,
        recentSettingScores: Map<String, Int> = emptyMap(),
        settingOpenCounts: Map<String, Int> = emptyMap(),
        secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        resultLimit: Int = 25,
        enableFuzzyMatching: Boolean = false,
        isLowRamDevice: Boolean = false,
        matcher: SearchMatcher = DefaultSearchMatcher,
        textCache: SearchTextCache = SearchTextCache(),
    ): List<DeviceSetting> {
        if (fullList.isEmpty()) return emptyList()
        if (queryContext.normalizedQuery.isBlank()) return emptyList()

        if (matcher === DefaultSearchMatcher || matcher is CachedSearchMatcher) {
            return searchPrepared(
                preparedCatalog = prepareCatalog(fullList),
                queryContext = queryContext,
                excludedIds = excludedIds,
                matchingNicknameIds = matchingNicknameIds,
                nicknameCache = nicknameCache,
                recentSettingScores = recentSettingScores,
                settingOpenCounts = settingOpenCounts,
                secondaryRankingSignal = secondaryRankingSignal,
                resultLimit = resultLimit,
                enableFuzzyMatching = enableFuzzyMatching,
                isLowRamDevice = isLowRamDevice,
                textCache = textCache,
            )
        }

        val settingsToSearch = fullList.filterNot { excludedIds.contains(it.id) }
        val exactMatches =
            settingsToSearch
                .asSequence()
                .mapNotNull { shortcut ->
                    val matchResult =
                        DeviceSettingsSearchPolicy.evaluateMatch(
                            setting = shortcut,
                            query = queryContext,
                            matchingNicknameIds = matchingNicknameIds,
                            nicknameCache = nicknameCache,
                            matcher = matcher,
                        )
                    if (!matchResult.hasMatch) return@mapNotNull null

                    val priority = DeviceSettingsSearchPolicy.rankingPriority(matchResult)
                    shortcut to priority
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
        return appendFuzzyMatches(
            preparedCatalog = prepareCatalog(settingsToSearch),
            matchedByIndex =
                BooleanArray(settingsToSearch.size).also { flags ->
                    val exactMatchIds = exactMatches.mapTo(HashSet(exactMatches.size)) { it.id }
                    for (i in settingsToSearch.indices) {
                        if (exactMatchIds.contains(settingsToSearch[i].id)) flags[i] = true
                    }
                },
            searchableCount = settingsToSearch.size,
            excludedIds = emptySet(),
            exactMatches = exactMatches,
            queryContext = queryContext,
            nicknameCache = nicknameCache,
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            isLowRamDevice = isLowRamDevice,
            textCache = textCache,
        )
    }

    fun searchPrepared(
        preparedCatalog: List<PreparedDeviceSettingData>,
        queryContext: SearchQueryContext,
        excludedIds: Set<String>,
        matchingNicknameIds: Set<String>,
        nicknameCache: Map<String, String?>,
        recentSettingScores: Map<String, Int> = emptyMap(),
        settingOpenCounts: Map<String, Int> = emptyMap(),
        secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        resultLimit: Int = 25,
        enableFuzzyMatching: Boolean = false,
        isLowRamDevice: Boolean = false,
        textCache: SearchTextCache = SearchTextCache(),
    ): List<DeviceSetting> {
        if (preparedCatalog.isEmpty() || resultLimit <= 0) return emptyList()
        if (queryContext.normalizedQuery.isBlank()) return emptyList()

        val hasExclusions = excludedIds.isNotEmpty()
        val hasNicknames = nicknameCache.isNotEmpty()
        val exactCandidates = ArrayList<ExactCandidate>()
        val matchedByIndex = if (enableFuzzyMatching) BooleanArray(preparedCatalog.size) else null
        var searchableCount = 0

        for (i in preparedCatalog.indices) {
            val entry = preparedCatalog[i]
            val id = entry.setting.id
            if (hasExclusions && excludedIds.contains(id)) continue
            searchableCount++

            val nickname = if (hasNicknames) nicknameCache[id] else null
            val priority =
                DeviceSettingsSearchPolicy.evaluatePreparedMatchPriority(
                    prepared = entry,
                    query = queryContext,
                    matchingNicknameIds = matchingNicknameIds,
                    nickname = nickname,
                    textCache = textCache,
                )
            if (priority == DeviceSettingsSearchPolicy.NO_MATCH_PRIORITY) continue

            matchedByIndex?.set(i, true)
            exactCandidates.add(
                ExactCandidate(
                    entry = entry,
                    priority = priority,
                    secondaryScore =
                        RecentResultRankingUtils.secondarySignalScore(
                            key = id,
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
        val exactMatches = ArrayList<DeviceSetting>(exactCount)
        for (i in 0 until exactCount) {
            exactMatches.add(exactCandidates[i].entry.setting)
        }

        if (!enableFuzzyMatching || exactMatches.size >= resultLimit || matchedByIndex == null) {
            return exactMatches
        }

        return appendFuzzyMatches(
            preparedCatalog = preparedCatalog,
            matchedByIndex = matchedByIndex,
            searchableCount = searchableCount,
            excludedIds = excludedIds,
            exactMatches = exactMatches,
            queryContext = queryContext,
            nicknameCache = nicknameCache,
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            isLowRamDevice = isLowRamDevice,
            textCache = textCache,
        )
    }

    private fun appendFuzzyMatches(
        preparedCatalog: List<PreparedDeviceSettingData>,
        matchedByIndex: BooleanArray,
        searchableCount: Int,
        excludedIds: Set<String>,
        exactMatches: List<DeviceSetting>,
        queryContext: SearchQueryContext,
        nicknameCache: Map<String, String?>,
        recentSettingScores: Map<String, Int>,
        settingOpenCounts: Map<String, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        resultLimit: Int,
        isLowRamDevice: Boolean,
        textCache: SearchTextCache,
    ): List<DeviceSetting> {
        val fuzzyPolicy =
            FuzzySearchPolicyResolver.effectivePolicy(
                section = SearchSection.SETTINGS,
                query = queryContext.normalizedQuery,
                isLowRamDevice = isLowRamDevice,
            )
        if (!fuzzyPolicy.enabled) return exactMatches

        val remainingSlots = (resultLimit - exactMatches.size).coerceAtLeast(0)
        if (remainingSlots == 0) return exactMatches

        val fuzzyCandidateBudget =
            (remainingSlots * FUZZY_CANDIDATE_BUFFER_MULTIPLIER).coerceAtLeast(remainingSlots)
        val fuzzyCandidateCount =
            minOf(
                searchableCount,
                fuzzyPolicy.candidateLimit,
                fuzzyCandidateBudget,
            )
        if (fuzzyCandidateCount == 0) return exactMatches

        val hasExclusions = excludedIds.isNotEmpty()
        val hasNicknames = nicknameCache.isNotEmpty()
        val preparedQuery = FuzzyMatcher.prepareText(queryContext.normalizedQuery)
        val preparedQueryTokens =
            if (queryContext.tokens.size > 1) {
                queryContext.tokens.map(FuzzyMatcher::prepareText)
            } else {
                null
            }

        val fuzzyCandidates =
            FuzzySearchPerformanceLogger.measure(
                section = SearchSection.SETTINGS,
                query = queryContext.normalizedQuery,
                candidateCount = fuzzyCandidateCount,
            ) {
                val collected = ArrayList<FuzzyCandidate>()
                var searchableOrdinal = 0
                for (i in preparedCatalog.indices) {
                    val entry = preparedCatalog[i]
                    val id = entry.setting.id
                    if (hasExclusions && excludedIds.contains(id)) continue
                    if (searchableOrdinal >= fuzzyCandidateCount) break
                    searchableOrdinal++
                    if (matchedByIndex[i]) continue

                    val nickname = if (hasNicknames) nicknameCache[id]?.takeIf { it.isNotBlank() } else null
                    val supportingNormalized: String?
                    val supportingPrepared: FuzzyMatcher.PreparedText?
                    if (nickname == null) {
                        supportingNormalized = entry.baseSupportingNormalized.takeIf { it.isNotEmpty() }
                        supportingPrepared = entry.baseFuzzySupporting
                    } else {
                        val nicknameNormalized =
                            textCache.prepare(NicknameUtils.searchText(nickname).orEmpty()).normalized
                        supportingNormalized =
                            when {
                                entry.baseSupportingNormalized.isEmpty() -> nicknameNormalized
                                nicknameNormalized.isEmpty() -> entry.baseSupportingNormalized
                                else -> "${entry.baseSupportingNormalized} $nicknameNormalized"
                            }.takeIf { it.isNotEmpty() }
                        supportingPrepared = supportingNormalized?.let(FuzzyMatcher::prepareText)
                    }

                    val fuzzyScore =
                        FuzzyMatcher.score(
                            query = preparedQuery,
                            primaryTarget = entry.fuzzyTitle,
                            secondaryTarget = supportingPrepared,
                            maxEditDistance = fuzzyPolicy.maximumEditDistance,
                        )
                    if (fuzzyScore < fuzzyPolicy.minimumScore) continue

                    if (
                        preparedQueryTokens != null &&
                        !SearchTokenCoveragePolicy.areAllTokensCoveredPrepared(
                            preparedQueryTokens = preparedQueryTokens,
                            normalizedPrimary = entry.preparedTitle.normalized,
                            preparedPrimary = entry.fuzzyTitle,
                            normalizedSupporting = supportingNormalized,
                            preparedSupporting = supportingPrepared,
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
                                    key = id,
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
        val combined = ArrayList<DeviceSetting>(exactMatches.size + fuzzyTakeCount)
        combined.addAll(exactMatches)
        for (i in 0 until fuzzyTakeCount) {
            combined.add(fuzzyCandidates[i].entry.setting)
        }
        return combined
    }

    private class ExactCandidate(
        val entry: PreparedDeviceSettingData,
        val priority: Int,
        val secondaryScore: Int,
    )

    private class FuzzyCandidate(
        val entry: PreparedDeviceSettingData,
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
