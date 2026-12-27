package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.utils.FileUtils
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Scales images down and saves them as JPEG, or as WebP if they are WebP already or have transparency. */
internal object ImageReducer {
    /** Makes each size in memory, so the sizes offered are the ones saved. */
    suspend fun options(
        context: Context,
        file: DeviceFile,
    ): List<SizeReduction> {
        val bitmap = decode(context, file.uri)
        try {
            val isWebp = FileUtils.getFileExtension(file.displayName) == "webp" || file.mimeType == "image/webp"
            val format = if (isWebp || bitmap.hasTransparentPixels()) ConversionFormat.WEBP else ConversionFormat.JPG
            return PictureSize.entries.map { size ->
                currentCoroutineContext().ensureActive()
                SizeReduction.Image(size, format, encode(bitmap, size, format).size.toLong())
            }
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun reduce(
        context: Context,
        source: Uri,
        reduction: SizeReduction.Image,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        val bitmap = decode(context, source)
        try {
            currentCoroutineContext().ensureActive()
            onProgress(0.5f)
            output.writeBytes(encode(bitmap, reduction.size, reduction.format))
        } finally {
            bitmap.recycle()
        }
    }

    private fun decode(
        context: Context,
        source: Uri,
    ) = ImageConverter.decode(context, source, maxSide = PictureSize.LARGE.imageSide, stillOnly = true)

    private fun encode(
        bitmap: Bitmap,
        size: PictureSize,
        format: ConversionFormat,
    ): ByteArray {
        val scaled = bitmap.scaledDownTo(size.imageSide)
        try {
            return ByteArrayOutputStream()
                .also { ImageConverter.write(scaled, format, it, size.imageQuality) }
                .toByteArray()
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    /** Screenshots have an alpha channel but nothing transparent in it, so the pixels are checked. */
    private fun Bitmap.hasTransparentPixels(): Boolean {
        if (!hasAlpha()) return false
        val row = IntArray(width)
        return (0 until height).any { y ->
            getPixels(row, 0, width, 0, y, width, 1)
            row.any { it ushr 24 != 0xFF }
        }
    }
}

/** The same bitmap when its longest side already fits [maxSide]. */
internal fun Bitmap.scaledDownTo(maxSide: Int): Bitmap {
    val scale = maxSide.toFloat() / maxOf(width, height)
    if (scale >= 1f) return this
    return Bitmap.createScaledBitmap(
        this,
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1),
        true,
    )
}
