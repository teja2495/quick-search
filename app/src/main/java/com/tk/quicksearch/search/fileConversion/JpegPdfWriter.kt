package com.tk.quicksearch.search.fileConversion

import java.io.OutputStream
import java.util.Locale

/**
 * Writes a one-page PDF that embeds a JPEG as it is. Android's PdfDocument stores bitmaps
 * uncompressed-then-deflated instead, which turns a phone photo into a PDF of tens of megabytes.
 */
internal object JpegPdfWriter {
    /** The long side of an A4 page, in points. */
    private const val PAGE_LONG_SIDE = 842f

    fun write(
        jpeg: ByteArray,
        widthPx: Int,
        heightPx: Int,
        output: OutputStream,
    ) {
        val scale = PAGE_LONG_SIDE / maxOf(widthPx, heightPx)
        val width = String.format(Locale.ROOT, "%.2f", (widthPx * scale).coerceAtLeast(1f))
        val height = String.format(Locale.ROOT, "%.2f", (heightPx * scale).coerceAtLeast(1f))
        val content = "q $width 0 0 $height 0 0 cm /Im0 Do Q"

        var position = 0
        val offsets = ArrayList<Int>()

        fun emit(bytes: ByteArray) {
            output.write(bytes)
            position += bytes.size
        }

        fun emit(text: String) = emit(text.toByteArray(Charsets.ISO_8859_1))

        fun beginObject() {
            offsets += position
            emit("${offsets.size} 0 obj\n")
        }

        emit("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
        beginObject()
        emit("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        beginObject()
        emit("<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        beginObject()
        emit(
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $width $height] " +
                "/Resources << /XObject << /Im0 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
        )
        beginObject()
        emit(
            "<< /Type /XObject /Subtype /Image /Width $widthPx /Height $heightPx /ColorSpace /DeviceRGB " +
                "/BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n",
        )
        emit(jpeg)
        emit("\nendstream\nendobj\n")
        beginObject()
        emit("<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n")

        val xref = position
        emit("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { emit(String.format(Locale.ROOT, "%010d 00000 n \n", it)) }
        emit("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
    }
}
