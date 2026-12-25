package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Rebuilds a PDF from pictures of its pages, the only way Android can make one smaller. It helps with
 * scans and photos; text can no longer be selected, and pages of plain text usually get larger.
 */
internal object PdfReducer {
    /** Drawing every page of a long PDF to work out its size would take too long. */
    private const val MAX_SAMPLED_PAGES = 5

    suspend fun options(
        context: Context,
        source: Uri,
    ): List<SizeReduction> =
        PdfToImagesConverter.open(context, source).use { renderer ->
            val pages = sampledPages(renderer.pageCount)
            if (pages.isEmpty()) return emptyList()
            val sampledBytes = LongArray(PictureSize.entries.size)
            pages.forEach { index ->
                PictureSize.entries.forEach { size ->
                    currentCoroutineContext().ensureActive()
                    renderer.openPage(index).use { sampledBytes[size.ordinal] += encode(it, size).jpeg.size }
                }
            }
            PictureSize.entries.map {
                SizeReduction.Pdf(it, sampledBytes[it.ordinal] * renderer.pageCount / pages.size)
            }
        }

    suspend fun reduce(
        context: Context,
        source: Uri,
        reduction: SizeReduction.Pdf,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        PdfToImagesConverter.open(context, source).use { renderer ->
            JpegPdfWriter(output.outputStream().buffered()).use { writer ->
                repeat(renderer.pageCount) { index ->
                    currentCoroutineContext().ensureActive()
                    renderer.openPage(index).use { page ->
                        val picture = encode(page, reduction.size)
                        writer.addPage(
                            picture.jpeg,
                            picture.width,
                            picture.height,
                            page.width.toFloat(),
                            page.height.toFloat(),
                        )
                    }
                    onProgress((index + 1f) / renderer.pageCount)
                }
            }
        }
    }

    /** Spread evenly, as a cover is rarely like the pages after it. */
    internal fun sampledPages(pageCount: Int): List<Int> {
        val count = minOf(pageCount, MAX_SAMPLED_PAGES)
        return List(count) { ((it + 0.5) * pageCount / count).toInt() }
    }

    private class PagePicture(
        val jpeg: ByteArray,
        val width: Int,
        val height: Int,
    )

    private fun encode(
        page: PdfRenderer.Page,
        size: PictureSize,
    ): PagePicture {
        val bitmap: Bitmap = PdfToImagesConverter.render(page, size.pageDpi)
        try {
            val jpeg = ByteArrayOutputStream()
            ImageConverter.write(bitmap, ConversionFormat.JPG, jpeg, size.pageQuality)
            return PagePicture(jpeg.toByteArray(), bitmap.width, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }
}
