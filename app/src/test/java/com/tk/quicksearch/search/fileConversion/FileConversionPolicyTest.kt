package com.tk.quicksearch.search.fileConversion

import com.tk.quicksearch.BuildConfig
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
        assertEquals(listOf("PDF", "PNG", "WEBP"), targets("photo.JPEG"))
        assertEquals(listOf("PDF", "JPG", "PNG", "WEBP"), targets("photo.heic"))
        assertEquals(listOf("JPG", "PNG"), targets("report.pdf"))
        assertEquals(listOf("PDF"), targets("notes.md"))
        assertEquals(listOf("PDF"), targets("letter.docx"))
        assertEquals(listOf("M4A", "WAV"), targets("song.mp3"))
    }

    @Test
    fun `video conversion and audio extraction are excluded on Google Play`() {
        val play = BuildConfig.FLAVOR == "googlePlay"
        val mp4Targets = if (play) emptyList() else listOf("M4A")
        assertEquals(mp4Targets, targets("clip.mp4"))
        assertEquals(mp4Targets, targets("clip", "video/mp4"))
        assertEquals(if (play) emptyList() else listOf("MP4", "M4A"), targets("clip.mov"))
    }

    @Test
    fun `leaves out files it can't read`() {
        assertEquals(emptyList<String>(), targets("app.apk", "application/vnd.android.package-archive"))
        assertEquals(emptyList<String>(), targets("letter.doc", "application/msword"))
        assertEquals(emptyList<String>(), targets("unknown"))
        assertEquals(emptyList<String>(), targets("photo.heic", sdk = 27))
        assertEquals(emptyList<String>(), targets("photo.avif", sdk = 30))
    }

    @Test
    fun `falls back to the type when the name has no extension`() {
        assertEquals(listOf("PDF", "JPG", "WEBP"), targets("screenshot", "image/png"))
    }
}
