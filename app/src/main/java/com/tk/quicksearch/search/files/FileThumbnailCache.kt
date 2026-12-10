package com.tk.quicksearch.search.files

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.FileTypeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

// ============================================================================
// Constants
// ============================================================================

internal const val FILE_THUMBNAIL_LOAD_SIZE_PX = 160

internal object FileThumbnailCache {
    private const val MAX_CACHE_SIZE_BYTES = 6 * 1024 * 1024
    private const val BYTES_PER_PIXEL = 4L
    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetchDispatcher = Dispatchers.IO.limitedParallelism(3)
    private val cache =
            object : LinkedHashMap<String, ImageBitmap>(THUMBNAIL_CACHE_MAX_SIZE, 0.75f, true) {
                private var sizeBytes = 0L

                override fun put(key: String, value: ImageBitmap): ImageBitmap? {
                    val previous = super.put(key, value)
                    sizeBytes += value.byteCount() - (previous?.byteCount() ?: 0L)
                    trimToSize()
                    return previous
                }

                override fun remove(key: String): ImageBitmap? =
                    super.remove(key)?.also { sizeBytes -= it.byteCount() }

                override fun clear() {
                    super.clear()
                    sizeBytes = 0L
                }

                override fun removeEldestEntry(
                        eldest: MutableMap.MutableEntry<String, ImageBitmap>
                ) = false

                private fun trimToSize() {
                    val iterator = entries.iterator()
                    while (
                        iterator.hasNext() &&
                            (size > THUMBNAIL_CACHE_MAX_SIZE || sizeBytes > MAX_CACHE_SIZE_BYTES)
                    ) {
                        val entry = iterator.next()
                        sizeBytes -= entry.value.byteCount()
                        iterator.remove()
                    }
                }

                private fun ImageBitmap.byteCount(): Long =
                    width.toLong() * height.toLong() * BYTES_PER_PIXEL
            }
    private val inFlightLoads = mutableMapOf<String, Deferred<ImageBitmap?>>()
    private val failureTimestamps = mutableMapOf<String, Long>()

    @Synchronized fun get(uri: String): ImageBitmap? = cache[uri]

    @Synchronized
    fun put(uri: String, bitmap: ImageBitmap) {
        cache[uri] = bitmap
        failureTimestamps.remove(uri)
    }

    @Synchronized
    fun clear() {
        cache.clear()
        failureTimestamps.clear()
    }

    fun supportsThumbnail(deviceFile: DeviceFile): Boolean {
        if (deviceFile.isDirectory) return false
        val fileType = FileTypeUtils.getFileType(deviceFile)
        if (fileType == FileType.APKS) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (fileType == FileType.PICTURES || fileType == FileType.VIDEOS)
    }

    fun loadThumbnailBitmap(
        context: Context,
        deviceFile: DeviceFile,
        sizePx: Int = FILE_THUMBNAIL_LOAD_SIZE_PX,
    ): ImageBitmap? {
        if (deviceFile.isDirectory) return null
        val fileType = FileTypeUtils.getFileType(deviceFile)
        if (fileType == FileType.APKS) {
            return ApkIconLoader.load(context, deviceFile, sizePx)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            context.contentResolver
                .loadThumbnail(deviceFile.uri, Size(sizePx, sizePx), null)
                .asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    suspend fun prefetchThumbnails(
        context: Context,
        files: List<DeviceFile>,
        sizePx: Int = FILE_THUMBNAIL_LOAD_SIZE_PX,
    ) {
        if (files.isEmpty()) return
        val appContext = context.applicationContext
        coroutineScope {
            for (i in files.indices) {
                ensureActive()
                val file = files[i]
                if (!supportsThumbnail(file)) continue
                val uriString = file.uri.toString()
                if (get(uriString) != null) continue
                launch(prefetchDispatcher) {
                    getOrLoad(uriString) { loadThumbnailBitmap(appContext, file, sizePx) }
                }
            }
        }
    }

    suspend fun getOrLoad(uri: String, loader: suspend () -> ImageBitmap?): ImageBitmap? {
        get(uri)?.let {
            return it
        }

        val deferred =
                synchronized(this) {
                    cache[uri]?.let {
                        return it
                    }

                    inFlightLoads[uri]?.let {
                        return@synchronized it
                    }

                    val now = SystemClock.elapsedRealtime()
                    val lastFailure = failureTimestamps[uri]
                    if (lastFailure != null && now - lastFailure < THUMBNAIL_FAILURE_RETRY_DELAY_MS
                    ) {
                        return@synchronized null
                    }

                    loadScope
                            .async(start = CoroutineStart.LAZY) {
                                var loadedBitmap: ImageBitmap? = null
                                try {
                                    loadedBitmap = loader()
                                } catch (_: Exception) {
                                    loadedBitmap = null
                                } finally {
                                    synchronized(this@FileThumbnailCache) {
                                        inFlightLoads.remove(uri)
                                        if (loadedBitmap != null) {
                                            cache[uri] = loadedBitmap
                                            failureTimestamps.remove(uri)
                                        } else {
                                            failureTimestamps[uri] = SystemClock.elapsedRealtime()
                                        }
                                    }
                                }
                                loadedBitmap
                            }
                            .also { inFlightLoads[uri] = it }
                }
                        ?: return null

        if (!deferred.isActive && !deferred.isCompleted) deferred.start()
        return try {
            deferred.await()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }
}

fun clearFileThumbnailMemoryCache() {
    FileThumbnailCache.clear()
}

private val WORD_EXTENSIONS = setOf("doc", "docx")
private val SHEET_EXTENSIONS = setOf("xls", "xlsx")
private val SLIDES_EXTENSIONS = setOf("ppt", "pptx")
private val TEXT_EXTENSIONS = setOf("txt")
private val EPUB_EXTENSIONS = setOf("epub")
private val ZIP_EXTENSIONS = setOf("zip")

internal data class CustomFileIconSpec(
    val drawableRes: Int,
    val aspectRatio: Float,
)

internal fun customFileIconSpec(deviceFile: DeviceFile): CustomFileIconSpec? {
    if (deviceFile.isDirectory) return null

    val extension = deviceFile.displayName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    if (extension.isBlank()) return null

    return when {
        FileTypeUtils.isPdf(deviceFile) -> CustomFileIconSpec(R.drawable.ic_pdf, 1f)
        extension in WORD_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_doc, 3800f / 4800f)
        extension in SHEET_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_sheet, 47.333332f / 65.083336f)
        extension in SLIDES_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_slides, 421f / 511.605f)
        extension in TEXT_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_txt, 1f)
        extension in EPUB_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_epub, 508.893f / 471.466f)
        extension in ZIP_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_zip, 500f / 511.56f)
        else -> null
    }
}
