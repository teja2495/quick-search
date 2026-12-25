package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.tk.quicksearch.search.fileConversion.docx.DocxImages
import com.tk.quicksearch.search.fileConversion.docx.DocxPackage
import com.tk.quicksearch.search.fileConversion.docx.DocxPages
import com.tk.quicksearch.search.fileConversion.docx.DocxReader
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Writes a Word document as a PDF with its own page size, formatting, tables and images. */
internal object DocxToPdfConverter {
    private const val LAYOUT_SHARE = 0.5f

    suspend fun convert(
        context: Context,
        source: Uri,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        // The parts of a ZIP file can only be read in any order from a real file.
        val copy = File(output.parentFile, "source.docx")
        try {
            context.contentResolver.openInputStream(source)?.use { input -> copy.outputStream().use(input::copyTo) }
                ?: throw IOException("Can't open the document")
            DocxPackage(copy).use { write(it, output, onProgress) }
        } catch (error: StackOverflowError) {
            throw IOException("The document is nested too deeply", error)
        } finally {
            copy.delete()
        }
    }

    private suspend fun write(
        docx: DocxPackage,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        val coroutineContext = currentCoroutineContext()
        val images = DocxImages(docx)
        val layout =
            DocxPages(
                document = DocxReader(docx).read(),
                images = images,
                checkActive = { coroutineContext.ensureActive() },
                onProgress = { onProgress(it * LAYOUT_SHARE) },
            )
        layout.layOut()
        val document = PdfDocument()
        var openPage: PdfDocument.Page? = null
        try {
            layout.pages.forEachIndexed { index, page ->
                coroutineContext.ensureActive()
                val info = PdfDocument.PageInfo.Builder(page.width.roundToInt(), page.height.roundToInt(), index + 1).create()
                val pdfPage = document.startPage(info).also { openPage = it }
                layout.draw(page, pdfPage.canvas)
                document.finishPage(pdfPage)
                openPage = null
                onProgress(LAYOUT_SHARE + (1 - LAYOUT_SHARE) * (index + 1) / layout.pages.size)
            }
            output.outputStream().use(document::writeTo)
        } finally {
            openPage?.let(document::finishPage)
            document.close()
        }
    }
}
