package com.tk.quicksearch.search.appShortcuts

import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.allAppShortcutsKey
import com.tk.quicksearch.search.data.appShortcutRepository.isShortcutDisabled
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutDisplayName
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.fuzzy.FuzzySearchPerformanceLogger
import com.tk.quicksearch.search.fuzzy.FuzzySearchPolicyResolver
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale

private const val FUZZY_CANDIDATE_BUFFER_MULTIPLIER = 12
private const val CANCELLATION_CHECK_MASK = 31

/**
 * Pre-normalized search fields for a [StaticShortcut], built once off the main thread when the
 * shortcut catalog loads so keystrokes avoid repeated key formatting, text normalization,
 * combined-field concatenation, and fuzzy tokenization.
 */
class PreparedAppShortcutData(
    val shortcut: StaticShortcut,
    val key: String,
    val allAppKey: String,
    val displayName: String,
    val alphabeticalKey: String,
    val preparedDisplayName: PreparedSearchText,
    val preparedAppLabel: PreparedSearchText,
    val preparedNameApp: PreparedSearchText,
    val preparedAppName: PreparedSearchText,
) {
    @Volatile
    private var cachedFuzzyDisplayName: FuzzyMatcher.PreparedText? = null

    @Volatile
    private var cachedFuzzyAppLabel: FuzzyMatcher.PreparedText? = null

    internal val fuzzyDisplayName: FuzzyMatcher.PreparedText
        get() =
            cachedFuzzyDisplayName
                ?: FuzzyMatcher.prepareText(preparedDisplayName.normalized).also {
                    cachedFuzzyDisplayName = it
                }

    internal val fuzzyAppLabel: FuzzyMatcher.PreparedText
        get() =
            cachedFuzzyAppLabel
                ?: FuzzyMatcher.prepareText(preparedAppLabel.normalized).also {
                    cachedFuzzyAppLabel = it
                }

    internal fun withUpdatedShortcut(updatedShortcut: StaticShortcut): PreparedAppShortcutData =
        PreparedAppShortcutData(
            shortcut = updatedShortcut,
            key = key,
            allAppKey = allAppKey,
            displayName = displayName,
            alphabeticalKey = alphabeticalKey,
            preparedDisplayName = preparedDisplayName,
            preparedAppLabel = preparedAppLabel,
            preparedNameApp = preparedNameApp,
            preparedAppName = preparedAppName,
        ).also { copy ->
            copy.cachedFuzzyDisplayName = cachedFuzzyDisplayName
            copy.cachedFuzzyAppLabel = cachedFuzzyAppLabel
        }

    companion object {
        fun from(
            shortcut: StaticShortcut,
            textCache: SearchTextCache? = null,
            locale: Locale = Locale.getDefault(),
            preparedAppLabels: MutableMap<String, PreparedSearchText>? = null,
            allAppKeys: MutableMap<String, String>? = null,
        ): PreparedAppShortcutData {
            val displayName = shortcutDisplayName(shortcut)
            val appLabel = shortcut.appLabel
            val prepare: (String) -> PreparedSearchText =
                if (textCache != null) textCache::prepare else SearchTextNormalizer::prepareForSearch
            val preparedAppLabel =
                if (preparedAppLabels != null) {
                    preparedAppLabels.getOrPut(appLabel) { prepare(appLabel) }
                } else {
                    prepare(appLabel)
                }
            val allAppKey =
                if (allAppKeys != null) {
                    allAppKeys.getOrPut(shortcut.packageName) { allAppShortcutsKey(shortcut.packageName) }
                } else {
                    allAppShortcutsKey(shortcut.packageName)
                }
            return PreparedAppShortcutData(
                shortcut = shortcut,
                key = shortcutKey(shortcut),
                allAppKey = allAppKey,
                displayName = displayName,
                alphabeticalKey = displayName.lowercase(locale),
                preparedDisplayName = prepare(displayName),
                preparedAppLabel = preparedAppLabel,
                preparedNameApp = prepare("$displayName $appLabel"),
                preparedAppName = prepare("$appLabel $displayName"),
            )
        }

        fun buildAlignedCatalog(
            shortcuts: List<StaticShortcut>,
            textCache: SearchTextCache? = null,
            locale: Locale = Locale.getDefault(),
        ): Array<PreparedAppShortcutData> {
            if (shortcuts.isEmpty()) return emptyArray()
            val preparedAppLabels = HashMap<String, PreparedSearchText>(minOf(shortcuts.size, 64))
            val allAppKeys = HashMap<String, String>(minOf(shortcuts.size, 64))
            return Array(shortcuts.size) { index ->
                from(
                    shortcut = shortcuts[index],
                    textCache = textCache,
                    locale = locale,
                    preparedAppLabels = preparedAppLabels,
                    allAppKeys = allAppKeys,
                )
            }
        }
    }
}

