package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import java.io.File
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Renders each page of a PDF to its own image. */
internal object PdfToImagesConverter {
    private const val DPI = 200

    /** Pages are measured in points. */
    private const val POINTS_PER_INCH = 72f
    private const val MAX_SIDE_PX = 4_096

    /** Fails for a PDF that needs a password. */
    fun open(
        context: Context,
        source: Uri,
    ): PdfRenderer {
        val descriptor = context.contentResolver.openFileDescriptor(source, "r") ?: throw IOException("Can't read the PDF")
        // PdfRenderer closes the descriptor itself, unless its constructor throws.
        return try {
            PdfRenderer(descriptor)
        } catch (exception: Exception) {
            descriptor.close()
            throw exception
        }
    }

    /** Writes the pages into [outputDirectory] in order, and returns them. */
    suspend fun convert(
        context: Context,
        source: Uri,
        format: ConversionFormat,
        outputDirectory: File,
        onProgress: (Float) -> Unit,
    ): List<File> {
        val renderer = open(context, source)
        return renderer.use {
            (0 until renderer.pageCount).map { index ->
                currentCoroutineContext().ensureActive()
                val file = File(outputDirectory, "$index.${format.extension}")
                val bitmap = renderer.openPage(index).use { render(it, DPI) }
                try {
                    file.outputStream().buffered().use { ImageConverter.write(bitmap, format, it) }
                } finally {
                    bitmap.recycle()
                }
                onProgress((index + 1f) / renderer.pageCount)
                file
            }
        }
    }

    fun render(
        page: PdfRenderer.Page,
        dpi: Int,
    ): Bitmap {
        val scale = minOf(dpi / POINTS_PER_INCH, MAX_SIDE_PX.toFloat() / maxOf(page.width, page.height, 1))
        val bitmap =
            Bitmap.createBitmap(
                (page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
        // Pages have no background of their own; white is the paper.
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        return bitmap
    }
}
