package com.tk.quicksearch.search.fileConversion

import java.io.Closeable
import java.io.OutputStream
import java.util.Locale

/**
 * Writes a PDF whose pages are JPEGs, embedded as they are. Android's PdfDocument stores bitmaps
 * uncompressed-then-deflated instead, which turns a phone photo into a PDF of tens of megabytes.
 * [close] finishes the file, and closes [output].
 */
internal class JpegPdfWriter(
    private val output: OutputStream,
) : Closeable {
    private var position = 0L

    /** Where each object starts, by its number. The first two are written last, once the pages are known. */
    private val offsets = arrayListOf(0L, 0L)
    private val pageNumbers = ArrayList<Int>()

    init {
        emit("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
    }

    /** [pageWidth] and [pageHeight] are in points, 72 per inch. */
    fun addPage(
        jpeg: ByteArray,
        widthPx: Int,
        heightPx: Int,
        pageWidth: Float,
        pageHeight: Float,
    ) {
        val width = String.format(Locale.ROOT, "%.2f", pageWidth.coerceAtLeast(1f))
        val height = String.format(Locale.ROOT, "%.2f", pageHeight.coerceAtLeast(1f))
        val content = "q $width 0 0 $height 0 0 cm /Im0 Do Q"

        val image = beginNewObject()
        emit(
            "<< /Type /XObject /Subtype /Image /Width $widthPx /Height $heightPx /ColorSpace /DeviceRGB " +
                "/BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n",
        )
        emit(jpeg)
        emit("\nendstream\nendobj\n")
        val contents = beginNewObject()
        emit("<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n")
        pageNumbers += beginNewObject()
        emit(
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $width $height] " +
                "/Resources << /XObject << /Im0 $image 0 R >> >> /Contents $contents 0 R >>\nendobj\n",
        )
    }

    override fun close() {
        output.use {
            beginObject(1)
            emit("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            beginObject(2)
            val pages = pageNumbers.joinToString(" ") { "$it 0 R" }
            emit("<< /Type /Pages /Kids [$pages] /Count ${pageNumbers.size} >>\nendobj\n")

            val xref = position
            emit("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
            offsets.forEach { emit(String.format(Locale.ROOT, "%010d 00000 n \n", it)) }
            emit("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        }
    }

    private fun beginNewObject(): Int {
        offsets += 0L
        return offsets.size.also(::beginObject)
    }

    private fun beginObject(number: Int) {
        offsets[number - 1] = position
        emit("$number 0 obj\n")
    }

    private fun emit(text: String) = emit(text.toByteArray(Charsets.ISO_8859_1))

    private fun emit(bytes: ByteArray) {
        output.write(bytes)
        position += bytes.size
    }

    companion object {
        /** The long side of an A4 page, in points. */
        private const val PAGE_LONG_SIDE = 842f

        /** Writes a PDF of one image, about the size of an A4 page. */
        fun write(
            jpeg: ByteArray,
            widthPx: Int,
            heightPx: Int,
            output: OutputStream,
        ) {
            val scale = PAGE_LONG_SIDE / maxOf(widthPx, heightPx)
            JpegPdfWriter(output).use { it.addPage(jpeg, widthPx, heightPx, widthPx * scale, heightPx * scale) }
        }
    }
}
