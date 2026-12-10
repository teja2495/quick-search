package com.tk.quicksearch.search.core

import android.content.Context
import com.tk.quicksearch.search.data.FileNameIndex
import com.tk.quicksearch.search.data.FileSearchRepository
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.withQueryCancellation
import com.tk.quicksearch.search.files.FILE_THUMBNAIL_LOAD_SIZE_PX
import com.tk.quicksearch.search.files.FileExtensionQuery
import com.tk.quicksearch.search.files.FileSearchAlgorithm
import com.tk.quicksearch.search.files.FileSearchHandler
import com.tk.quicksearch.search.files.FileSearchPolicy
import com.tk.quicksearch.search.files.FileThumbnailCache
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.FileSearchTextNormalizer
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Files section of the secondary search: zero-debounce in-memory [FileNameIndex] matching,
 * ranking, and fuzzy scoring, generation-aware row caching, two-speed hydration for large alias
 * result sets, and thumbnail prefetching.
 *
 * When the name index and matched rows are already cached in memory, search emits immediately
 * (0ms, zero MediaStore IPC). When uncached rows need a MediaStore read, a short coalescing delay
 * avoids redundant IPC during rapid typing before hydrating only the missing row ids.
 */
internal class FileSectionSearch(
    private val context: Context,
    private val isLowRamDevice: Boolean,
    private val fileRepository: FileSearchRepository,
    private val fileSearchHandler: FileSearchHandler,
    private val resultRanker: UnifiedResultRanker,
    private val userPreferences: UserAppPreferences,
) {
    internal companion object {
        /** Rows hydrated before the first emission in Files alias (expanded) search. */
        const val EAGER_HYDRATION_COUNT_ALIAS = 18

        /** Extra ranked rows hydrated to absorb rare `.Trash` or recently-deleted dropouts. */
        private const val HYDRATION_VISIBILITY_BUFFER = 8

        /** Short coalescing wait before hitting MediaStore for uncached row ids. */
        private const val UNCACHED_HYDRATION_DEBOUNCE_MS = 40L

        /** Fallback coalescing wait when the name index is cold or disabled on low-RAM devices. */
        private const val COLD_OR_FALLBACK_DEBOUNCE_MS = 150L

        private const val FILE_SEARCH_PREFETCH_MULTIPLIER = 4
        private const val FILE_FUZZY_CANDIDATE_BUFFER_MULTIPLIER = 10
        private const val THUMBNAIL_PREFETCH_COUNT_REGULAR = 4
        private const val THUMBNAIL_PREFETCH_COUNT_ALIAS = 8
    }

    private val thumbnailPrefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val thumbnailPrefetchLock = Any()
    private var thumbnailPrefetchJob: Job? = null

    internal class Request(
        val queryContext: SearchQueryContext,
        val extensionQuery: FileExtensionQuery?,
        val isExtensionOnlyQuery: Boolean,
        val enabledFileTypes: Set<FileType>,
        val showFolders: Boolean,
        val showSystemFiles: Boolean,
        val resultLimit: Int,
        val isAliasSearch: Boolean,
        val enableFuzzyMatching: Boolean,
        val fuzzyCandidateLimit: Int,
        val fuzzyMinScore: Int,
        val fuzzyMaxEditDistance: Int,
        val recencyIndex: RecentResultRankingUtils.RecencyIndex,
        val secondaryRankingSignal: SecondaryRankingSignal,
    )

    private class PendingAliasFollowUp(
        val request: Request,
        val eagerExactFiles: List<DeviceFile>,
        val remainingExactIds: List<Long>,
        val fuzzyMatches: List<FileNameIndex.FuzzyMatch>,
        val isVisible: (DeviceFile) -> Boolean,
    )

    fun sectionSpec(
        shouldSearch: Boolean,
        request: Request,
        onResults: (List<DeviceFile>) -> Unit,
    ): SectionSearchSpec {
        var pendingFollowUp: PendingAliasFollowUp? = null
        return SectionSearchSpec(
            section = SearchSection.FILES,
            shouldSearch = shouldSearch,
            search = {
                val (results, followUpState) = executeSearch(request)
                pendingFollowUp = followUpState
                SectionSearchResultPayload.Files(results)
            },
            applyResult = { payload ->
                if (payload is SectionSearchResultPayload.Files) {
                    scheduleThumbnailPrefetch(payload.results, request.isAliasSearch)
                    onResults(payload.results)
                    UnifiedSectionSearchResult.Files(payload.results)
                } else {
                    UnifiedSectionSearchResult.Skipped(SearchSection.FILES)
                }
            },
            followUp = {
                val followUp = pendingFollowUp
                pendingFollowUp = null
                if (followUp == null) {
                    null
                } else {
                    val combined = hydrateAliasFollowUp(followUp)
                    onResults(combined)
                    UnifiedSectionSearchResult.Files(combined)
                }
            },
        )
    }

    private suspend fun executeSearch(request: Request): Pair<List<DeviceFile>, PendingAliasFollowUp?> {
        if (!fileRepository.hasPermission()) return emptyList<DeviceFile>() to null
        if (request.extensionQuery == null && request.queryContext.normalizedQuery.length < 2) {
            return emptyList<DeviceFile>() to null
        }

        val excludedFileUris = userPreferences.getExcludedFileUris()
        val excludedFileExtensions = userPreferences.getExcludedFileExtensions()
        val folderWhitelistPatterns = userPreferences.getFolderWhitelistPatterns()
        val folderBlacklistPatterns = userPreferences.getFolderBlacklistPatterns()

        var index = fileRepository.getReadyFileNameIndex()
        if (index == null) {
            // Cold index or low-RAM fallback: kick off background index load immediately while
            // coalescing rapid keystrokes before hitting MediaStore.
            if (!isLowRamDevice) fileRepository.prewarmSearchIndex()
            delay(COLD_OR_FALLBACK_DEBOUNCE_MS)
            currentCoroutineContext().ensureActive()
            index = fileRepository.getReadyFileNameIndex()
            if (index == null && !isLowRamDevice) {
                index =
                    withQueryCancellation { signal ->
                        fileRepository.getOrLoadFileNameIndex(signal)
                    }
            }
            if (index == null) {
                return fallbackSearch(
                    request = request,
                    excludedFileUris = excludedFileUris,
                    excludedFileExtensions = excludedFileExtensions,
                    folderWhitelistPatterns = folderWhitelistPatterns,
                    folderBlacklistPatterns = folderBlacklistPatterns,
                ) to null
            }
        }

        return searchWithIndex(
            index = index,
            request = request,
            excludedFileUris = excludedFileUris,
            excludedFileExtensions = excludedFileExtensions,
            folderWhitelistPatterns = folderWhitelistPatterns,
            folderBlacklistPatterns = folderBlacklistPatterns,
        )
    }

    private suspend fun searchWithIndex(
        index: FileNameIndex,
        request: Request,
        excludedFileUris: Set<String>,
        excludedFileExtensions: Set<String>,
        folderWhitelistPatterns: Set<String>,
        folderBlacklistPatterns: Set<String>,
    ): Pair<List<DeviceFile>, PendingAliasFollowUp?> {
        val queryTokens =
            if (request.isExtensionOnlyQuery) {
                emptyList()
            } else {
                FileSearchTextNormalizer.queryTokens(request.queryContext.normalizedQuery)
            }
        if (queryTokens.isEmpty() && request.extensionQuery == null) {
            return emptyList<DeviceFile>() to null
        }

        val searchJob = currentCoroutineContext().job
        val excludedIds = parseMediaStoreIds(excludedFileUris)
        val visibilityFilter =
            FileNameIndex.VisibilityFilter(
                enabledFileTypes = request.enabledFileTypes,
                showFolders = request.showFolders,
                showSystemFiles = request.showSystemFiles,
                excludedExtensions = excludedFileExtensions,
                excludedIds = excludedIds,
                extension = request.extensionQuery?.extension,
            )

        val allFileNicknames = userPreferences.getAllFileNicknames()
        val nicknamesById = mapStringKeysToIds(allFileNicknames)
        val recentScoresById = mapStringKeysToIds(request.recencyIndex.fileScores)
        val openCountsById = mapStringKeysToIds(request.recencyIndex.fileOpenCounts)
        val preparedFileQuery = FileSearchPolicy.prepareQuery(request.queryContext)
        val prefetchLimit = request.resultLimit * FILE_SEARCH_PREFETCH_MULTIPLIER

        val exactRankedIds =
            index.searchExactRankedIds(
                queryTokens = queryTokens,
                preparedFileQuery = preparedFileQuery,
                filter = visibilityFilter,
                nicknamesById = nicknamesById,
                recentFileScoresById = recentScoresById,
                fileOpenCountsById = openCountsById,
                secondaryRankingSignal = request.secondaryRankingSignal,
                prefetchLimit = prefetchLimit,
                ensureActive = searchJob::ensureActive,
            )

        val exactIdSet =
            if (exactRankedIds.isEmpty()) {
                emptySet()
            } else {
                HashSet<Long>(exactRankedIds.size * 2).apply { addAll(exactRankedIds) }
            }

        val nicknameOnlyUris =
            if (request.isExtensionOnlyQuery) {
                emptyList()
            } else {
                val limit = request.resultLimit * 2
                userPreferences
                    .findFilesWithMatchingNickname(request.queryContext.normalizedQuery)
                    .asSequence()
                    .filterNot { it in excludedFileUris }
                    .filterNot { uri ->
                        val id = FileSearchRepository.parseMediaStoreFileId(uri)
                        id != null && id in exactIdSet
                    }
                    .take(limit)
                    .toList()
            }

        val hasFolderPatterns =
            folderWhitelistPatterns.isNotEmpty() || folderBlacklistPatterns.isNotEmpty()

        val shouldRunFuzzy =
            !request.isExtensionOnlyQuery &&
                request.enableFuzzyMatching &&
                (hasFolderPatterns || exactRankedIds.size < request.resultLimit)

        val fuzzyMatches =
            if (shouldRunFuzzy) {
                val remainingSlots =
                    if (hasFolderPatterns) {
                        request.resultLimit
                    } else {
                        (request.resultLimit - exactRankedIds.size).coerceAtLeast(0)
                    }
                val fuzzyCandidateBudget =
                    (remainingSlots * FILE_FUZZY_CANDIDATE_BUFFER_MULTIPLIER)
                        .coerceAtLeast(remainingSlots)
                index.fuzzyMatchingIds(
                    queryContext = request.queryContext,
                    filter = visibilityFilter,
                    exactMatchedIds = exactIdSet,
                    nicknamesById = nicknamesById,
                    recentFileScoresById = recentScoresById,
                    fileOpenCountsById = openCountsById,
                    secondaryRankingSignal = request.secondaryRankingSignal,
                    fuzzyCandidateLimit = request.fuzzyCandidateLimit,
                    fuzzyCandidateBudget = fuzzyCandidateBudget,
                    fuzzyMinScore = request.fuzzyMinScore,
                    fuzzyMaxEditDistance = request.fuzzyMaxEditDistance,
                    ensureActive = searchJob::ensureActive,
                )
            } else {
                emptyList()
            }

        if (exactRankedIds.isEmpty() && nicknameOnlyUris.isEmpty() && fuzzyMatches.isEmpty()) {
            return emptyList<DeviceFile>() to null
        }

        val isVisible =
            FileSearchAlgorithm.visibilityPredicate(
                enabledFileTypes = request.enabledFileTypes,
                excludedFileUris = excludedFileUris,
                excludedFileExtensions = excludedFileExtensions,
                folderWhitelistPatterns = folderWhitelistPatterns,
                folderBlacklistPatterns = folderBlacklistPatterns,
                showFolders = request.showFolders,
                showSystemFiles = request.showSystemFiles,
                extensionQuery = request.extensionQuery,
            )

        // When folder whitelist/blacklist patterns are active, relativePath is only known after
        // hydration, so hydrate the full prefetch set (using the ID cache first).
        if (hasFolderPatterns) {
            val fuzzyIds = fuzzyMatches.map { it.id }
            val allCached =
                fileRepository.areAllIdsCached(exactRankedIds) &&
                    fileRepository.areAllIdsCached(fuzzyIds) &&
                    fileRepository.areAllUrisCached(nicknameOnlyUris)
            if (!allCached) {
                delay(UNCACHED_HYDRATION_DEBOUNCE_MS)
                currentCoroutineContext().ensureActive()
            }
            val exactFiles = hydrateIds(exactRankedIds, allCached).filter(isVisible)
            val nicknameFiles = hydrateNicknameUris(nicknameOnlyUris, isVisible, request.extensionQuery)
            val fuzzyFiles =
                if (fuzzyIds.isEmpty()) emptyList() else hydrateIds(fuzzyIds, allCached).filter(isVisible)
            return finalizeResults(request, exactFiles, nicknameFiles, fuzzyFiles, fuzzyMatches) to null
        }

        // Two-speed hydration for large uncached Files alias result sets: emit visible top rows
        // after one small MediaStore query, then hydrate the remaining rows in followUp.
        val targetExactCap = minOf(exactRankedIds.size, request.resultLimit + HYDRATION_VISIBILITY_BUFFER)
        val shouldSplitAliasHydration =
            request.isAliasSearch &&
                exactRankedIds.size > EAGER_HYDRATION_COUNT_ALIAS &&
                !fileRepository.areAllIdsCached(exactRankedIds.subList(0, targetExactCap))

        if (shouldSplitAliasHydration) {
            val eagerEnd = minOf(exactRankedIds.size, EAGER_HYDRATION_COUNT_ALIAS + HYDRATION_VISIBILITY_BUFFER)
            val eagerIds = exactRankedIds.subList(0, eagerEnd)
            val eagerCached =
                fileRepository.areAllIdsCached(eagerIds) &&
                    fileRepository.areAllUrisCached(nicknameOnlyUris)
            if (!eagerCached) {
                delay(UNCACHED_HYDRATION_DEBOUNCE_MS)
                currentCoroutineContext().ensureActive()
            }
            val eagerExactFiles = hydrateIds(eagerIds, eagerCached).filter(isVisible)
            val nicknameFiles = hydrateNicknameUris(nicknameOnlyUris, isVisible, request.extensionQuery)
            val eagerResults =
                finalizeResults(request, eagerExactFiles, nicknameFiles, emptyList(), emptyList())
            val remainingEnd = minOf(exactRankedIds.size, request.resultLimit + HYDRATION_VISIBILITY_BUFFER * 2)
            val remainingIds =
                if (remainingEnd > eagerEnd) exactRankedIds.subList(eagerEnd, remainingEnd) else emptyList()
            val followUp =
                if (remainingIds.isEmpty() && fuzzyMatches.isEmpty()) {
                    null
                } else {
                    PendingAliasFollowUp(
                        request = request,
                        eagerExactFiles = eagerExactFiles + nicknameFiles,
                        remainingExactIds = remainingIds,
                        fuzzyMatches = fuzzyMatches,
                        isVisible = isVisible,
                    )
                }
            return eagerResults to followUp
        }

        // Fast single-pass hydration: hydrate only top resultLimit + small visibility buffer.
        val initialExactIds = exactRankedIds.subList(0, targetExactCap)
        val fuzzyCap =
            minOf(
                fuzzyMatches.size,
                (request.resultLimit - exactRankedIds.size).coerceAtLeast(0) + HYDRATION_VISIBILITY_BUFFER,
            )
        val initialFuzzyIds =
            if (fuzzyCap > 0) List(fuzzyCap) { fuzzyMatches[it].id } else emptyList()

        val allCached =
            fileRepository.areAllIdsCached(initialExactIds) &&
                fileRepository.areAllIdsCached(initialFuzzyIds) &&
                fileRepository.areAllUrisCached(nicknameOnlyUris)

        if (!allCached) {
            delay(UNCACHED_HYDRATION_DEBOUNCE_MS)
            currentCoroutineContext().ensureActive()
        }

        val hydratedExact = hydrateIds(initialExactIds, allCached).filter(isVisible).toMutableList()
        val nicknameFiles = hydrateNicknameUris(nicknameOnlyUris, isVisible, request.extensionQuery)

        // If rare .Trash / recently deleted rows caused a shortfall, top up from remaining ranked ids.
        if (hydratedExact.size + nicknameFiles.size < request.resultLimit && targetExactCap < exactRankedIds.size) {
            val overflowIds = exactRankedIds.subList(targetExactCap, exactRankedIds.size)
            val overflowCached = fileRepository.areAllIdsCached(overflowIds)
            hydratedExact.addAll(hydrateIds(overflowIds, overflowCached).filter(isVisible))
        }

        val hydratedFuzzy =
            if (initialFuzzyIds.isEmpty() || hydratedExact.size + nicknameFiles.size >= request.resultLimit) {
                emptyList()
            } else {
                hydrateIds(initialFuzzyIds, allCached).filter(isVisible)
            }

        return finalizeResults(request, hydratedExact, nicknameFiles, hydratedFuzzy, fuzzyMatches) to null
    }

    private suspend fun hydrateAliasFollowUp(followUp: PendingAliasFollowUp): List<DeviceFile> {
        currentCoroutineContext().ensureActive()
        val remainingExact =
            if (followUp.remainingExactIds.isEmpty()) {
                emptyList()
            } else {
                val cached = fileRepository.areAllIdsCached(followUp.remainingExactIds)
                hydrateIds(followUp.remainingExactIds, cached).filter(followUp.isVisible)
            }
        val combinedExact = followUp.eagerExactFiles + remainingExact
        val fuzzyFiles =
            if (followUp.fuzzyMatches.isEmpty() || combinedExact.size >= followUp.request.resultLimit) {
                emptyList()
            } else {
                val fuzzyIds = followUp.fuzzyMatches.map { it.id }
                val cached = fileRepository.areAllIdsCached(fuzzyIds)
                hydrateIds(fuzzyIds, cached).filter(followUp.isVisible)
            }
        return finalizeResults(
            request = followUp.request,
            exactFiles = combinedExact,
            nicknameFiles = emptyList(),
            fuzzyFiles = fuzzyFiles,
            fuzzyMatches = followUp.fuzzyMatches,
        )
    }

    private fun finalizeResults(
        request: Request,
        exactFiles: List<DeviceFile>,
        nicknameFiles: List<DeviceFile>,
        fuzzyFiles: List<DeviceFile>,
        fuzzyMatches: List<FileNameIndex.FuzzyMatch>,
    ): List<DeviceFile> {
        if (request.isExtensionOnlyQuery) {
            val scores = request.recencyIndex.fileScores
            return if (scores.isEmpty()) {
                exactFiles.take(request.resultLimit)
            } else {
                exactFiles.sortedByDescending { scores[it.uri.toString()] ?: 0 }.take(request.resultLimit)
            }
        }

        val combinedExact =
            if (nicknameFiles.isEmpty()) exactFiles else exactFiles + nicknameFiles
        val rankedExact =
            if (combinedExact.isEmpty()) {
                emptyList()
            } else {
                resultRanker.filterAndRankFiles(
                    files = combinedExact,
                    queryContext = request.queryContext,
                    recentFileScores = request.recencyIndex.fileScores,
                    fileOpenCounts = request.recencyIndex.fileOpenCounts,
                    secondaryRankingSignal = request.secondaryRankingSignal,
                    enableFuzzyMatching = false,
                    fuzzyMinScore = request.fuzzyMinScore,
                    fuzzyMaxEditDistance = request.fuzzyMaxEditDistance,
                    resultLimit = request.resultLimit,
                )
            }

        if (rankedExact.size >= request.resultLimit || fuzzyFiles.isEmpty()) {
            return rankedExact
        }

        val remainingSlots = request.resultLimit - rankedExact.size
        val exactUris = HashSet<String>(rankedExact.size * 2)
        for (i in rankedExact.indices) exactUris.add(rankedExact[i].uri.toString())

        val scoreById = HashMap<Long, Int>(fuzzyMatches.size * 2)
        for (i in fuzzyMatches.indices) scoreById[fuzzyMatches[i].id] = fuzzyMatches[i].score

        val distinctFuzzy =
            fuzzyFiles
                .filterNot { it.uri.toString() in exactUris }
                .distinctBy { it.uri.toString() }
                .sortedWith(
                    compareByDescending<DeviceFile> { file ->
                        val id = FileSearchRepository.parseMediaStoreFileId(file.uri.toString())
                        if (id != null) scoreById[id] ?: 0 else 0
                    }.thenByDescending { file ->
                        val key = file.uri.toString()
                        when (request.secondaryRankingSignal) {
                            SecondaryRankingSignal.RECENCY -> request.recencyIndex.fileScores[key] ?: 0
                            SecondaryRankingSignal.MOST_OPENED -> request.recencyIndex.fileOpenCounts[key] ?: 0
                            SecondaryRankingSignal.NONE -> 0
                        }
                    }.thenBy { it.displayName.lowercase() },
                )
                .take(remainingSlots)

        return if (distinctFuzzy.isEmpty()) rankedExact else rankedExact + distinctFuzzy
    }

    private suspend fun fallbackSearch(
        request: Request,
        excludedFileUris: Set<String>,
        excludedFileExtensions: Set<String>,
        folderWhitelistPatterns: Set<String>,
        folderBlacklistPatterns: Set<String>,
    ): List<DeviceFile> {
        val candidates =
            withQueryCancellation { cancellationSignal ->
                fileSearchHandler.searchFiles(
                    queryContext = request.queryContext,
                    enabledFileTypes = request.enabledFileTypes,
                    excludedFileUris = excludedFileUris,
                    excludedFileExtensions = excludedFileExtensions,
                    folderWhitelistPatterns = folderWhitelistPatterns,
                    folderBlacklistPatterns = folderBlacklistPatterns,
                    showFolders = request.showFolders,
                    showSystemFiles = request.showSystemFiles,
                    recentFileScores = request.recencyIndex.fileScores,
                    fileOpenCounts = request.recencyIndex.fileOpenCounts,
                    secondaryRankingSignal = request.secondaryRankingSignal,
                    includeFuzzyCandidates = request.enableFuzzyMatching,
                    resultLimit = request.resultLimit,
                    fuzzyCandidateLimit = request.fuzzyCandidateLimit,
                    extensionQuery = request.extensionQuery,
                    cancellationSignal = cancellationSignal,
                )
            }
        if (request.isExtensionOnlyQuery) return candidates

        val displayNameUris = HashSet<String>(candidates.size * 2)
        for (i in candidates.indices) displayNameUris.add(candidates[i].uri.toString())
        val nicknameOnlyUris =
            userPreferences
                .findFilesWithMatchingNickname(request.queryContext.normalizedQuery)
                .asSequence()
                .filterNot { it in excludedFileUris || it in displayNameUris }
                .take(request.resultLimit * 2)
                .toList()

        val nicknameResults =
            if (nicknameOnlyUris.isEmpty()) {
                emptyList()
            } else {
                val isVisible =
                    FileSearchAlgorithm.visibilityPredicate(
                        enabledFileTypes = request.enabledFileTypes,
                        excludedFileUris = excludedFileUris,
                        excludedFileExtensions = excludedFileExtensions,
                        folderWhitelistPatterns = folderWhitelistPatterns,
                        folderBlacklistPatterns = folderBlacklistPatterns,
                        showFolders = request.showFolders,
                        showSystemFiles = request.showSystemFiles,
                    )
                hydrateNicknameUris(nicknameOnlyUris, isVisible, request.extensionQuery)
            }

        // When fuzzy is off and no nickname-only files were added, FileSearchHandler already ranked.
        if (!request.enableFuzzyMatching && nicknameResults.isEmpty()) {
            return candidates
        }

        return resultRanker.filterAndRankFiles(
            files = if (nicknameResults.isEmpty()) candidates else candidates + nicknameResults,
            queryContext = request.queryContext,
            recentFileScores = request.recencyIndex.fileScores,
            fileOpenCounts = request.recencyIndex.fileOpenCounts,
            secondaryRankingSignal = request.secondaryRankingSignal,
            enableFuzzyMatching = request.enableFuzzyMatching,
            fuzzyMinScore = request.fuzzyMinScore,
            fuzzyMaxEditDistance = request.fuzzyMaxEditDistance,
            resultLimit = request.resultLimit,
        )
    }

    private suspend fun hydrateIds(
        ids: List<Long>,
        allCached: Boolean,
    ): List<DeviceFile> {
        if (ids.isEmpty()) return emptyList()
        if (allCached) return fileRepository.hydrateFilesByIds(ids, null)
        return withQueryCancellation { signal ->
            fileRepository.hydrateFilesByIds(ids, signal)
        }
    }

    private fun hydrateNicknameUris(
        uris: List<String>,
        isVisible: (DeviceFile) -> Boolean,
        extensionQuery: FileExtensionQuery?,
    ): List<DeviceFile> {
        if (uris.isEmpty()) return emptyList()
        return fileRepository.getFilesByUris(uris.toSet()).filter { file ->
            isVisible(file) &&
                file.displayName.contains(".") &&
                extensionQuery?.matchesFileName(file.displayName, file.isDirectory) != false
        }
    }

    private fun scheduleThumbnailPrefetch(
        files: List<DeviceFile>,
        isAliasSearch: Boolean,
    ) {
        if (isLowRamDevice || files.isEmpty()) return
        val count = if (isAliasSearch) THUMBNAIL_PREFETCH_COUNT_ALIAS else THUMBNAIL_PREFETCH_COUNT_REGULAR
        val targets = files.take(count)
        if (targets.none(FileThumbnailCache::supportsThumbnail)) return
        synchronized(thumbnailPrefetchLock) {
            thumbnailPrefetchJob?.cancel()
            thumbnailPrefetchJob =
                thumbnailPrefetchScope.launch {
                    FileThumbnailCache.prefetchThumbnails(context, targets, FILE_THUMBNAIL_LOAD_SIZE_PX)
                }
        }
    }

    private fun parseMediaStoreIds(uris: Set<String>): Set<Long> {
        if (uris.isEmpty()) return emptySet()
        val ids = HashSet<Long>(uris.size * 2)
        for (uri in uris) {
            FileSearchRepository.parseMediaStoreFileId(uri)?.let(ids::add)
        }
        return ids
    }

    private fun <V> mapStringKeysToIds(source: Map<String, V>): Map<Long, V> {
        if (source.isEmpty()) return emptyMap()
        val result = HashMap<Long, V>(source.size * 2)
        for ((uri, value) in source) {
            FileSearchRepository.parseMediaStoreFileId(uri)?.let { id -> result[id] = value }
        }
        return result
    }
}
