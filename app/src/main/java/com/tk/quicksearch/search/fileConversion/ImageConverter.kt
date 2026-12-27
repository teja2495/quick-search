package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Converts images with the platform decoders and encoders. Animated images use their first frame. */
internal object ImageConverter {
    private const val LOSSY_QUALITY = 90

    /** Larger images are scaled down to this, as decoding one takes 4 bytes per pixel. */
    private const val MAX_PIXELS = 50_000_000L

    suspend fun convert(
        context: Context,
        source: Uri,
        format: ConversionFormat,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        val bitmap = decode(context, source)
        try {
            currentCoroutineContext().ensureActive()
            onProgress(0.5f)
            if (format == ConversionFormat.PDF) {
                val jpeg = ByteArrayOutputStream().also { write(bitmap, ConversionFormat.JPG, it) }.toByteArray()
                output.outputStream().buffered().use { JpegPdfWriter.write(jpeg, bitmap.width, bitmap.height, it) }
            } else {
                write(bitmap, format, output)
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun write(
        bitmap: Bitmap,
        format: ConversionFormat,
        output: File,
    ) {
        if (format == ConversionFormat.HEIC || format == ConversionFormat.AVIF) {
            // The encoders ignore transparency, which would show whatever color is behind it.
            val opaque = if (bitmap.hasAlpha()) bitmap.onWhite() else bitmap
            try {
                HeifEncoding.write(opaque, format, output, LOSSY_QUALITY)
            } finally {
                if (opaque !== bitmap) opaque.recycle()
            }
        } else {
            output.outputStream().buffered().use { write(bitmap, format, it) }
        }
    }

    fun write(
        bitmap: Bitmap,
        format: ConversionFormat,
        output: java.io.OutputStream,
        quality: Int = LOSSY_QUALITY,
    ) {
        // JPEG has no transparency, and would turn it black.
        val opaque = if (format == ConversionFormat.JPG && bitmap.hasAlpha()) bitmap.onWhite() else bitmap
        try {
            if (!opaque.compress(compressFormat(format), quality, output)) throw IOException("Encoding failed")
        } finally {
            if (opaque !== bitmap) opaque.recycle()
        }
    }

    private fun compressFormat(format: ConversionFormat): Bitmap.CompressFormat =
        when (format) {
            ConversionFormat.JPG -> Bitmap.CompressFormat.JPEG
            ConversionFormat.PNG -> Bitmap.CompressFormat.PNG
            ConversionFormat.WEBP ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            else -> throw IllegalArgumentException("Not an image format: $format")
        }

    private fun Bitmap.onWhite(): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { flattened ->
            Canvas(flattened).apply {
                drawColor(Color.WHITE)
                drawBitmap(this@onWhite, 0f, 0f, null)
            }
        }

    /** Scaled down to fit [maxSide]. [stillOnly] refuses animated images, where Android can tell. */
    fun decode(
        context: Context,
        source: Uri,
        maxSide: Int = Int.MAX_VALUE,
        stillOnly: Boolean = false,
    ): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(context.contentResolver, source),
            ) { decoder, info, _ ->
                if (stillOnly && info.isAnimated) throw IOException("The image is animated")
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // Other apps and the PDF writer assume sRGB.
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                val pixels = info.size.width.toLong() * info.size.height
                val scale =
                    minOf(
                        sqrt(MAX_PIXELS.toDouble() / pixels),
                        maxSide.toDouble() / maxOf(info.size.width, info.size.height),
                    )
                if (scale < 1) {
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        }
        val bitmap = decodeLegacy(context, source)
        return bitmap.scaledDownTo(maxSide).also { if (it !== bitmap) bitmap.recycle() }
    }

    private fun decodeLegacy(
        context: Context,
        source: Uri,
    ): Bitmap {
        fun open() = context.contentResolver.openInputStream(source) ?: throw IOException("Can't read the image")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (bounds.outWidth.toLong() * bounds.outHeight / (options.inSampleSize * options.inSampleSize) > MAX_PIXELS) {
            options.inSampleSize *= 2
        }
        val bitmap =
            open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("Can't decode the image")
        val orientation =
            runCatching {
                open().use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = orientationMatrix(orientation) ?: return bitmap
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun orientationMatrix(orientation: Int): Matrix? =
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { setScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { setRotate(180f) }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply { setScale(1f, -1f) }
            ExifInterface.ORIENTATION_TRANSPOSE -> Matrix().apply { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { setRotate(90f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> Matrix().apply { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { setRotate(270f) }
            else -> null
        }
}