object AppShortcutSearchAlgorithm {
    private class ExactCandidate(
        val entry: PreparedAppShortcutData,
        val priority: Int,
        val secondaryScore: Int,
    )

    private class FuzzyCandidate(
        val entry: PreparedAppShortcutData,
        val score: Int,
        val secondaryScore: Int,
    )

    fun search(
        fullList: List<StaticShortcut>,
        query: String,
        excludedIds: Set<String>,
        disabledIds: Set<String>,
        shortcutNicknames: Map<String, String>,
        recentShortcutScores: Map<String, Int> = emptyMap(),
        shortcutOpenCounts: Map<String, Int> = emptyMap(),
        secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        minQueryLength: Int = 1,
        resultLimit: Int = 25,
        enableFuzzyMatching: Boolean = false,
        isLowRamDevice: Boolean = false,
        matcher: SearchMatcher = DefaultSearchMatcher,
        textCache: SearchTextCache = SearchTextCache(),
    ): List<StaticShortcut> {
        if (fullList.isEmpty()) return emptyList()
        val trimmed = query.trim()
        if (trimmed.length < minQueryLength) return emptyList()
        return search(
            fullList = fullList,
            queryContext = SearchQueryContext.fromRawQuery(trimmed),
            excludedIds = excludedIds,
            disabledIds = disabledIds,
            shortcutNicknames = shortcutNicknames,
            recentShortcutScores = recentShortcutScores,
            shortcutOpenCounts = shortcutOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            enableFuzzyMatching = enableFuzzyMatching,
            isLowRamDevice = isLowRamDevice,
            matcher = matcher,
            textCache = textCache,
        )
    }

    fun search(
        fullList: List<StaticShortcut>,
        queryContext: SearchQueryContext,
        excludedIds: Set<String>,
        disabledIds: Set<String>,
        shortcutNicknames: Map<String, String>,
        recentShortcutScores: Map<String, Int> = emptyMap(),
        shortcutOpenCounts: Map<String, Int> = emptyMap(),
        secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        resultLimit: Int = 25,
        enableFuzzyMatching: Boolean = false,
        isLowRamDevice: Boolean = false,
        matcher: SearchMatcher = DefaultSearchMatcher,
        textCache: SearchTextCache = SearchTextCache(),
        combinedFieldsCache: AppShortcutCombinedFieldsCache? = null,
        alignedPreparedData: Array<PreparedAppShortcutData>? = null,
        ensureActive: () -> Unit = {},
    ): List<StaticShortcut> {
        if (fullList.isEmpty() || resultLimit <= 0) return emptyList()
        if (queryContext.normalizedQuery.isBlank()) return emptyList()

        if (alignedPreparedData != null && alignedPreparedData.size == fullList.size) {
            return searchPrepared(
                preparedCatalog = alignedPreparedData,
                queryContext = queryContext,
                excludedIds = excludedIds,
                disabledIds = disabledIds,
                shortcutNicknames = shortcutNicknames,
                recentShortcutScores = recentShortcutScores,
                shortcutOpenCounts = shortcutOpenCounts,
                secondaryRankingSignal = secondaryRankingSignal,
                resultLimit = resultLimit,
                enableFuzzyMatching = enableFuzzyMatching,
                isLowRamDevice = isLowRamDevice,
                textCache = textCache,
                ensureActive = ensureActive,
            )
        }

        return searchFallback(
            fullList = fullList,
            queryContext = queryContext,
            excludedIds = excludedIds,
            disabledIds = disabledIds,
            shortcutNicknames = shortcutNicknames,
            recentShortcutScores = recentShortcutScores,
            shortcutOpenCounts = shortcutOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            enableFuzzyMatching = enableFuzzyMatching,
            isLowRamDevice = isLowRamDevice,
            matcher = matcher,
            textCache = textCache,
            combinedFieldsCache = combinedFieldsCache,
            ensureActive = ensureActive,
        )
    }

