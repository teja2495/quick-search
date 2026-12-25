package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Scales down the photos inside Word, PowerPoint and Excel files, which are ZIP files of XML and
 * pictures. Everything else is copied as it is, so the text and layout don't change.
 */
internal object DocumentReducer {
    private val picturePath = Regex("""(word|ppt|xl)/media/[^/]+\.(jpe?g|png)""", RegexOption.IGNORE_CASE)

    /** A PNG has more bytes per pixel once scaled down, as its flat areas turn into gradients. */
    private const val PNG_SCALING_COST = 1.3

    fun isPicture(entryName: String): Boolean = picturePath.matches(entryName)

    suspend fun options(
        context: Context,
        source: Uri,
        format: ConversionFormat,
    ): List<SizeReduction> {
        val copy = File.createTempFile("file_size_options", null, context.cacheDir)
        try {
            copy(context, source, copy)
            ZipFile(copy).use { zip ->
                val entries = zip.entries().toList()
                // Changing a signed document breaks its signature.
                if (entries.any { it.name.startsWith("_xmlsignatures/") }) return emptyList()
                val savedBytes = LongArray(PictureSize.entries.size)
                entries.filter { isPicture(it.name) }.forEach { entry ->
                    val picture = zip.getInputStream(entry).use { it.readBytes() }
                    PictureSize.entries.forEach { size ->
                        currentCoroutineContext().ensureActive()
                        savedBytes[size.ordinal] +=
                            (picture.size - reducedSize(entry.name, picture, size)).coerceAtLeast(0L)
                    }
                }
                return PictureSize.entries
                    .filter { savedBytes[it.ordinal] > 0 }
                    .map { SizeReduction.Document(it, format, copy.length() - savedBytes[it.ordinal]) }
            }
        } finally {
            copy.delete()
        }
    }

    suspend fun reduce(
        context: Context,
        source: Uri,
        reduction: SizeReduction.Document,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        // The parts of a ZIP file can only be read reliably from a real file.
        val copy = File(output.parentFile, "source")
        try {
            copy(context, source, copy)
            ZipFile(copy).use { zip ->
                val entries = zip.entries().toList()
                ZipOutputStream(output.outputStream().buffered()).use { target ->
                    entries.forEachIndexed { index, entry ->
                        currentCoroutineContext().ensureActive()
                        target.putNextEntry(ZipEntry(entry.name))
                        if (isPicture(entry.name)) {
                            val picture = zip.getInputStream(entry).use { it.readBytes() }
                            target.write(reducedPicture(entry.name, picture, reduction.size) ?: picture)
                        } else {
                            zip.getInputStream(entry).use { it.copyTo(target) }
                        }
                        target.closeEntry()
                        onProgress((index + 1f) / entries.size)
                    }
                }
            }
        } finally {
            copy.delete()
        }
    }

    private fun copy(
        context: Context,
        source: Uri,
        target: File,
    ) {
        context.contentResolver.openInputStream(source)?.use { input -> target.outputStream().use(input::copyTo) }
            ?: throw IOException("Can't open the document")
    }

    /** PNGs are only estimated, as making three of each picture is slow. */
    private fun reducedSize(
        name: String,
        picture: ByteArray,
        size: PictureSize,
    ): Long {
        if (!name.isPng()) return (reducedPicture(name, picture, size)?.size ?: picture.size).toLong()
        val longSide = bounds(picture).let { maxOf(it.outWidth, it.outHeight) }
        if (longSide <= size.documentSide) return picture.size.toLong()
        val scale = size.documentSide.toDouble() / longSide
        return minOf(picture.size.toLong(), (picture.size * scale * scale * PNG_SCALING_COST).toLong())
    }

    /** Null when the picture has to stay as it is, or wouldn't get smaller. The type never changes. */
    private fun reducedPicture(
        name: String,
        picture: ByteArray,
        size: PictureSize,
    ): ByteArray? {
        val bounds = bounds(picture)
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (longSide <= 0) return null
        val isPng = name.isPng()
        // A PNG is lossless, so only fewer pixels make it smaller.
        if (isPng && longSide <= size.documentSide) return null
        // Re-encoding drops the orientation, which would turn the picture.
        if (!isPng && isRotated(picture)) return null
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (longSide / (options.inSampleSize * 2) >= size.documentSide) options.inSampleSize *= 2
        val bitmap = BitmapFactory.decodeByteArray(picture, 0, picture.size, options) ?: return null
        try {
            val scaled = bitmap.scaledDownTo(size.documentSide)
            try {
                val output = ByteArrayOutputStream()
                val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                if (!scaled.compress(format, size.documentQuality, output)) return null
                return output.toByteArray().takeIf { it.size < picture.size }
            } finally {
                if (scaled !== bitmap) scaled.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun String.isPng() = endsWith(".png", ignoreCase = true)

    private fun bounds(picture: ByteArray) =
        BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(picture, 0, picture.size, this)
        }

    private fun isRotated(picture: ByteArray): Boolean {
        val orientation =
            runCatching {
                ExifInterface(picture.inputStream())
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        return orientation != ExifInterface.ORIENTATION_NORMAL && orientation != ExifInterface.ORIENTATION_UNDEFINED
    }
}
