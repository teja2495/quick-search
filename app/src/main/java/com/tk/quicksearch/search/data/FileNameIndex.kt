package com.tk.quicksearch.search.data

import android.content.ContentResolver
import android.database.ContentObserver
import android.mtp.MtpConstants
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import com.tk.quicksearch.search.files.FileSearchPolicy
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.FileSearchTextNormalizer
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * MediaStore ids, normalized display names, and bit-packed visibility/type flags, newest-modified
 * first. File search matches, filters, ranks, and fuzzy-scores here instead of running full
 * MediaStore GLOB or recent-file scans per keystroke, then hydrates full rows only for matched ids.
 */
internal class FileNameIndex(
    internal val ids: LongArray,
    internal val normalizedNames: Array<String>,
    private val flags: ByteArray,
) {
    constructor(
        ids: LongArray,
        normalizedNames: Array<String>,
        isFolder: BooleanArray,
    ) : this(
        ids = ids,
        normalizedNames = normalizedNames,
        flags = FileNameIndexFlags.buildFlagsFromNormalizedNames(normalizedNames, isFolder),
    )

    internal class VisibilityFilter(
        enabledFileTypes: Set<FileType>,
        val showFolders: Boolean,
        val showSystemFiles: Boolean,
        val excludedExtensions: Set<String>,
        val excludedIds: Set<Long>,
        extension: String?,
    ) {
        val enabledTypeMask: Int = FileNameIndexFlags.buildFileTypeMask(enabledFileTypes)
        val extensionSuffix: String? =
            extension?.let { ".${SearchTextNormalizer.normalizeForSearch(it)}" }
    }

    internal class FuzzyMatch(
        val id: Long,
        val score: Int,
        val normalizedName: String,
    )

    // Lazily cached FuzzyMatcher.PreparedText for the newest files inspected by fuzzy search,
    // avoiding re-tokenizing the same 500 filenames on every keystroke.
    @Volatile
    private var recentFuzzyPrepared: Array<FuzzyMatcher.PreparedText?>? = null

    // Lazily cached PreparedSearchText for display names ranked by exact file search.
    private val preparedDisplayNames = ConcurrentHashMap<String, PreparedSearchText>()

    private fun preparedDisplayName(normalizedName: String): PreparedSearchText {
        preparedDisplayNames[normalizedName]?.let { return it }
        if (preparedDisplayNames.size >= PREPARED_NAME_CACHE_MAX_ENTRIES) {
            preparedDisplayNames.clear()
        }
        return FileSearchPolicy.prepareNormalizedDisplayName(normalizedName).also {
            preparedDisplayNames[normalizedName] = it
        }
    }

    private fun recentFuzzyPreparedAt(index: Int): FuzzyMatcher.PreparedText {
        if (index >= RECENT_FUZZY_CACHE_MAX) {
            return FuzzyMatcher.prepareText(normalizedNames[index])
        }
        val cache =
            recentFuzzyPrepared
                ?: arrayOfNulls<FuzzyMatcher.PreparedText>(minOf(ids.size, RECENT_FUZZY_CACHE_MAX))
                    .also { recentFuzzyPrepared = it }
        cache[index]?.let { return it }
        return FuzzyMatcher.prepareText(normalizedNames[index]).also { cache[index] = it }
    }

    /**
     * Ids in index order whose name contains every token, or contains the joined tokens once spaces,
     * hyphens, underscores, and dots are ignored. With [extension], only `.<extension>` names match;
     * otherwise only folders and names with a dot, mirroring the provider query this replaces.
     */
    fun matchingIds(
        queryTokens: List<String>,
        extension: String?,
        foldersOnly: Boolean,
        limit: Int,
        cancellationSignal: CancellationSignal?,
    ): List<Long> {
        if (limit <= 0) return emptyList()
        val tokenCount = queryTokens.size
        val singleToken = if (tokenCount == 1) queryTokens[0] else null
        val compactQuery = if (tokenCount == 1) queryTokens[0] else queryTokens.joinToString("")
        val extensionSuffix = extension?.let { ".${SearchTextNormalizer.normalizeForSearch(it)}" }
        val results = ArrayList<Long>(minOf(limit, 64))
        for (index in ids.indices) {
            if (index and CANCELLATION_CHECK_MASK == 0) cancellationSignal?.throwIfCanceled()
            val flag = flags[index].toInt()
            val folder = (flag and FLAG_IS_FOLDER) != 0
            val name = normalizedNames[index]
            val matchesType =
                when {
                    foldersOnly -> folder
                    extensionSuffix != null -> !folder && name.endsWith(extensionSuffix)
                    else -> (flag and (FLAG_IS_FOLDER or FLAG_HAS_DOT)) != 0
                }
            if (!matchesType) continue
            if (tokenCount > 0 && !matchesName(name, queryTokens, singleToken, compactQuery)) {
                continue
            }
            results.add(ids[index])
            if (results.size >= limit) break
        }
        return results
    }

    /**
     * Finds up to [prefetchLimit] visible candidates in newest-first order and ranks them in memory
     * using [FileSearchPolicy], returning their ids in ranked order. When [queryTokens] is empty
     * (extension-only query), keeps newest-first order with recently opened files ahead.
     */
    fun searchExactRankedIds(
        queryTokens: List<String>,
        preparedFileQuery: FileSearchPolicy.PreparedFileQuery,
        filter: VisibilityFilter,
        nicknamesById: Map<Long, String>,
        recentFileScoresById: Map<Long, Int>,
        fileOpenCountsById: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        prefetchLimit: Int,
        cancellationSignal: CancellationSignal? = null,
        ensureActive: () -> Unit = {},
    ): List<Long> {
        if (prefetchLimit <= 0) return emptyList()
        val tokenCount = queryTokens.size
        val singleToken = if (tokenCount == 1) queryTokens[0] else null
        val compactQuery = if (tokenCount == 1) queryTokens[0] else queryTokens.joinToString("")
        val extensionSuffix = filter.extensionSuffix
        val matchedIndices = IntArray(minOf(prefetchLimit, ids.size))
        var matchCount = 0

        for (index in ids.indices) {
            if (index and CANCELLATION_CHECK_MASK == 0) {
                cancellationSignal?.throwIfCanceled()
                ensureActive()
            }
            val flag = flags[index].toInt()
            // Match provider type rule: extension queries require the suffix; others require folder or dot.
            if (extensionSuffix == null && (flag and (FLAG_IS_FOLDER or FLAG_HAS_DOT)) == 0) continue
            if (!matchesVisibility(index, flag, filter)) continue
            if (tokenCount > 0 && !matchesName(normalizedNames[index], queryTokens, singleToken, compactQuery)) {
                continue
            }
            matchedIndices[matchCount++] = index
            if (matchCount >= prefetchLimit) break
        }

        if (matchCount == 0) return emptyList()

        // Extension-only query: keep newest-first (index) order, with recently opened files ahead.
        if (tokenCount == 0) {
            val resultIds = ArrayList<Long>(matchCount)
            for (i in 0 until matchCount) resultIds.add(ids[matchedIndices[i]])
            if (recentFileScoresById.isEmpty()) return resultIds
            return resultIds.sortedByDescending { recentFileScoresById[it] ?: 0 }
        }

        val hasNicknames = nicknamesById.isNotEmpty()
        val scored = ArrayList<ScoredIndex>(matchCount)
        for (i in 0 until matchCount) {
            val idx = matchedIndices[i]
            val id = ids[idx]
            val normalizedName = normalizedNames[idx]
            val nickname = if (hasNicknames) nicknamesById[id] else null
            val priority =
                FileSearchPolicy.matchPriorityPrepared(
                    preparedName = preparedDisplayName(normalizedName),
                    nickname = nickname,
                    preparedQuery = preparedFileQuery,
                )
            if (!SearchRankingUtils.isOtherMatch(priority)) {
                scored.add(ScoredIndex(id = id, normalizedName = normalizedName, score = priority))
            }
        }
        if (scored.isEmpty()) return emptyList()
        if (scored.size > 1) {
            scored.sortWith(
                Comparator { a, b ->
                    val priorityDiff = a.score.compareTo(b.score)
                    if (priorityDiff != 0) return@Comparator priorityDiff
                    val secondaryDiff =
                        secondaryScore(b.id, recentFileScoresById, fileOpenCountsById, secondaryRankingSignal)
                            .compareTo(
                                secondaryScore(a.id, recentFileScoresById, fileOpenCountsById, secondaryRankingSignal),
                            )
                    if (secondaryDiff != 0) return@Comparator secondaryDiff
                    a.normalizedName.compareTo(b.normalizedName)
                },
            )
        }
        val rankedIds = ArrayList<Long>(scored.size)
        for (i in scored.indices) rankedIds.add(scored[i].id)
        return rankedIds
    }

    /**
     * Runs fuzzy scoring directly over the newest [fuzzyCandidateLimit] entries in memory, avoiding
     * a 500-row MediaStore recent-files scan. Only ids meeting [fuzzyMinScore] and token coverage
     * are returned, already sorted by fuzzy score, secondary signal, and name.
     */
    fun fuzzyMatchingIds(
        queryContext: SearchQueryContext,
        filter: VisibilityFilter,
        exactMatchedIds: Set<Long>,
        nicknamesById: Map<Long, String>,
        recentFileScoresById: Map<Long, Int>,
        fileOpenCountsById: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        fuzzyCandidateLimit: Int,
        fuzzyCandidateBudget: Int,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        cancellationSignal: CancellationSignal? = null,
        ensureActive: () -> Unit = {},
    ): List<FuzzyMatch> {
        if (fuzzyCandidateLimit <= 0 || fuzzyCandidateBudget <= 0 || queryContext.normalizedQuery.isBlank()) {
            return emptyList()
        }
        val scanEnd = minOf(ids.size, fuzzyCandidateLimit)
        val preparedQuery = FuzzyMatcher.prepareText(queryContext.normalizedQuery)
        val preparedQueryTokens =
            if (queryContext.tokens.size > 1) {
                queryContext.tokens.map(FuzzyMatcher::prepareText)
            } else {
                emptyList()
            }
        val hasNicknames = nicknamesById.isNotEmpty()
        val matches = ArrayList<FuzzyMatch>(16)
        var inspected = 0

        for (index in 0 until scanEnd) {
            if (index and 63 == 0) {
                cancellationSignal?.throwIfCanceled()
                ensureActive()
            }
            val id = ids[index]
            if (exactMatchedIds.isNotEmpty() && id in exactMatchedIds) continue
            val flag = flags[index].toInt()
            if (!matchesVisibility(index, flag, filter)) continue

            inspected++
            val normalizedName = normalizedNames[index]
            val preparedTarget = recentFuzzyPreparedAt(index)
            val nickname = if (hasNicknames) nicknamesById[id] else null
            val normalizedNickname = nickname?.let(SearchTextNormalizer::normalizeForSearch)
            val preparedNickname = normalizedNickname?.let(FuzzyMatcher::prepareText)

            val score =
                FuzzyMatcher.score(
                    query = preparedQuery,
                    primaryTarget = preparedTarget,
                    secondaryTarget = preparedNickname,
                    maxEditDistance = fuzzyMaxEditDistance,
                )
            if (score >= fuzzyMinScore) {
                val allCovered =
                    if (preparedQueryTokens.size <= 1) {
                        true
                    } else {
                        val supportingNormalized =
                            NicknameUtils.searchText(nickname)
                                ?.takeIf { it.isNotBlank() }
                                ?.let(SearchTextNormalizer::normalizeForSearch)
                        FileSearchPolicy.areAllQueryTokensCoveredPrepared(
                            queryTokens = preparedQueryTokens,
                            normalizedPrimary = normalizedName,
                            preparedPrimary = preparedTarget,
                            normalizedSupporting = supportingNormalized,
                            preparedSupporting = supportingNormalized?.let(FuzzyMatcher::prepareText),
                            fuzzyMinScore = fuzzyMinScore,
                            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
                        )
                    }
                if (allCovered) {
                    matches.add(FuzzyMatch(id = id, score = score, normalizedName = normalizedName))
                }
            }
            if (inspected >= fuzzyCandidateBudget) break
        }

        if (matches.size > 1) {
            matches.sortWith(
                Comparator { a, b ->
                    val scoreDiff = b.score.compareTo(a.score)
                    if (scoreDiff != 0) return@Comparator scoreDiff
                    val secondaryDiff =
                        secondaryScore(b.id, recentFileScoresById, fileOpenCountsById, secondaryRankingSignal)
                            .compareTo(
                                secondaryScore(a.id, recentFileScoresById, fileOpenCountsById, secondaryRankingSignal),
                            )
                    if (secondaryDiff != 0) return@Comparator secondaryDiff
                    a.normalizedName.compareTo(b.normalizedName)
                },
            )
        }
        return matches
    }

    private fun matchesVisibility(
        index: Int,
        flag: Int,
        filter: VisibilityFilter,
    ): Boolean {
        val isFolder = (flag and FLAG_IS_FOLDER) != 0
        val extensionSuffix = filter.extensionSuffix
        if (extensionSuffix != null) {
            if (isFolder || !normalizedNames[index].endsWith(extensionSuffix)) return false
        }
        if (isFolder) {
            if (!filter.showFolders) return false
        } else {
            val fileTypeOrdinal = flag and FILE_TYPE_MASK
            if ((filter.enabledTypeMask and (1 shl fileTypeOrdinal)) == 0) return false
            val isSystem = (flag and FLAG_IS_SYSTEM) != 0
            if (fileTypeOrdinal == FILE_TYPE_OTHER_ORDINAL && isSystem) return false
            if ((flag and FLAG_IS_APK) != 0 && (filter.enabledTypeMask and APK_TYPE_BIT) == 0) {
                return false
            }
        }
        if (!filter.showSystemFiles && (flag and (FLAG_IS_SYSTEM or FLAG_IS_HIDDEN)) != 0) {
            return false
        }
        if (filter.excludedIds.isNotEmpty() && ids[index] in filter.excludedIds) {
            return false
        }
        if (filter.excludedExtensions.isNotEmpty() && !isFolder) {
            if (FileNameIndexFlags.hasExcludedExtension(normalizedNames[index], filter.excludedExtensions)) {
                return false
            }
        }
        return true
    }

    private class ScoredIndex(
        val id: Long,
        val normalizedName: String,
        val score: Int,
    )

    companion object {
        private const val CANCELLATION_CHECK_MASK = 0x3FF
        private const val MAX_AGE_MILLIS = 10L * 60L * 1000L
        private const val WAIT_POLL_MILLIS = 50L
        private const val RECENT_FUZZY_CACHE_MAX = 500
        private const val PREPARED_NAME_CACHE_MAX_ENTRIES = 2_000

        // Camera bursts, downloads, and syncs notify MediaStore many times in a row; rebuild once.
        private const val CHANGE_REBUILD_DELAY_MILLIS = 3_000L

        // Past this size the index costs more memory than the provider scan is worth.
        private const val MAX_INDEXED_FILES = 150_000

        private const val FILE_TYPE_MASK = FileNameIndexFlags.FILE_TYPE_MASK
        private const val FLAG_IS_FOLDER = FileNameIndexFlags.FLAG_IS_FOLDER
        private const val FLAG_HAS_DOT = FileNameIndexFlags.FLAG_HAS_DOT
        private const val FLAG_IS_SYSTEM = FileNameIndexFlags.FLAG_IS_SYSTEM
        private const val FLAG_IS_HIDDEN = FileNameIndexFlags.FLAG_IS_HIDDEN
        private const val FLAG_IS_APK = FileNameIndexFlags.FLAG_IS_APK
        private val FILE_TYPE_OTHER_ORDINAL = FileType.OTHER.ordinal
        private val APK_TYPE_BIT = 1 shl FileType.APKS.ordinal

        private class Cached(
            val index: FileNameIndex?,
            val loadedAtElapsedMillis: Long,
            val changeGeneration: Long,
        )

        private val changeGeneration = AtomicLong()
        private val isObserverRegistered = AtomicBoolean(false)
        private val loadLock = Any()
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
        private val loadExecutor by lazy {
            Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "FileNameIndexLoad").apply { isDaemon = true }
            }
        }

        // MediaStore changes only rebuild while a UI surface is visible; a hidden process just
        // marks the index stale and the next search (or the surface returning) rebuilds it.
        private val rebuildAfterChange =
            Runnable {
                val requestedBySearch = isRebuildRequestedBySearch.getAndSet(false)
                if (isSurfaceVisible || requestedBySearch) startLoadIfNeeded(rebuildStale = true)
            }
        private val isRebuildRequestedBySearch = AtomicBoolean(false)

        // Holds no snapshot, so a pending timer never keeps an old index reachable.
        private val releaseExpired = Runnable { releaseIfExpired() }

        @Volatile private var isSurfaceVisible = false

        @Volatile private var cached: Cached? = null
        @Volatile private var loadContentResolver: ContentResolver? = null
        @Volatile private var loadFilesUri: Uri? = null

        // Guarded by loadLock: the load every waiting search shares.
        private var pendingLoad: Future<FileNameIndex?>? = null

        fun currentChangeGeneration(): Long = changeGeneration.get()

        fun hasUsableIndex(): Boolean = usableOrNull()?.index != null

        /**
         * Returns the cached index immediately without blocking if one is usable, scheduling a
         * background rebuild when MediaStore changed since it was loaded. Returns null when cold.
         */
        fun getIfReady(
            contentResolver: ContentResolver,
            filesUri: Uri,
        ): FileNameIndex? {
            loadContentResolver = contentResolver
            loadFilesUri = filesUri
            ensureObserverRegistered(contentResolver, filesUri)
            val snapshot = usableOrNull() ?: return null
            if (snapshot.changeGeneration != changeGeneration.get()) {
                isRebuildRequestedBySearch.set(true)
                scheduleRebuildAfterChange()
            }
            return snapshot.index
        }

        /**
         * The current index, or null when the library is too large to index or the read failed.
         * After a MediaStore change the previous index is still returned while a rebuild runs in
         * the background; deleted ids simply find no row and new files appear once it finishes.
         * Without any index the caller waits for the shared load, but stops waiting (throwing
         * [android.os.OperationCanceledException]) once [cancellationSignal] is cancelled, leaving
         * the load running for the next keystroke.
         */
        fun get(
            contentResolver: ContentResolver,
            filesUri: Uri,
            cancellationSignal: CancellationSignal?,
        ): FileNameIndex? {
            loadContentResolver = contentResolver
            loadFilesUri = filesUri
            ensureObserverRegistered(contentResolver, filesUri)
            usableOrNull()?.let { snapshot ->
                if (snapshot.changeGeneration != changeGeneration.get()) {
                    isRebuildRequestedBySearch.set(true)
                    scheduleRebuildAfterChange()
                }
                return snapshot.index
            }
            val load = startLoadIfNeeded(rebuildStale = false) ?: return usableOrNull()?.index
            while (true) {
                try {
                    return load.get(WAIT_POLL_MILLIS, TimeUnit.MILLISECONDS)
                } catch (_: TimeoutException) {
                    cancellationSignal?.throwIfCanceled()
                } catch (_: ExecutionException) {
                    return null
                }
            }
        }

        /** Drops the index and forces the next file search to rebuild it before matching. */
        fun invalidate() {
            changeGeneration.incrementAndGet()
            release()
        }

        /** Drops the index; the next file search rebuilds it. */
        fun release() {
            mainHandler.removeCallbacks(releaseExpired)
            cached = null
        }

        /**
         * Starts loading the index in the background without waiting, e.g. during phased startup
         * or right after an explicit reload so the next search finds it ready sooner.
         */
        fun prewarm(
            contentResolver: ContentResolver,
            filesUri: Uri,
        ) {
            loadContentResolver = contentResolver
            loadFilesUri = filesUri
            ensureObserverRegistered(contentResolver, filesUri)
            if (usableOrNull() == null) startLoadIfNeeded(rebuildStale = false)
        }

        /**
         * Called when the first UI surface becomes visible or the last one is hidden. Becoming visible
         * refreshes an index that went stale while hidden, so it is current before the user types.
         */
        fun onSurfaceVisibilityChanged(visible: Boolean) {
            isSurfaceVisible = visible
            if (!visible) return
            val snapshot = usableOrNull() ?: return
            if (snapshot.changeGeneration != changeGeneration.get()) startLoadIfNeeded(rebuildStale = true)
        }

        /**
         * Starts the shared load unless one is running. Returns null when no load is needed: a
         * change-triggered rebuild with no index to refresh, or one that is already current.
         */
        private fun startLoadIfNeeded(rebuildStale: Boolean): Future<FileNameIndex?>? {
            val contentResolver = loadContentResolver ?: return null
            val filesUri = loadFilesUri ?: return null
            synchronized(loadLock) {
                pendingLoad?.takeUnless { it.isDone }?.let { return it }
                if (rebuildStale) {
                    val snapshot = cached ?: return null
                    if (snapshot.changeGeneration == changeGeneration.get()) return null
                }
                val load = loadExecutor.submit<FileNameIndex?> { loadAndCache(contentResolver, filesUri) }
                pendingLoad = load
                return load
            }
        }

        private fun loadAndCache(
            contentResolver: ContentResolver,
            filesUri: Uri,
        ): FileNameIndex? {
            val generation = changeGeneration.get()
            val startElapsed = SystemClock.elapsedRealtime()
            val index = runCatching { load(contentResolver, filesUri) }.getOrNull()
            SnapshotLoadLog.loaded("File name index", index?.ids?.size ?: -1, startElapsed)
            val snapshot = Cached(index, SystemClock.elapsedRealtime(), generation)
            cached = snapshot
            scheduleRelease()
            // Changes during the scan may be missing from it; pick them up with one more rebuild.
            if (generation != changeGeneration.get()) scheduleRebuildAfterChange()
            return index
        }

        // An expired index is never reused, so free it when it expires rather than at the next
        // search. One timer for the newest snapshot; replaced indexes become collectable at once.
        private fun scheduleRelease() {
            mainHandler.removeCallbacks(releaseExpired)
            mainHandler.postDelayed(releaseExpired, MAX_AGE_MILLIS)
        }

        private fun releaseIfExpired() {
            val snapshot = cached ?: return
            val age = SystemClock.elapsedRealtime() - snapshot.loadedAtElapsedMillis
            if (age in 0 until MAX_AGE_MILLIS) {
                mainHandler.postDelayed(releaseExpired, MAX_AGE_MILLIS - age)
            } else if (cached === snapshot) {
                cached = null
            }
        }

        private fun scheduleRebuildAfterChange() {
            mainHandler.removeCallbacks(rebuildAfterChange)
            mainHandler.postDelayed(rebuildAfterChange, CHANGE_REBUILD_DELAY_MILLIS)
        }

        /** The cached index if it is within its TTL, even when MediaStore changed since. */
        private fun usableOrNull(): Cached? {
            val snapshot = cached ?: return null
            val age = SystemClock.elapsedRealtime() - snapshot.loadedAtElapsedMillis
            return snapshot.takeIf { age in 0 until MAX_AGE_MILLIS }
        }

        private fun load(
            contentResolver: ContentResolver,
            filesUri: Uri,
        ): FileNameIndex? {
            val projection =
                arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    "format",
                    MediaStore.Files.FileColumns.MIME_TYPE,
                )
            return contentResolver
                .query(
                    filesUri,
                    projection,
                    null,
                    null,
                    "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
                )?.use { cursor ->
                    val count = cursor.count
                    if (count > MAX_INDEXED_FILES) return null
                    val ids = LongArray(count)
                    val names = arrayOfNulls<String>(count)
                    val flags = ByteArray(count)
                    var size = 0
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1) ?: continue
                        val normalizedName = SearchTextNormalizer.normalizeForSearch(name)
                        val folder = !cursor.isNull(2) && cursor.getInt(2) == MtpConstants.FORMAT_ASSOCIATION
                        val mimeType = if (folder || cursor.isNull(3)) null else cursor.getString(3)
                        ids[size] = cursor.getLong(0)
                        names[size] = normalizedName
                        flags[size] = FileNameIndexFlags.computeFlags(normalizedName, mimeType, folder)
                        size++
                    }
                    @Suppress("UNCHECKED_CAST")
                    FileNameIndex(
                        ids = if (size == count) ids else ids.copyOf(size),
                        normalizedNames = (if (size == count) names else names.copyOf(size)) as Array<String>,
                        flags = if (size == count) flags else flags.copyOf(size),
                    )
                }
        }

        private fun ensureObserverRegistered(
            contentResolver: ContentResolver,
            filesUri: Uri,
        ) {
            if (!isObserverRegistered.compareAndSet(false, true)) return
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        changeGeneration.incrementAndGet()
                        scheduleRebuildAfterChange()
                    }
                }
            val registered =
                runCatching { contentResolver.registerContentObserver(filesUri, true, observer) }.isSuccess
            // Without an observer the TTL alone bounds staleness; retry registration next search.
            if (!registered) isObserverRegistered.set(false)
        }

        private fun matchesName(
            name: String,
            queryTokens: List<String>,
            singleToken: String?,
            compactQuery: String,
        ): Boolean {
            if (singleToken != null) {
                if (name.contains(singleToken)) return true
                return containsIgnoringSeparators(name, singleToken)
            }
            var allPresent = true
            for (i in queryTokens.indices) {
                if (!name.contains(queryTokens[i])) {
                    allPresent = false
                    break
                }
            }
            if (allPresent) return true
            return containsIgnoringSeparators(name, compactQuery)
        }

        private fun secondaryScore(
            id: Long,
            recentFileScoresById: Map<Long, Int>,
            fileOpenCountsById: Map<Long, Int>,
            signal: SecondaryRankingSignal,
        ): Int =
            when (signal) {
                SecondaryRankingSignal.RECENCY -> recentFileScoresById[id] ?: 0
                SecondaryRankingSignal.MOST_OPENED -> fileOpenCountsById[id] ?: 0
                SecondaryRankingSignal.NONE -> 0
            }

        private fun isFileNameSeparator(char: Char): Boolean =
            char == ' ' || char == '-' || char == '_' || char == '.'

        /** Whether [needle] occurs in [text] once file-name separators in [text] are skipped. */
        internal fun containsIgnoringSeparators(
            text: String,
            needle: String,
        ): Boolean {
            val needleLen = needle.length
            if (needleLen == 0) return true
            val textLen = text.length
            if (needleLen > textLen) return false
            val firstChar = needle[0]
            if (isFileNameSeparator(firstChar)) return false

            var start = text.indexOf(firstChar)
            while (start >= 0 && textLen - start >= needleLen) {
                var textIndex = start + 1
                var needleIndex = 1
                while (textIndex < textLen && needleIndex < needleLen) {
                    val char = text[textIndex++]
                    if (isFileNameSeparator(char)) continue
                    if (char != needle[needleIndex]) break
                    needleIndex++
                }
                if (needleIndex == needleLen) return true
                start = text.indexOf(firstChar, start + 1)
            }
            return false
        }
    }
}
