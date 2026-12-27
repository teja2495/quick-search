package com.tk.quicksearch.search.fileConversion

import org.junit.Assert.assertEquals
import org.junit.Test

class FileConversionPolicyTest {
    private fun targets(
        name: String,
        mimeType: String? = null,
        sdk: Int = 36,
    ) = FileConversionPolicy.targets(name, mimeType, sdk).map { it.label }

    @Test
    fun `offers every format but the current one`() {
        assertEquals(listOf("PDF", "PNG", "HEIC", "AVIF"), targets("photo.JPEG"))
        assertEquals(listOf("PDF", "JPG", "HEIC", "AVIF"), targets("photo.png"))
        assertEquals(listOf("JPG", "PNG", "HEIC", "AVIF"), targets("report.pdf"))
        listOf("photo.heic", "photo.heif", "photo.avif").forEach {
            assertEquals(it, listOf("PDF", "JPG", "PNG"), targets(it))
        }
        listOf("letter.docx", "table.csv", "notes.md").forEach { assertEquals(it, listOf("PDF"), targets(it)) }
    }

    @Test
    fun `leaves out files that can only be reduced in size`() {
        listOf("a.webp", "a.bmp", "a.mp4", "a.mov", "a.mp3", "a.wav").forEach {
            assertEquals(it, emptyList<String>(), targets(it))
        }
    }

    @Test
    fun `leaves out files it can't read`() {
        assertEquals(emptyList<String>(), targets("app.apk", "application/vnd.android.package-archive"))
        assertEquals(emptyList<String>(), targets("letter.doc", "application/msword"))
        assertEquals(emptyList<String>(), targets("unknown"))
        assertEquals(emptyList<String>(), targets("notes.txt", "text/plain"))
        assertEquals(emptyList<String>(), targets("page.html", "text/html"))
        assertEquals(emptyList<String>(), targets("a.gif", "image/gif"))
        assertEquals(emptyList<String>(), targets("photo.heic", sdk = 27))
        assertEquals(emptyList<String>(), targets("photo.avif", sdk = 30))
    }

    @Test
    fun `falls back to the type when the name has no extension`() {
        assertEquals(listOf("PDF", "JPG", "HEIC", "AVIF"), targets("screenshot", "image/png"))
    }
}