    private fun searchPrepared(
        preparedCatalog: Array<PreparedAppShortcutData>,
        queryContext: SearchQueryContext,
        excludedIds: Set<String>,
        disabledIds: Set<String>,
        shortcutNicknames: Map<String, String>,
        recentShortcutScores: Map<String, Int>,
        shortcutOpenCounts: Map<String, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        resultLimit: Int,
        enableFuzzyMatching: Boolean,
        isLowRamDevice: Boolean,
        textCache: SearchTextCache,
        ensureActive: () -> Unit,
    ): List<StaticShortcut> {
        val hasExcluded = excludedIds.isNotEmpty()
        val hasDisabled = disabledIds.isNotEmpty()
        val hasNicknames = shortcutNicknames.isNotEmpty()

        val fuzzyPolicy =
            if (enableFuzzyMatching) {
                FuzzySearchPolicyResolver
                    .effectivePolicy(
                        section = SearchSection.APP_SHORTCUTS,
                        query = queryContext.normalizedQuery,
                        isLowRamDevice = isLowRamDevice,
                    ).takeIf { it.enabled }
            } else {
                null
            }

        val maxPossibleFuzzyCandidates =
            if (fuzzyPolicy != null) {
                minOf(
                    preparedCatalog.size,
                    fuzzyPolicy.candidateLimit,
                    (resultLimit * FUZZY_CANDIDATE_BUFFER_MULTIPLIER).coerceAtLeast(resultLimit),
                )
            } else {
                0
            }

        val exactCandidates = ArrayList<ExactCandidate>(minOf(preparedCatalog.size, resultLimit * 2))
        val nonExactIndices =
            if (maxPossibleFuzzyCandidates > 0) IntArray(maxPossibleFuzzyCandidates) else null
        val nonExactOrdinals =
            if (maxPossibleFuzzyCandidates > 0) IntArray(maxPossibleFuzzyCandidates) else null
        var nonExactCount = 0
        var searchableCount = 0

        for (index in preparedCatalog.indices) {
            if ((index and CANCELLATION_CHECK_MASK) == 0) {
                ensureActive()
            }
            val entry = preparedCatalog[index]
            if (hasExcluded && excludedIds.contains(entry.key)) continue
            if (hasDisabled && (disabledIds.contains(entry.key) || disabledIds.contains(entry.allAppKey))) {
                continue
            }

            val searchableOrdinal = searchableCount++
            val nickname = if (hasNicknames) shortcutNicknames[entry.key] else null
            val priority =
                AppShortcutSearchPolicy.matchPriority(
                    prepared = entry,
                    nickname = nickname,
                    query = queryContext,
                    textCache = textCache,
                )

            if (DefaultSearchMatcher.isMatch(priority)) {
                exactCandidates.add(
                    ExactCandidate(
                        entry = entry,
                        priority = priority,
                        secondaryScore =
                            secondaryScore(
                                key = entry.key,
                                signal = secondaryRankingSignal,
                                recentShortcutScores = recentShortcutScores,
                                shortcutOpenCounts = shortcutOpenCounts,
                            ),
                    ),
                )
            } else if (nonExactIndices != null && searchableOrdinal < maxPossibleFuzzyCandidates) {
                nonExactIndices[nonExactCount] = index
                nonExactOrdinals!![nonExactCount] = searchableOrdinal
                nonExactCount++
            }
        }

        if (exactCandidates.size > 1) {
            exactCandidates.sortWith(EXACT_CANDIDATE_COMPARATOR)
        }

        val exactCount = minOf(exactCandidates.size, resultLimit)
        val exactResults =
            if (exactCount == 0) {
                emptyList()
            } else {
                ArrayList<StaticShortcut>(exactCount).apply {
                    for (i in 0 until exactCount) {
                        add(exactCandidates[i].entry.shortcut)
                    }
                }
            }

        if (fuzzyPolicy == null || exactCount >= resultLimit || nonExactCount == 0) {
            return exactResults
        }

        val remainingSlots = (resultLimit - exactCount).coerceAtLeast(0)
        if (remainingSlots == 0) return exactResults

        val fuzzyCandidateBudget =
            (remainingSlots * FUZZY_CANDIDATE_BUFFER_MULTIPLIER).coerceAtLeast(remainingSlots)
        val fuzzyCandidateCount =
            minOf(
                searchableCount,
                fuzzyPolicy.candidateLimit,
                fuzzyCandidateBudget,
            )
        if (fuzzyCandidateCount == 0) return exactResults

        val preparedQuery = FuzzyMatcher.prepareText(queryContext.normalizedQuery)
        val fuzzyCandidates =
            FuzzySearchPerformanceLogger.measure(
                section = SearchSection.APP_SHORTCUTS,
                query = queryContext.normalizedQuery,
                candidateCount = fuzzyCandidateCount,
            ) {
                val matches = ArrayList<FuzzyCandidate>(minOf(nonExactCount, remainingSlots * 2))
                for (i in 0 until nonExactCount) {
                    if ((i and CANCELLATION_CHECK_MASK) == 0) {
                        ensureActive()
                    }
                    if (nonExactOrdinals!![i] >= fuzzyCandidateCount) break
                    val entry = preparedCatalog[nonExactIndices!![i]]
                    val nickname = if (hasNicknames) shortcutNicknames[entry.key] else null
                    val secondaryFuzzyTarget =
                        if (nickname == null) {
                            entry.fuzzyAppLabel
                        } else {
                            val supportingText = "${entry.shortcut.appLabel} $nickname"
                            FuzzyMatcher.prepareText(textCache.prepare(supportingText).normalized)
                        }
                    val fuzzyScore =
                        FuzzyMatcher.score(
                            query = preparedQuery,
                            primaryTarget = entry.fuzzyDisplayName,
                            secondaryTarget = secondaryFuzzyTarget,
                            maxEditDistance = fuzzyPolicy.maximumEditDistance,
                        )
                    if (fuzzyScore < fuzzyPolicy.minimumScore) continue
                    if (
                        !AppShortcutSearchPolicy.areAllQueryTokensCovered(
                            query = queryContext,
                            prepared = entry,
                            nickname = nickname,
                            fuzzyMinScore = fuzzyPolicy.minimumScore,
                            fuzzyMaxEditDistance = fuzzyPolicy.maximumEditDistance,
                            textCache = textCache,
                        )
                    ) {
                        continue
                    }
                    matches.add(
                        FuzzyCandidate(
                            entry = entry,
                            score = fuzzyScore,
                            secondaryScore =
                                secondaryScore(
                                    key = entry.key,
                                    signal = secondaryRankingSignal,
                                    recentShortcutScores = recentShortcutScores,
                                    shortcutOpenCounts = shortcutOpenCounts,
                                ),
                        ),
                    )
                }
                if (matches.size > 1) {
                    matches.sortWith(FUZZY_CANDIDATE_COMPARATOR)
                }
                matches
            }

        if (fuzzyCandidates.isEmpty()) return exactResults

        val fuzzyTake = minOf(fuzzyCandidates.size, remainingSlots)
        return ArrayList<StaticShortcut>(exactCount + fuzzyTake).apply {
            addAll(exactResults)
            for (i in 0 until fuzzyTake) {
                add(fuzzyCandidates[i].entry.shortcut)
            }
        }
    }

