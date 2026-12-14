package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.files.FileSearchPolicy
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextNormalizer

internal class UnifiedResultRanker(private val userPreferences: UserAppPreferences) {
        private companion object {
                const val CONTACT_FUZZY_CANDIDATE_BUFFER_MULTIPLIER = 10
                const val FILE_FUZZY_CANDIDATE_BUFFER_MULTIPLIER = 10
                const val FILE_NORMALIZED_NAME_CACHE_MAX_ENTRIES = 2_000
        }

        /**
         * Normalized file names and nicknames for fuzzy scoring. Files repeat across keystrokes, so
         * this avoids re-running Unicode normalization and regex replacement for each one. Cleared
         * when it grows past its cap so it stays bounded.
         */
        private val normalizedFileTexts = java.util.concurrent.ConcurrentHashMap<String, String>()
        private val preparedFileNames =
                java.util.concurrent.ConcurrentHashMap<String, com.tk.quicksearch.search.utils.PreparedSearchText>()

        private fun normalizeFileText(text: String): String {
                normalizedFileTexts[text]?.let { return it }
                if (normalizedFileTexts.size >= FILE_NORMALIZED_NAME_CACHE_MAX_ENTRIES) {
                        normalizedFileTexts.clear()
                }
                val normalized = SearchTextNormalizer.normalizeForSearch(text)
                normalizedFileTexts[text] = normalized
                return normalized
        }

        private fun prepareFileDisplayName(displayName: String): com.tk.quicksearch.search.utils.PreparedSearchText {
                preparedFileNames[displayName]?.let { return it }
                if (preparedFileNames.size >= FILE_NORMALIZED_NAME_CACHE_MAX_ENTRIES) {
                        preparedFileNames.clear()
                }
                val prepared = FileSearchPolicy.prepareNormalizedDisplayName(normalizeFileText(displayName))
                preparedFileNames[displayName] = prepared
                return prepared
        }

