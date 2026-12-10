package com.tk.quicksearch.widgetsPanel

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.util.AtomicFile
import android.util.LruCache
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.scale
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Last rendered panel widget previews, stored in RAM (bounded) and the app's evictable cache. */
internal object WidgetPanelSnapshots {
    private const val MAX_SNAPSHOT_EDGE_PX = 768
    private const val INITIAL_CAPTURE_DELAY_MS = 900L
    private const val SNAPSHOT_INTERVAL_MS = 10_000L
    private const val CAPTURE_STAGGER_MS = 180L
    private const val SCROLL_DEFER_DELAY_MS = 350L
    private const val WEBP_QUALITY = 85
    private const val MEMORY_CACHE_MAX_BYTES = 16 * 1024 * 1024

    // Writes are serialized off-main; reads run in parallel on Dispatchers.IO because AtomicFile
    // swaps via atomic rename so concurrent reads never see partial writes.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val writeDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val writes = CoroutineScope(SupervisorJob() + writeDispatcher)
    private val captures = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Main-thread only: spaces GPU readbacks across widgets so a newly settled page never runs
    // several GraphicsLayer.toImageBitmap() readbacks on the same frame.
    private var nextGlobalCaptureAt = 0L

    private val memoryCache =
        object : LruCache<String, ImageBitmap>(MEMORY_CACHE_MAX_BYTES) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                (value.width * value.height * 4).coerceAtLeast(1)
        }

    private fun cacheKey(id: Int, provider: ComponentName): String =
        "$id:${provider.flattenToShortString()}"

    fun getCached(id: Int, provider: ComponentName): ImageBitmap? =
        memoryCache.get(cacheKey(id, provider))

    fun clearMemoryCache() {
        memoryCache.evictAll()
    }

    suspend fun read(context: Context, id: Int, provider: ComponentName): ImageBitmap? {
        val key = cacheKey(id, provider)
        memoryCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            decodeFromDisk(context, id, provider, maxWidthPx = 0, maxHeightPx = 0)
                ?.asImageBitmap()
                ?.also { memoryCache.put(key, it) }
        }
    }

    suspend fun readThumbnail(
        context: Context,
        id: Int,
        provider: ComponentName,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): ImageBitmap? {
        memoryCache.get(cacheKey(id, provider))?.let { cached ->
            return if (cached.width <= maxWidthPx && cached.height <= maxHeightPx) {
                cached
            } else {
                withContext(Dispatchers.Default) {
                    scaleDownPreservingSource(cached.asAndroidBitmap(), maxWidthPx, maxHeightPx)
                }
            }
        }
        return withContext(Dispatchers.IO) {
            decodeFromDisk(context, id, provider, maxWidthPx = maxWidthPx, maxHeightPx = maxHeightPx)
                ?.let { fitThumbnail(it, maxWidthPx, maxHeightPx) }
        }
    }

    fun remove(context: Context, id: Int) {
        val prefix = "$id:"
        synchronized(memoryCache) {
            memoryCache.snapshot().keys
                .filter { it.startsWith(prefix) }
                .forEach { memoryCache.remove(it) }
        }
        writes.launch { widgetDirectory(context, id).deleteRecursively() }
    }

    private fun widgetDirectory(context: Context, id: Int): File =
        File(context.cacheDir, "widget-panel/$id")

    private fun webpSnapshotFile(context: Context, id: Int, provider: ComponentName): AtomicFile =
        AtomicFile(File(widgetDirectory(context, id), "${provider.flattenToString().hashCode()}-v3.webp"))

    private fun legacyPngSnapshotFile(
        context: Context,
        id: Int,
        provider: ComponentName,
        suffix: String = "-v2",
    ): AtomicFile =
        AtomicFile(File(widgetDirectory(context, id), "${provider.flattenToString().hashCode()}$suffix.png"))

    private fun decodeFromDisk(
        context: Context,
        id: Int,
        provider: ComponentName,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): Bitmap? {
        val candidate =
            webpSnapshotFile(context, id, provider).takeIf { it.baseFile.exists() }
                ?: legacyPngSnapshotFile(context, id, provider).takeIf { it.baseFile.exists() }
                ?: return null
        return runCatching {
            val sampleSize =
                if (maxWidthPx > 0 && maxHeightPx > 0) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    candidate.openRead().use { BitmapFactory.decodeStream(it, null, bounds) }
                    calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxWidthPx, maxHeightPx)
                } else {
                    1
                }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            candidate.openRead().use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull()
    }

    private fun calculateInSampleSize(
        sourceWidth: Int,
        sourceHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
    ): Int {
        if (sourceWidth <= 0 || sourceHeight <= 0 || reqWidth <= 0 || reqHeight <= 0) return 1
        var inSampleSize = 1
        while (
            (sourceWidth / (inSampleSize * 2)) >= reqWidth &&
            (sourceHeight / (inSampleSize * 2)) >= reqHeight
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDownPreservingSource(
        bitmap: Bitmap,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): ImageBitmap {
        val scale = minOf(1f, maxWidthPx / bitmap.width.toFloat(), maxHeightPx / bitmap.height.toFloat())
        if (scale >= 1f) return bitmap.asImageBitmap()
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return bitmap.scale(width, height).asImageBitmap()
    }

    private fun save(context: Context, id: Int, provider: ComponentName, bitmap: Bitmap) {
        memoryCache.put(cacheKey(id, provider), bitmap.asImageBitmap())
        writes.launch {
            try {
                val file = webpSnapshotFile(context, id, provider)
                val stream = file.startWrite()
                try {
                    val format =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            @Suppress("DEPRECATION")
                            Bitmap.CompressFormat.WEBP
                        }
                    if (bitmap.compress(format, WEBP_QUALITY, stream)) {
                        file.finishWrite(stream)
                        legacyPngSnapshotFile(context, id, provider, suffix = "-v2").delete()
                        legacyPngSnapshotFile(context, id, provider, suffix = "").delete()
                    } else {
                        file.failWrite(stream)
                    }
                } catch (_: Exception) {
                    file.failWrite(stream)
                }
            } catch (_: IOException) {
                // Cache eviction or a full disk must not affect the live widget.
            }
        }
    }

    /** The view is drawn on main; compression and writes run off main. */
    class Capture(
        private val host: View,
        private val hasContent: () -> Boolean,
        private val isScrollInProgress: () -> Boolean,
        id: Int,
        provider: ComponentName,
        private val graphicsContext: GraphicsContext,
    ) {
        private val context = host.context.applicationContext
        private var nextCaptureAt = SystemClock.uptimeMillis() + INITIAL_CAPTURE_DELAY_MS
        private var scheduled = false
        private var captureJob: Job? = null
        private val capture: Runnable =
            object : Runnable {
                override fun run() {
                    scheduled = false
                    if (!host.isAttachedToWindow || !hasContent() || host.width <= 0 || host.height <= 0) {
                        return
                    }
                    if (isScrollInProgress()) {
                        // Wait until the panel settles so a GPU readback never lands mid-scroll.
                        scheduled = host.postDelayed(this, SCROLL_DEFER_DELAY_MS)
                        return
                    }
                    val now = SystemClock.uptimeMillis()
                    if (now < nextGlobalCaptureAt) {
                        scheduled = host.postDelayed(this, nextGlobalCaptureAt - now)
                        return
                    }
                    nextGlobalCaptureAt = now + CAPTURE_STAGGER_MS
                    captureJob = captures.launch {
                        if (!host.isAttachedToWindow || !hasContent() || host.width <= 0 || host.height <= 0) {
                            return@launch
                        }
                        nextCaptureAt = SystemClock.uptimeMillis() + SNAPSHOT_INTERVAL_MS
                        val bitmap = render() ?: return@launch
                        save(context, id, provider, bitmap)
                    }
                }
            }

        private suspend fun render(): Bitmap? {
            val scale = minOf(1f, MAX_SNAPSHOT_EDGE_PX.toFloat() / maxOf(host.width, host.height))
            val size = IntSize(
                (host.width * scale).roundToInt().coerceAtLeast(1),
                (host.height * scale).roundToInt().coerceAtLeast(1),
            )
            val layoutDirection =
                if (host.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
            val layer = graphicsContext.createGraphicsLayer()
            return try {
                // Draw from the host into a hardware layer so the provider's child views
                // keep their outline clips and transforms in the cached preview.
                layer.record(Density(host.resources.displayMetrics.density), layoutDirection, size) {
                    scale(scale, scale, pivot = Offset.Zero) {
                        drawIntoCanvas { host.draw(it.nativeCanvas) }
                    }
                }
                layer.toImageBitmap().asAndroidBitmap()
            } catch (error: CancellationException) {
                throw error
            } catch (_: RuntimeException) {
                null
            } finally {
                graphicsContext.releaseGraphicsLayer(layer)
            }
        }

        fun onDraw() {
            if (scheduled || captureJob?.isActive == true) return
            val now = SystemClock.uptimeMillis()
            val targetAt = maxOf(nextCaptureAt, nextGlobalCaptureAt)
            scheduled = host.postDelayed(capture, (targetAt - now).coerceAtLeast(0L))
        }

        fun cancel() {
            host.removeCallbacks(capture)
            scheduled = false
            captureJob?.cancel()
            captureJob = null
        }
    }
}