    private fun searchFallback(
        fullList: List<StaticShortcut>,
        queryContext: SearchQueryContext,
        excludedIds: Set<String>,
        disabledIds: Set<String>,
        shortcutNicknames: Map<String, String>,
        recentShortcutScores: Map<String, Int>,
        shortcutOpenCounts: Map<String, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        resultLimit: Int,
        enableFuzzyMatching: Boolean,
        isLowRamDevice: Boolean,
        matcher: SearchMatcher,
        textCache: SearchTextCache,
        combinedFieldsCache: AppShortcutCombinedFieldsCache?,
        ensureActive: () -> Unit,
    ): List<StaticShortcut> {
        val exactMatches =
            fullList
                .asSequence()
                .filterNot { excludedIds.contains(shortcutKey(it)) }
                .filterNot { isShortcutDisabled(it, disabledIds) }
                .mapIndexedNotNull { index, shortcut ->
                    if ((index and CANCELLATION_CHECK_MASK) == 0) ensureActive()
                    val shortcutId = shortcutKey(shortcut)
                    val displayName = shortcutDisplayName(shortcut)
                    val nickname = shortcutNicknames[shortcutId]
                    val priority =
                        AppShortcutSearchPolicy.matchPriority(
                            displayName = displayName,
                            appLabel = shortcut.appLabel,
                            nickname = nickname,
                            query = queryContext,
                            matcher = matcher,
                            combinedFields =
                                combinedFieldsCache?.get(shortcutId, displayName, shortcut.appLabel, nickname),
                        )

                    if (!DefaultSearchMatcher.isMatch(priority)) {
                        null
                    } else {
                        shortcut to priority
                    }
                }.sortedWith(
                    RecentResultRankingUtils.matchThenRecencyThenAlphabeticalComparator(
                        recencyScores = recentShortcutScores,
                        openCounts = shortcutOpenCounts,
                        secondaryRankingSignal = secondaryRankingSignal,
                        keySelector = { shortcutKey(it) },
                        labelSelector = { shortcutDisplayName(it) },
                    ),
                ).take(resultLimit)
                .map { it.first }
                .toList()

        if (!enableFuzzyMatching) return exactMatches
        if (exactMatches.size >= resultLimit) return exactMatches

        val fuzzyPolicy =
            FuzzySearchPolicyResolver.effectivePolicy(
                section = SearchSection.APP_SHORTCUTS,
                query = queryContext.normalizedQuery,
                isLowRamDevice = isLowRamDevice,
            )
        if (!fuzzyPolicy.enabled) return exactMatches

        val searchableShortcuts =
            fullList
                .asSequence()
                .filterNot { excludedIds.contains(shortcutKey(it)) }
                .filterNot { isShortcutDisabled(it, disabledIds) }
                .toList()

        val remainingSlots = (resultLimit - exactMatches.size).coerceAtLeast(0)
        if (remainingSlots == 0) return exactMatches
        val exactMatchIds = exactMatches.map { shortcutKey(it) }.toSet()
        val fuzzyCandidateBudget = (remainingSlots * FUZZY_CANDIDATE_BUFFER_MULTIPLIER).coerceAtLeast(remainingSlots)
        val fuzzyCandidateCount =
            minOf(
                searchableShortcuts.size,
                fuzzyPolicy.candidateLimit,
                fuzzyCandidateBudget,
            )
        if (fuzzyCandidateCount == 0) return exactMatches
        val fuzzyMatches =
            FuzzySearchPerformanceLogger.measure(
                section = SearchSection.APP_SHORTCUTS,
                query = queryContext.normalizedQuery,
                candidateCount = fuzzyCandidateCount,
            ) {
                searchableShortcuts
                    .asSequence()
                    .take(fuzzyCandidateCount)
                    .filterNot { exactMatchIds.contains(shortcutKey(it)) }
                    .mapIndexedNotNull { index, shortcut ->
                        if ((index and CANCELLATION_CHECK_MASK) == 0) ensureActive()
                        val shortcutId = shortcutKey(shortcut)
                        val displayName = shortcutDisplayName(shortcut)
                        val normalizedDisplayName = textCache.prepare(displayName).normalized
                        val supportingText =
                            listOfNotNull(
                                shortcut.appLabel,
                                shortcutNicknames[shortcutId],
                            ).joinToString(" ")
                        val normalizedSupportingText = textCache.prepare(supportingText).normalized
                        val fuzzyScore =
                            FuzzyMatcher.score(
                                query = queryContext.normalizedQuery,
                                primaryTarget = normalizedDisplayName,
                                secondaryTarget = normalizedSupportingText,
                                maxEditDistance = fuzzyPolicy.maximumEditDistance,
                            )
                        if (fuzzyScore < fuzzyPolicy.minimumScore) {
                            null
                        } else if (
                            !AppShortcutSearchPolicy.areAllQueryTokensCovered(
                                query = queryContext,
                                displayName = shortcutDisplayName(shortcut),
                                appLabel = shortcut.appLabel,
                                nickname = shortcutNicknames[shortcutId],
                                fuzzyMinScore = fuzzyPolicy.minimumScore,
                                fuzzyMaxEditDistance = fuzzyPolicy.maximumEditDistance,
                                textCache = textCache,
                            )
                        ) {
                            null
                        } else {
                            Triple(shortcut, fuzzyScore, displayName.lowercase(Locale.getDefault()))
                        }
                    }.sortedWith(
                        compareByDescending<Triple<StaticShortcut, Int, String>> { it.second }
                            .thenByDescending {
                                val key = shortcutKey(it.first)
                                secondaryScore(
                                    key = key,
                                    signal = secondaryRankingSignal,
                                    recentShortcutScores = recentShortcutScores,
                                    shortcutOpenCounts = shortcutOpenCounts,
                                )
                            }
                            .thenBy { it.third },
                    ).map { it.first }
                    .toList()
            }

        return exactMatches + fuzzyMatches.take(remainingSlots)
    }

