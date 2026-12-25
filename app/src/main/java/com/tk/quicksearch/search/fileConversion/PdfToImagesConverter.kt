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
    /** Pages are measured in points (72 per inch). */
    private const val SCALE = 200f / 72f
    private const val MAX_SIDE_PX = 4_096

    /** Writes the pages into [outputDirectory] in order, and returns them. */
    suspend fun convert(
        context: Context,
        source: Uri,
        format: ConversionFormat,
        outputDirectory: File,
        onProgress: (Float) -> Unit,
    ): List<File> {
        val descriptor = context.contentResolver.openFileDescriptor(source, "r") ?: throw IOException("Can't read the PDF")
        // PdfRenderer closes the descriptor itself, unless its constructor throws.
        val renderer =
            try {
                PdfRenderer(descriptor)
            } catch (exception: Exception) {
                descriptor.close()
                throw exception
            }
        return renderer.use {
            (0 until renderer.pageCount).map { index ->
                currentCoroutineContext().ensureActive()
                val file = File(outputDirectory, "$index.${format.extension}")
                val bitmap = renderer.openPage(index).use(::render)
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

    private fun render(page: PdfRenderer.Page): Bitmap {
        val scale = minOf(SCALE, MAX_SIDE_PX.toFloat() / maxOf(page.width, page.height, 1))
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
