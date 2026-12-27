package com.tk.quicksearch.search.fileConversion

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionWritersTest {
    @Test
    fun `pdf cross-reference table points at each object`() {
        val output = ByteArrayOutputStream()
        // Bytes above 127 would shift the offsets if they were counted as characters.
        JpegPdfWriter.write(ByteArray(300) { it.toByte() }, 4000, 3000, output)
        val pdf = String(output.toByteArray(), Charsets.ISO_8859_1)

        val xref = pdf.substringAfter("startxref\n").substringBefore("\n").toInt()
        assertTrue(pdf.startsWith("xref\n0 6\n", xref))
        val offsets = Regex("(\\d{10}) 00000 n ").findAll(pdf).map { it.groupValues[1].toInt() }.toList()
        assertEquals(5, offsets.size)
        offsets.forEachIndexed { index, offset -> assertTrue(pdf.startsWith("${index + 1} 0 obj\n", offset)) }
        assertTrue(pdf.contains("/MediaBox [0 0 842.00 631.50]"))
        assertTrue(pdf.contains("/Length 300 "))
    }

    @Test
    fun `pdf lists every page`() {
        val output = ByteArrayOutputStream()
        JpegPdfWriter(output).use { writer ->
            repeat(3) { writer.addPage(ByteArray(200) { it.toByte() }, 100, 200, 300f, 600f + it) }
        }
        val pdf = String(output.toByteArray(), Charsets.ISO_8859_1)

        val offsets = Regex("(\\d{10}) 00000 n ").findAll(pdf).map { it.groupValues[1].toInt() }.toList()
        assertEquals(11, offsets.size)
        offsets.forEachIndexed { index, offset -> assertTrue(pdf.startsWith("${index + 1} 0 obj\n", offset)) }
        val pages = Regex("/Kids \\[(.*)] /Count 3 ").find(pdf)!!.groupValues[1].removeSuffix(" 0 R").split(" 0 R ")
        val heights = pages.map { pdf.substring(offsets[it.toInt() - 1]).substringAfter("/MediaBox [0 0 300.00 ").substringBefore("]") }
        assertEquals(listOf("600.00", "601.00", "602.00"), heights)
    }

    @Test
    fun `numbers a name that is taken`() {
        val taken = setOf("photo.pdf", "photo (1).pdf")
        assertEquals(
            "photo (2).pdf",
            ConversionDownloads.uniqueName { suffix -> "photo$suffix.pdf".takeUnless { it in taken } },
        )
    }
}