    private fun secondaryScore(
        key: String,
        signal: SecondaryRankingSignal,
        recentShortcutScores: Map<String, Int>,
        shortcutOpenCounts: Map<String, Int>,
    ): Int =
        when (signal) {
            SecondaryRankingSignal.RECENCY -> recentShortcutScores[key] ?: 0
            SecondaryRankingSignal.MOST_OPENED -> shortcutOpenCounts[key] ?: 0
            SecondaryRankingSignal.NONE -> 0
        }

    private val EXACT_CANDIDATE_COMPARATOR =
        Comparator<ExactCandidate> { a, b ->
            val p = a.priority.compareTo(b.priority)
            if (p != 0) return@Comparator p
            val s = b.secondaryScore.compareTo(a.secondaryScore)
            if (s != 0) return@Comparator s
            a.entry.alphabeticalKey.compareTo(b.entry.alphabeticalKey)
        }

    private val FUZZY_CANDIDATE_COMPARATOR =
        Comparator<FuzzyCandidate> { a, b ->
            val f = b.score.compareTo(a.score)
            if (f != 0) return@Comparator f
            val s = b.secondaryScore.compareTo(a.secondaryScore)
            if (s != 0) return@Comparator s
            a.entry.alphabeticalKey.compareTo(b.entry.alphabeticalKey)
        }
}
