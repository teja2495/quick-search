package com.tk.quicksearch.search.data

import android.app.ActivityManager
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.mtp.MtpConstants
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.MediaStore
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.utils.FileSearchTextNormalizer
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.LinkedHashMap
import java.util.Locale

class FileSearchRepository(
    context: Context,
) {
    // Application context: the name index keeps this resolver in a static, so an Activity's would leak.
    private val context: Context = context.applicationContext
    private val contentResolver = context.contentResolver
    private val recentFilesByUri = buildRecentFilesCache()
    private val isLowRamDevice by lazy {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    }

    // The newest files, which fuzzy search scores on every keystroke; read once per typing session
    // rather than scanning MediaStore again each time.
    private var recentFilesSnapshot: List<DeviceFile> = emptyList()
    private var recentFilesSnapshotLimit = 0
    private var recentFilesSnapshotAtMillis = 0L

    companion object {
        private const val COLUMN_FORMAT = "format"
        private const val BATCH_ID_QUERY_CHUNK_SIZE = 200
        private const val MAX_RECENT_FILE_SNAPSHOT_SIZE = 400
        private const val MAX_HYDRATED_ID_CACHE_SIZE = 1_500
        private const val LOW_RAM_HYDRATED_ID_CACHE_SIZE = 250
        private const val SQL_DOT = "'.'"
        private const val SQL_EMPTY = "''"
        private const val SQL_HYPHEN = "'-'"
        private const val SQL_SPACE = "' '"
        private const val SQL_UNDERSCORE = "'_'"
        private const val RECENT_FILES_SNAPSHOT_MAX_AGE_MILLIS = 30_000L

        // The largest fuzzy candidate limit for files. Fetched once so the limit growing with the
        // query length (175, 275, 500) reuses one snapshot instead of rescanning MediaStore.
        private const val RECENT_FILES_SNAPSHOT_FETCH_SIZE = 500

        private val FILE_PROJECTION = buildFileProjection()

        private const val DATE_MODIFIED_SORT = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"

        // Process-wide generation-aware cache of hydrated MediaStore DeviceFiles by row _ID so
        // consecutive keystrokes and overlay/main surfaces skip repeated _ID IN (...) IPC reads.
        private val idCacheLock = Any()
        @Volatile private var idCacheMaxSize = MAX_HYDRATED_ID_CACHE_SIZE
        private var idCacheGeneration = -1L
        private val hydratedFilesById =
            object : LinkedHashMap<Long, DeviceFile>(256, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<Long, DeviceFile>?,
                ): Boolean = size > idCacheMaxSize
            }

        fun releaseMemoryCaches() {
            synchronized(idCacheLock) {
                hydratedFilesById.clear()
                idCacheGeneration = -1L
            }
        }

        internal fun parseMediaStoreFileId(uriString: String): Long? {
            if (!uriString.startsWith("content://media/")) return null
            val lastSlash = uriString.lastIndexOf('/')
            if (lastSlash <= 0 || lastSlash >= uriString.lastIndex) return null
            val id = uriString.substring(lastSlash + 1).toLongOrNull() ?: return null
            if (id <= 0L) return null
            val collectionEnd = lastSlash
            val collectionStart = uriString.lastIndexOf('/', collectionEnd - 1)
            if (collectionStart < 0) return null
            if (!uriString.regionMatches(collectionStart + 1, "file", 0, 4) ||
                collectionEnd - (collectionStart + 1) != 4
            ) {
                return null
            }
            return id
        }

        private fun buildFileProjection(): Array<String> {
            val projection =
                mutableListOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
                    COLUMN_FORMAT,
                )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                projection.add(MediaStore.MediaColumns.RELATIVE_PATH)
                projection.add(MediaStore.MediaColumns.VOLUME_NAME)
            }

            return projection.toTypedArray()
        }

        private fun buildRecentFilesCache(): LinkedHashMap<String, DeviceFile> =
            object : LinkedHashMap<String, DeviceFile>(MAX_RECENT_FILE_SNAPSHOT_SIZE, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, DeviceFile>?,
                ): Boolean = size > MAX_RECENT_FILE_SNAPSHOT_SIZE
            }
    }

    fun hasPermission(): Boolean = PermissionUtils.hasFileAccessPermission(context)

    /** Builds the file name index in the background ahead of the first search. */
    fun prewarmSearchIndex() {
        if (isLowRamDevice || !hasPermission()) return
        FileNameIndex.prewarm(contentResolver, getFilesContentUri())
    }

    /** Returns the cached file name index immediately without blocking, or null when cold. */
    internal fun getReadyFileNameIndex(): FileNameIndex? {
        if (isLowRamDevice || !hasPermission()) return null
        return FileNameIndex.getIfReady(contentResolver, getFilesContentUri())
    }

    /** Returns the file name index, waiting for an in-flight load if needed, or null if unavailable. */
    internal fun getOrLoadFileNameIndex(cancellationSignal: CancellationSignal? = null): FileNameIndex? {
        if (isLowRamDevice || !hasPermission()) return null
        return FileNameIndex.get(contentResolver, getFilesContentUri(), cancellationSignal)
    }

    /** O(n) check whether every MediaStore row id in [ids] is already hydrated in memory. */
    internal fun areAllIdsCached(ids: List<Long>): Boolean {
        if (ids.isEmpty()) return true
        val generation = FileNameIndex.currentChangeGeneration()
        synchronized(idCacheLock) {
            if (idCacheGeneration != generation) return false
            for (i in ids.indices) {
                if (!hydratedFilesById.containsKey(ids[i])) return false
            }
            return true
        }
    }

    /** O(n) check whether every URI string in [uris] is already cached in memory. */
    internal fun areAllUrisCached(uris: Collection<String>): Boolean {
        if (uris.isEmpty()) return true
        synchronized(recentFilesByUri) {
            for (uri in uris) {
                if (!recentFilesByUri.containsKey(uri)) return false
            }
            return true
        }
    }

    /**
     * Hydrates full [DeviceFile] rows for [ids] in order, serving cached rows from the
     * generation-aware process cache and querying MediaStore only for uncached ids.
     */
    internal fun hydrateFilesByIds(
        ids: List<Long>,
        cancellationSignal: CancellationSignal? = null,
    ): List<DeviceFile> {
        if (ids.isEmpty() || !hasPermission()) return emptyList()
        val generation = FileNameIndex.currentChangeGeneration()
        val filesById = HashMap<Long, DeviceFile>(ids.size * 4 / 3 + 1)
        var missingIds: ArrayList<Long>? = null
        synchronized(idCacheLock) {
            idCacheMaxSize = if (isLowRamDevice) LOW_RAM_HYDRATED_ID_CACHE_SIZE else MAX_HYDRATED_ID_CACHE_SIZE
            if (idCacheGeneration != generation) {
                hydratedFilesById.clear()
                idCacheGeneration = generation
            }
            for (i in ids.indices) {
                val id = ids[i]
                val cached = hydratedFilesById[id]
                if (cached != null) {
                    filesById[id] = cached
                } else {
                    if (missingIds == null) missingIds = ArrayList(ids.size - i)
                    missingIds!!.add(id)
                }
            }
        }

        val toFetch = missingIds
        if (toFetch != null && toFetch.isNotEmpty()) {
            val uri = getFilesContentUri()
            val fetched = ArrayList<Pair<Long, DeviceFile>>(toFetch.size)
            toFetch.chunked(BATCH_ID_QUERY_CHUNK_SIZE).forEach { chunkIds ->
                cancellationSignal?.throwIfCanceled()
                val selection = "${MediaStore.Files.FileColumns._ID} IN (${chunkIds.joinToString(",")})"
                contentResolver
                    .query(uri, FILE_PROJECTION, selection, null, null, cancellationSignal)
                    ?.use { cursor ->
                        val columnIndices = getColumnIndices(cursor)
                        while (cursor.moveToNext()) {
                            val file = createDeviceFileFromCursor(cursor, uri, columnIndices) ?: continue
                            val rowId = cursor.getLong(columnIndices.idIndex)
                            filesById[rowId] = file
                            fetched.add(rowId to file)
                        }
                    }
            }
            if (fetched.isNotEmpty()) {
                synchronized(idCacheLock) {
                    if (idCacheGeneration == FileNameIndex.currentChangeGeneration()) {
                        for (i in fetched.indices) {
                            val (rowId, file) = fetched[i]
                            hydratedFilesById[rowId] = file
                        }
                    }
                }
                synchronized(recentFilesByUri) {
                    for (i in fetched.indices) {
                        val file = fetched[i].second
                        recentFilesByUri[file.uri.toString()] = file
                    }
                }
            }
        }

        val results = ArrayList<DeviceFile>(ids.size)
        for (i in ids.indices) {
            filesById[ids[i]]?.let(results::add)
        }
        return results
    }

    /**
     * Performs a lightweight MediaStore read to refresh file data visibility from the provider.
     * Returns true when the query succeeds (even if no files are returned).
     */
    fun refreshFilesProviderSnapshot(): Boolean {
        if (!hasPermission()) return false
        synchronized(this) { recentFilesSnapshotAtMillis = 0L }
        FileNameIndex.invalidate()
        releaseMemoryCaches()
        // Start the rebuild now so the next search waits less; it still never sees the old index.
        if (!isLowRamDevice) FileNameIndex.prewarm(contentResolver, getFilesContentUri())

        val projection = arrayOf(MediaStore.Files.FileColumns._ID)
        return runCatching {
            contentResolver
                .query(
                    getFilesContentUri(),
                    projection,
                    null,
                    null,
                    DATE_MODIFIED_SORT,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getLong(0)
                    }
                }
            true
        }.getOrDefault(false)
    }

    fun getFilesByUris(uris: Set<String>): List<DeviceFile> {
        if (uris.isEmpty() || !hasPermission()) return emptyList()

        val orderedUris = uris.toList()
        val resultsByUri = LinkedHashMap<String, DeviceFile>(orderedUris.size)
        val pendingUris = mutableListOf<String>()

        orderedUris.forEach { uriString ->
            val cachedFile = getCachedFile(uriString)
            if (cachedFile != null) {
                resultsByUri[uriString] = cachedFile
            } else {
                pendingUris.add(uriString)
            }
        }

        if (pendingUris.isNotEmpty()) {
            val batchableKeys = mutableMapOf<MediaStoreLookupKey, String>()
            val nonBatchableUris = mutableListOf<String>()

            pendingUris.forEach { uriString ->
                val lookupKey = parseMediaStoreLookupKey(uriString)
                if (lookupKey != null) {
                    // Keep original URI for consistency with persisted pin/exclude sets.
                    batchableKeys.putIfAbsent(lookupKey, uriString)
                } else {
                    nonBatchableUris.add(uriString)
                }
            }

            if (batchableKeys.isNotEmpty()) {
                queryBatchableMediaStoreUris(batchableKeys).forEach { (originalUri, file) ->
                    resultsByUri[originalUri] = file
                    cacheFile(file)
                }
            }

            nonBatchableUris.forEach { uriString ->
                val parsedUri = parseUri(uriString) ?: return@forEach
                contentResolver
                    .query(
                        parsedUri,
                        FILE_PROJECTION,
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val columnIndices = getColumnIndices(cursor)
                            val file =
                                createDeviceFileFromCursor(
                                    cursor,
                                    parsedUri,
                                    columnIndices,
                                    useUriDirectly = true,
                                )
                            if (file != null) {
                                resultsByUri[uriString] = file
                                cacheFile(file)
                            }
                        }
                    }
            }
        }

        return resultsByUri.values.sortedBy { it.displayName.lowercase(Locale.getDefault()) }
    }

    /**
     * Display names for MediaStore [uris], keyed by the original string, from the cache or one
     * batched query per volume. Other URIs (SAF, documents) are left out for the caller to resolve.
     */
    fun getMediaStoreDisplayNames(uris: Collection<String>): Map<String, String> {
        if (uris.isEmpty() || !hasPermission()) return emptyMap()
        val names = HashMap<String, String>(uris.size)
        val batchableKeys = mutableMapOf<MediaStoreLookupKey, String>()
        uris.forEach { uriString ->
            val cachedFile = getCachedFile(uriString)
            if (cachedFile != null) {
                names[uriString] = cachedFile.displayName
            } else {
                parseMediaStoreLookupKey(uriString)?.let { batchableKeys.putIfAbsent(it, uriString) }
            }
        }
        if (batchableKeys.isNotEmpty()) {
            queryBatchableMediaStoreUris(batchableKeys).forEach { (originalUri, file) ->
                names[originalUri] = file.displayName
            }
        }
        return names
    }

    /** With [extension], only files ending in `.<extension>` match and [query] may be blank. */
    fun searchFiles(
        query: String,
        limit: Int,
        extension: String? = null,
        cancellationSignal: CancellationSignal? = null,
    ): List<DeviceFile> {
        if ((query.isBlank() && extension == null) || !hasPermission()) return emptyList()

        val queryTokens = if (query.isBlank()) emptyList() else normalizeQueryTokens(query)
        if (queryTokens.isEmpty() && extension == null) return emptyList()
        searchIndexedFiles(queryTokens, extension, foldersOnly = false, limit, cancellationSignal)
            ?.let { return it }
        val nameSelection =
            if (queryTokens.isEmpty()) {
                null
            } else {
                val displayNameTokenSelection =
                    queryTokens.joinToString(" AND ") {
                        "${MediaStore.Files.FileColumns.DISPLAY_NAME} GLOB ?"
                    }
                val compactDisplayNameSelection = "${compactDisplayNameExpression()} GLOB ?"
                "($displayNameTokenSelection OR $compactDisplayNameSelection)"
            }
        val typeSelection =
            if (extension == null) {
                "(format = ${MtpConstants.FORMAT_ASSOCIATION} OR LOWER(${MediaStore.Files.FileColumns.DISPLAY_NAME}) LIKE '%.%')"
            } else {
                "LOWER(${MediaStore.Files.FileColumns.DISPLAY_NAME}) LIKE ? ESCAPE '\\'"
            }
        val selection = listOfNotNull(nameSelection, typeSelection).joinToString(" AND ")
        val nameSelectionArgs =
            if (queryTokens.isEmpty()) {
                emptyList()
            } else {
                nameGlobArgs(queryTokens)
            }
        val selectionArgs =
            (
                nameSelectionArgs +
                    listOfNotNull(extension?.let { "%.${escapeLikeQuery(it.lowercase(Locale.ROOT))}" })
            ).toTypedArray()
        val uri = getFilesContentUri()

        val results = mutableListOf<DeviceFile>()

        contentResolver
            .query(
                uri,
                FILE_PROJECTION,
                selection,
                selectionArgs,
                DATE_MODIFIED_SORT,
                cancellationSignal,
            )?.use { cursor ->
                val columnIndices = getColumnIndices(cursor)

                while (cursor.moveToNext() && results.size < limit) {
                    cancellationSignal?.throwIfCanceled()
                    val file = createDeviceFileFromCursor(cursor, uri, columnIndices)
                    if (file != null) {
                        results.add(file)
                    }
                }
            }

        cacheFiles(results)
        return results
    }

    fun searchFolders(
        query: String,
        limit: Int,
    ): List<DeviceFile> {
        if (query.isBlank() || !hasPermission()) return emptyList()

        val queryTokens = normalizeQueryTokens(query)
        if (queryTokens.isEmpty()) return emptyList()
        searchIndexedFiles(queryTokens, extension = null, foldersOnly = true, limit, cancellationSignal = null)
            ?.let { return it }
        val displayNameTokenSelection =
            queryTokens.joinToString(" AND ") {
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} GLOB ?"
            }
        val compactDisplayNameSelection = "${compactDisplayNameExpression()} GLOB ?"
        val selection =
            "($displayNameTokenSelection OR $compactDisplayNameSelection) AND " +
                "format = ${MtpConstants.FORMAT_ASSOCIATION}"
        val selectionArgs =
            (
                nameGlobArgs(queryTokens)
            ).toTypedArray()
        val uri = getFilesContentUri()

        val results = mutableListOf<DeviceFile>()

        contentResolver
            .query(
                uri,
                FILE_PROJECTION,
                selection,
                selectionArgs,
                DATE_MODIFIED_SORT,
            )?.use { cursor ->
                val columnIndices = getColumnIndices(cursor)

                while (cursor.moveToNext() && results.size < limit) {
                    val file = createDeviceFileFromCursor(cursor, uri, columnIndices)
                    if (file != null) {
                        results.add(file)
                    }
                }
            }

        cacheFiles(results)
        return results
    }

    /** Newest-modified files first; [include] is applied while scanning so [limit] counts matches. */
    fun getRecentFiles(
        limit: Int,
        cancellationSignal: CancellationSignal? = null,
        include: (DeviceFile) -> Boolean = { true },
    ): List<DeviceFile> = queryRecentFiles(limit, cancellationSignal, cacheResults = true, include)

    private fun queryRecentFiles(
        limit: Int,
        cancellationSignal: CancellationSignal?,
        cacheResults: Boolean,
        include: (DeviceFile) -> Boolean = { true },
    ): List<DeviceFile> {
        if (limit <= 0 || !hasPermission()) return emptyList()

        val uri = getFilesContentUri()
        val results = mutableListOf<DeviceFile>()
        contentResolver
            .query(
                uri,
                FILE_PROJECTION,
                null,
                null,
                DATE_MODIFIED_SORT,
                cancellationSignal,
            )?.use { cursor ->
                val columnIndices = getColumnIndices(cursor)
                while (cursor.moveToNext() && results.size < limit) {
                    cancellationSignal?.throwIfCanceled()
                    val file = createDeviceFileFromCursor(cursor, uri, columnIndices)
                    if (file != null && include(file)) {
                        results.add(file)
                    }
                }
            }

        if (cacheResults) cacheFiles(results)
        return results
    }

    /** [getRecentFiles] without a filter, reused for a short while across keystrokes. */
    fun getRecentFilesSnapshot(
        limit: Int,
        cancellationSignal: CancellationSignal? = null,
    ): List<DeviceFile> {
        val now = SystemClock.elapsedRealtime()
        synchronized(this) {
            if (recentFilesSnapshotLimit >= limit &&
                recentFilesSnapshotAtMillis != 0L &&
                now - recentFilesSnapshotAtMillis < RECENT_FILES_SNAPSHOT_MAX_AGE_MILLIS
            ) {
                return recentFilesSnapshot.take(limit)
            }
        }
        val fetchLimit = if (isLowRamDevice) limit else maxOf(limit, RECENT_FILES_SNAPSHOT_FETCH_SIZE)
        // Fuzzy candidates are mostly discarded, so keep them out of the URI cache that pinned and
        // recent files rely on.
        val files = queryRecentFiles(fetchLimit, cancellationSignal, cacheResults = false)
        synchronized(this) {
            recentFilesSnapshot = files
            recentFilesSnapshotLimit = fetchLimit
            recentFilesSnapshotAtMillis = now
        }
        return files.take(limit)
    }

    /** Matches names in memory, then reads full rows for matched ids; null falls back to a provider scan. */
    private fun searchIndexedFiles(
        queryTokens: List<String>,
        extension: String?,
        foldersOnly: Boolean,
        limit: Int,
        cancellationSignal: CancellationSignal?,
    ): List<DeviceFile>? {
        if (isLowRamDevice) return null
        val uri = getFilesContentUri()
        val index = FileNameIndex.get(contentResolver, uri, cancellationSignal) ?: return null
        val ids = index.matchingIds(queryTokens, extension, foldersOnly, limit, cancellationSignal)
        if (ids.isEmpty()) return emptyList()
        return hydrateFilesByIds(ids, cancellationSignal)
    }

    private fun normalizeQuery(query: String): String =
        SearchTextNormalizer.normalizeForSearch(
            SearchTextNormalizer.normalizeQueryWhitespace(query),
        )

    private fun normalizeQueryTokens(query: String): List<String> =
        FileSearchTextNormalizer.queryTokens(normalizeQuery(query))

    /** Per-token patterns, then one for the tokens joined (matched against the compact name). */
    private fun nameGlobArgs(queryTokens: List<String>): List<String> =
        queryTokens.map(FileSearchTextNormalizer::containsGlobPattern) +
            FileSearchTextNormalizer.containsGlobPattern(queryTokens.joinToString(""))

    private fun compactDisplayNameExpression(): String {
        val withoutSpaces = "REPLACE(${MediaStore.Files.FileColumns.DISPLAY_NAME}, $SQL_SPACE, $SQL_EMPTY)"
        val withoutHyphens = "REPLACE($withoutSpaces, $SQL_HYPHEN, $SQL_EMPTY)"
        val withoutUnderscores = "REPLACE($withoutHyphens, $SQL_UNDERSCORE, $SQL_EMPTY)"
        return "REPLACE($withoutUnderscores, $SQL_DOT, $SQL_EMPTY)"
    }

    private fun escapeLikeQuery(query: String): String =
        buildString(query.length) {
            query.forEach { char ->
                when (char) {
                    '\\', '%', '_' -> {
                        append('\\')
                        append(char)
                    }
                    else -> append(char)
                }
            }
        }

    private fun getFilesContentUri(): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

    private fun parseUri(uriString: String): Uri? = runCatching { Uri.parse(uriString) }.getOrNull()

    private data class MediaStoreLookupKey(
        val volumeName: String,
        val id: Long,
    )

    private fun parseMediaStoreLookupKey(uriString: String): MediaStoreLookupKey? {
        val parsedUri = parseUri(uriString) ?: return null
        if (parsedUri.scheme != "content") return null
        if (parsedUri.authority != MediaStore.AUTHORITY) return null

        val pathSegments = parsedUri.pathSegments
        if (pathSegments.size < 3) return null

        val volumeName = pathSegments[0]
        val collection = pathSegments[1]
        if (collection != "file") return null

        val id = runCatching { ContentUris.parseId(parsedUri) }.getOrNull() ?: return null
        if (id <= 0L) return null

        return MediaStoreLookupKey(volumeName = volumeName, id = id)
    }

    private fun queryBatchableMediaStoreUris(
        keysToOriginalUri: Map<MediaStoreLookupKey, String>,
    ): Map<String, DeviceFile> {
        val filesByUri = mutableMapOf<String, DeviceFile>()

        keysToOriginalUri.keys
            .groupBy { it.volumeName }
            .forEach { (volumeName, volumeKeys) ->
                val baseUri = MediaStore.Files.getContentUri(volumeName)
                val ids = volumeKeys.map { it.id }

                ids.chunked(BATCH_ID_QUERY_CHUNK_SIZE).forEach { chunkIds ->
                    val placeholders = chunkIds.joinToString(",") { "?" }
                    val selection = "${MediaStore.Files.FileColumns._ID} IN ($placeholders)"
                    val selectionArgs = chunkIds.map { it.toString() }.toTypedArray()

                    val cursor = runCatching {
                        contentResolver.query(baseUri, FILE_PROJECTION, selection, selectionArgs, null)
                    }.getOrElse { e ->
                        // Some devices don't expose volume-specific URIs (e.g. external_primary).
                        // Fall back to the virtual external volume which covers all external storage.
                        if (e is IllegalArgumentException && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            runCatching {
                                contentResolver.query(
                                    MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                                    FILE_PROJECTION,
                                    selection,
                                    selectionArgs,
                                    null,
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                    }

                    cursor?.use { cursor ->
                            val columnIndices = getColumnIndices(cursor)
                            while (cursor.moveToNext()) {
                                val rowId = cursor.getLong(columnIndices.idIndex)
                                val key = MediaStoreLookupKey(volumeName = volumeName, id = rowId)
                                val originalUriString = keysToOriginalUri[key] ?: continue
                                val originalUri = parseUri(originalUriString) ?: continue
                                val file =
                                    createDeviceFileFromCursor(
                                        cursor,
                                        originalUri,
                                        columnIndices,
                                        useUriDirectly = true,
                                    ) ?: continue
                                filesByUri[originalUriString] = file
                            }
                        }
                }
            }

        return filesByUri
    }

    private fun getCachedFile(uriString: String): DeviceFile? =
        synchronized(recentFilesByUri) { recentFilesByUri[uriString] }

    private fun cacheFile(file: DeviceFile) {
        synchronized(recentFilesByUri) {
            recentFilesByUri[file.uri.toString()] = file
        }
    }

    private fun cacheFiles(files: List<DeviceFile>) {
        if (files.isEmpty()) return
        synchronized(recentFilesByUri) {
            files.forEach { file ->
                recentFilesByUri[file.uri.toString()] = file
            }
        }
    }

    private data class ColumnIndices(
        val idIndex: Int,
        val nameIndex: Int,
        val mimeIndex: Int,
        val modifiedIndex: Int,
        val formatIndex: Int,
        val relativePathIndex: Int,
        val volumeNameIndex: Int,
    )

    private fun getColumnIndices(cursor: Cursor): ColumnIndices =
        ColumnIndices(
            idIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID),
            nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME),
            mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE),
            modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED),
            formatIndex = cursor.getColumnIndex(COLUMN_FORMAT),
            relativePathIndex = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH),
            volumeNameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME),
        )

    /**
     * Creates a DeviceFile from a cursor row.
     * @param cursor The cursor positioned at the row to read
     * @param baseUri The base URI for building the file URI
     * @param columnIndices Pre-computed column indices for efficiency
     * @param useUriDirectly If true, uses baseUri directly; if false, builds URI from file ID
     */
    private fun createDeviceFileFromCursor(
        cursor: Cursor,
        baseUri: Uri,
        columnIndices: ColumnIndices,
        useUriDirectly: Boolean = false,
    ): DeviceFile? {
        val name = cursor.getString(columnIndices.nameIndex) ?: return null
        val mimeType = cursor.getString(columnIndices.mimeIndex)
        val modified =
            if (cursor.isNull(columnIndices.modifiedIndex)) {
                0L
            } else {
                cursor.getLong(columnIndices.modifiedIndex)
            }
        val isDirectory =
            columnIndices.formatIndex != -1 &&
                !cursor.isNull(columnIndices.formatIndex) &&
                cursor.getInt(columnIndices.formatIndex) == MtpConstants.FORMAT_ASSOCIATION
        val relativePath =
            if (columnIndices.relativePathIndex != -1 && !cursor.isNull(columnIndices.relativePathIndex)) {
                cursor.getString(columnIndices.relativePathIndex)
            } else {
                null
            }
        val volumeName =
            if (columnIndices.volumeNameIndex != -1 && !cursor.isNull(columnIndices.volumeNameIndex)) {
                cursor.getString(columnIndices.volumeNameIndex)
            } else {
                null
            }

        // For URI-based queries, use the original URI to maintain consistency with pinned files.
        // For search queries, build the URI from the file ID.
        val fileUri =
            if (useUriDirectly) {
                baseUri
            } else {
                val id = cursor.getLong(columnIndices.idIndex)
                ContentUris.withAppendedId(baseUri, id)
            }

        return DeviceFile(
            uri = fileUri,
            displayName = name,
            mimeType = mimeType,
            lastModified = modified,
            isDirectory = isDirectory,
            relativePath = relativePath,
            volumeName = volumeName,
        )
    }
}
