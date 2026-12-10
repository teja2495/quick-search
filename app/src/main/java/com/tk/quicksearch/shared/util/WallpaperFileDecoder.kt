package com.tk.quicksearch.shared.util

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

private const val MAX_WALLPAPER_PIXELS = 4_000_000L

/**
 * Decodes the static system wallpaper file directly at a subsampled size on API 24+, avoiding
 * [WallpaperManager.getDrawable]'s full-resolution decode when a smaller or blurred copy suffices.
 * Returns null for live wallpapers or OEM implementations without a backing file so callers fall
 * back to [WallpaperManager.getDrawable]. Propagates [SecurityException] to preserve permission state.
 */
internal fun decodeSubsampledSystemWallpaperFile(
    wallpaperManager: WallpaperManager,
    divisor: Int,
    maxDimension: Int,
): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
    val pfd = wallpaperManager.getWallpaperFile(WallpaperManager.FLAG_SYSTEM) ?: return null
    return pfd.use { descriptor ->
        val fd = descriptor.fileDescriptor
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFileDescriptor(fd, null, bounds)
        val sourceWidth = bounds.outWidth
        val sourceHeight = bounds.outHeight
        if (sourceWidth <= 0 || sourceHeight <= 0) return@use null

        val scale =
            minOf(
                1f,
                maxDimension.toFloat() / sourceWidth,
                maxDimension.toFloat() / sourceHeight,
                sqrt(MAX_WALLPAPER_PIXELS.toFloat() / (sourceWidth.toFloat() * sourceHeight.toFloat()))
                    .coerceAtMost(1f),
            ) / divisor.coerceAtLeast(1)
        val targetWidth = (sourceWidth * scale).toInt().coerceAtLeast(1)
        val targetHeight = (sourceHeight * scale).toInt().coerceAtLeast(1)

        var sampleSize = 1
        while (sourceWidth / (sampleSize * 2) >= targetWidth && sourceHeight / (sampleSize * 2) >= targetHeight) {
            sampleSize *= 2
        }

        // Only take the file fast-path when subsampling actually reduces decode work, or when the
        // image fits cleanly without needing WallpaperManager's drawable cache.
        runCatching { Os.lseek(fd, 0L, OsConstants.SEEK_SET) }.onFailure { return@use null }
        val decodeOptions =
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        val decoded = BitmapFactory.decodeFileDescriptor(fd, null, decodeOptions) ?: return@use null
        if (decoded.width <= targetWidth && decoded.height <= targetHeight) {
            decoded
        } else {
            val scaled = Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
            if (scaled != decoded) decoded.recycle()
            scaled
        }
    }
}

/**
 * Runs broadcast-receiver or callback registrations on a single background thread so launch-time
 * composition doesn't block on synchronous ActivityManager binder IPCs, while preserving FIFO
 * register-then-unregister ordering.
 */
internal object BackgroundRegistrar {
    private val executor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "QS-BgRegistrar").apply { isDaemon = true }
        }

    fun register(
        register: () -> Boolean,
        unregister: () -> Unit,
    ): () -> Unit {
        val disposed = AtomicBoolean(false)
        val registered = AtomicBoolean(false)
        executor.execute {
            if (!disposed.get()) registered.set(runCatching(register).getOrDefault(false))
        }
        return {
            disposed.set(true)
            executor.execute {
                if (registered.getAndSet(false)) runCatching(unregister)
            }
        }
    }
}

/**
 * Converts a Drawable to a Bitmap.
 * Uses the drawable's intrinsic dimensions if available, otherwise falls back to standard HD resolution.
 */
internal fun Drawable.toBoundedWallpaperBitmap(
    divisor: Int = 1,
    maxDimension: Int = 2048,
): Bitmap? =
    runCatching {
        val sourceWidth = intrinsicWidth.takeIf { it > 0 } ?: 1920
        val sourceHeight = intrinsicHeight.takeIf { it > 0 } ?: 1080
        val scale =
            minOf(
                1f,
                maxDimension.toFloat() / sourceWidth,
                maxDimension.toFloat() / sourceHeight,
                sqrt(MAX_WALLPAPER_PIXELS.toFloat() / (sourceWidth.toFloat() * sourceHeight.toFloat()))
                    .coerceAtMost(1f),
            ) / divisor.coerceAtLeast(1)
        val width = (sourceWidth * scale).toInt().coerceAtLeast(1)
        val height = (sourceHeight * scale).toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, width, height)
        draw(canvas)
        bitmap
    }.onFailure {
        Log.w("WallpaperUtils", "Failed to rasterize wallpaper drawable", it)
    }.getOrNull()
