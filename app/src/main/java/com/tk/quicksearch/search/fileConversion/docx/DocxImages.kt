package com.tk.quicksearch.search.fileConversion.docx

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Decodes the document's images when they are drawn, at the size they are shown. */
internal class DocxImages(private val docx: DocxPackage) {
    private var usedArea = 0f
    private var isLayoutDone = false
    private var pixelsPerPoint = MAX_PIXELS_PER_POINT

    /** Repeated images, such as a logo in the header, are stored once when they share a bitmap. */
    private val cache =
        object : LruCache<String, Bitmap>(CACHE_BYTES) {
            override fun sizeOf(
                key: String,
                value: Bitmap,
            ): Int = value.allocationByteCount
        }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** Forgets the images counted so far, as the document is about to be laid out again. */
    fun startLayout() {
        usedArea = 0f
        pixelsPerPoint = MAX_PIXELS_PER_POINT
        isLayoutDone = false
    }

    /** Keeps the scale from here on. Drawing lays out each page's header again, which must not count twice. */
    fun finishLayout() {
        isLayoutDone = true
    }

    /** The PDF writer holds every image until the end, so their total size is limited. */
    fun reserve(
        width: Float,
        height: Float,
    ) {
        if (isLayoutDone) return
        usedArea += width * height
        pixelsPerPoint = sqrt(MAX_TOTAL_PIXELS / usedArea).coerceIn(MIN_PIXELS_PER_POINT, MAX_PIXELS_PER_POINT)
    }

    fun draw(
        canvas: Canvas,
        image: DocxImage,
        bounds: RectF,
        /** Canvas units per point. */
        scale: Float,
    ) {
        val sideways = image.rotation % 180f != 0f && image.rotation % 90f == 0f
        val width = if (sideways) bounds.height() else bounds.width()
        val height = if (sideways) bounds.width() else bounds.height()
        val crop = image.crop ?: listOf(0f, 0f, 0f, 0f)
        val shownX = 1 - crop[0] - crop[2]
        val shownY = 1 - crop[1] - crop[3]
        val bitmap = load(image.part, width / shownX / scale, height / shownY / scale) ?: return
        val source =
            Rect(
                (crop[0] * bitmap.width).roundToInt().coerceAtLeast(0),
                (crop[1] * bitmap.height).roundToInt().coerceAtLeast(0),
                ((1 - crop[2]) * bitmap.width).roundToInt().coerceAtMost(bitmap.width),
                ((1 - crop[3]) * bitmap.height).roundToInt().coerceAtMost(bitmap.height),
            )
        canvas.save()
        canvas.translate(bounds.centerX(), bounds.centerY())
        canvas.rotate(image.rotation)
        canvas.drawBitmap(bitmap, source, RectF(-width / 2, -height / 2, width / 2, height / 2), paint)
        canvas.restore()
    }

    /** Null for a format that Android can't read, such as Windows' own EMF. */
    private fun load(
        part: String,
        width: Float,
        height: Float,
    ): Bitmap? {
        val targetWidth = (width * pixelsPerPoint).roundToInt().coerceAtLeast(1)
        val targetHeight = (height * pixelsPerPoint).roundToInt().coerceAtLeast(1)
        val key = "$part|$targetWidth|$targetHeight"
        cache.get(key)?.let { return it }
        val bytes = docx.bytes(part) ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        var sample = 1
        while (options.outWidth / (sample * 2) >= targetWidth && options.outHeight / (sample * 2) >= targetHeight) sample *= 2
        // A tiny picture of a huge image still has to fit in memory while it is decoded.
        while (options.outWidth.toLong() / sample * (options.outHeight / sample) > MAX_DECODED_PIXELS) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val bitmap =
            if (decoded.width > targetWidth && decoded.height > targetHeight) {
                Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true).also { if (it !== decoded) decoded.recycle() }
            } else {
                decoded
            }
        cache.put(key, bitmap)
        return bitmap
    }

    private companion object {
        /** 170 pixels per inch, sharp enough to print. */
        const val MAX_PIXELS_PER_POINT = 170f / 72f
        const val MIN_PIXELS_PER_POINT = 0.5f
        const val MAX_TOTAL_PIXELS = 36_000_000f
        const val MAX_DECODED_PIXELS = 24_000_000L
        const val CACHE_BYTES = 12 * 1024 * 1024
    }
}