        internal fun filterAndRankFiles(
                files: List<DeviceFile>,
                queryContext: SearchQueryContext,
                recentFileScores: Map<String, Int>,
                fileOpenCounts: Map<String, Int>,
                secondaryRankingSignal: com.tk.quicksearch.search.models.SecondaryRankingSignal,
                enableFuzzyMatching: Boolean,
                fuzzyMinScore: Int,
                fuzzyMaxEditDistance: Int,
                resultLimit: Int,
        ): List<DeviceFile> {
                if (files.isEmpty()) return emptyList()

                val distinctFiles = files.distinctBy { it.uri.toString() }
                val allFileNicknames = userPreferences.getAllFileNicknames()
                val hasNicknames = allFileNicknames.isNotEmpty()
                val preparedFileQuery = FileSearchPolicy.prepareQuery(queryContext)

                val exactMatches =
                        if (preparedFileQuery.isBlank) {
                                emptyList()
                        } else {
                                distinctFiles
                                        .mapNotNull { file: DeviceFile ->
                                                val nickname =
                                                        if (hasNicknames) allFileNicknames[file.uri.toString()] else null
                                                val priority =
                                                        FileSearchPolicy.matchPriorityPrepared(
                                                                preparedName = prepareFileDisplayName(file.displayName),
                                                                nickname = nickname,
                                                                preparedQuery = preparedFileQuery,
                                                                prepareAlias = ::prepareFileDisplayName,
                                                        )
                                                if (!DefaultSearchMatcher.isMatch(priority)) {
                                                        null
                                                } else {
                                                        Pair(file, priority)
                                                }
                                        }
                                        .sortedWith(
                                                RecentResultRankingUtils.matchThenRecencyThenAlphabeticalComparator(
                                                        recencyScores = recentFileScores,
                                                        openCounts = fileOpenCounts,
                                                        secondaryRankingSignal = secondaryRankingSignal,
                                                        keySelector = { it.uri.toString() },
                                                        labelSelector = { it.displayName },
                                                ),
                                        )
                                        .map { it.first }
                                        .take(resultLimit)
                        }

                if (!enableFuzzyMatching) return exactMatches
                if (exactMatches.size >= resultLimit) return exactMatches

                val remainingSlots = (resultLimit - exactMatches.size).coerceAtLeast(0)
                if (remainingSlots == 0) return exactMatches
                val exactFileUris = exactMatches.map { it.uri.toString() }.toSet()
                val fuzzyCandidateBudget =
                        (remainingSlots * FILE_FUZZY_CANDIDATE_BUFFER_MULTIPLIER)
                                .coerceAtLeast(remainingSlots)
                val preparedFuzzyQuery = FuzzyMatcher.prepareText(queryContext.normalizedQuery)
                val preparedQueryTokens =
                        if (queryContext.tokens.size > 1) {
                                queryContext.tokens.map(FuzzyMatcher::prepareText)
                        } else {
                                emptyList()
                        }
                val fuzzyMatches =
                        distinctFiles
                                .asSequence()
                                .filterNot { exactFileUris.contains(it.uri.toString()) }
                                .take(fuzzyCandidateBudget)
                                .mapNotNull { file ->
                                        val nickname =
                                                if (hasNicknames) allFileNicknames[file.uri.toString()] else null
                                        val normalizedName = normalizeFileText(file.displayName)
                                        val preparedTarget = FuzzyMatcher.prepareText(normalizedName)
                                        val normalizedNickname = nickname?.let(::normalizeFileText)
                                        val preparedNickname = normalizedNickname?.let(FuzzyMatcher::prepareText)
                                        val fuzzyScore =
                                                FuzzyMatcher.score(
                                                        query = preparedFuzzyQuery,
                                                        primaryTarget = preparedTarget,
                                                        secondaryTarget = preparedNickname,
                                                        maxEditDistance = fuzzyMaxEditDistance,
                                                )
                                        if (fuzzyScore < fuzzyMinScore) {
                                                null
                                        } else {
                                                val allCovered =
                                                        if (preparedQueryTokens.size <= 1) {
                                                                true
                                                        } else {
                                                                val supportingNormalized =
                                                                        NicknameUtils.searchText(nickname)
                                                                                ?.takeIf { it.isNotBlank() }
                                                                                ?.let(::normalizeFileText)
                                                                FileSearchPolicy.areAllQueryTokensCoveredPrepared(
                                                                        queryTokens = preparedQueryTokens,
                                                                        normalizedPrimary = normalizedName,
                                                                        preparedPrimary = preparedTarget,
                                                                        normalizedSupporting = supportingNormalized,
                                                                        preparedSupporting =
                                                                                supportingNormalized?.let(FuzzyMatcher::prepareText),
                                                                        fuzzyMinScore = fuzzyMinScore,
                                                                        fuzzyMaxEditDistance = fuzzyMaxEditDistance,
                                                                )
                                                        }
                                                if (!allCovered) null else file to fuzzyScore
                                        }
                                }
                                .sortedWith(
                                        compareByDescending<Pair<DeviceFile, Int>> { it.second }
                                                .thenByDescending {
                                                        val key = it.first.uri.toString()
                                                        when (secondaryRankingSignal) {
                                                                com.tk.quicksearch.search.models.SecondaryRankingSignal.RECENCY ->
                                                                        recentFileScores[key] ?: 0
                                                                com.tk.quicksearch.search.models.SecondaryRankingSignal.MOST_OPENED ->
                                                                        fileOpenCounts[key] ?: 0
                                                                com.tk.quicksearch.search.models.SecondaryRankingSignal.NONE -> 0
                                                        }
                                                }
                                                .thenBy { it.first.displayName.lowercase() },
                                )
                                .map { it.first }
                                .toList()

                return exactMatches + fuzzyMatches.take(remainingSlots)
        }
}
