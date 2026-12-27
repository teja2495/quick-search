package com.tk.quicksearch.search.fileConversion

import com.tk.quicksearch.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSizeReducerTest {
    private fun canReduce(
        name: String,
        mimeType: String? = null,
        sdk: Int = 36,
    ) = FileSizeReducer.canReduce(name, mimeType, sdk)

    private fun video(
        shortSide: Int,
        frameRate: Int = 30,
        hasAudio: Boolean = true,
    ) = MediaReducer.videoOptions(shortSide, frameRate, durationUs = 60_000_000, isHdr = false, hasAudio = hasAudio)

    @Test
    fun `offers only files that can be made smaller`() {
        listOf("a.JPG", "a.png", "a.heic", "a.mp3", "a.wav", "a.docx", "a.pptx", "a.xlsx", "a.pdf")
            .forEach { assertTrue(it, canReduce(it)) }
        listOf("a.gif", "a.txt", "a.zip", "a.apk", "a").forEach { assertFalse(it, canReduce(it)) }
        assertFalse(canReduce("a", "image/gif"))
        assertTrue(canReduce("a", "image/png"))
        assertFalse(canReduce("a.heic", sdk = 27))
    }

    @Test
    fun `video reduction is excluded on Google Play`() {
        val enabled = BuildConfig.FLAVOR != "googlePlay"
        assertEquals(enabled, canReduce("a.mp4"))
        assertEquals(enabled, canReduce("a.mkv"))
        assertEquals(enabled, canReduce("clip", "video/webm"))
    }

    @Test
    fun `never scales a video up`() {
        assertEquals(listOf(1080, 720, 480, 360), video(2160).map { it.shortSide })
        assertEquals(listOf(800, 720, 480, 360), video(800).map { it.shortSide })
        val small = video(320).single()
        assertEquals(320, small.shortSide)
        assertEquals(700_000, small.videoBitrate)
        assertFalse(small.resize)
        assertFalse(video(1080).first().resize)
    }

    @Test
    fun `video size comes from its bitrates and length`() {
        assertEquals(60L * (2_500_000 + 128_000) / 8, video(720).first().bytes)
        assertEquals(60L * 2_500_000 / 8, video(720, hasAudio = false).first().bytes)
        assertEquals(3_750_000, video(720, frameRate = 60).first().videoBitrate)
    }

    @Test
    fun `leaves out sizes that save little`() {
        val options = listOf(95L, 80L, 78L, 40L).map { SizeReduction.Audio(bitrate = 1, bytes = it) }
        assertEquals(listOf(80L, 40L), FileSizeReducer.worthwhile(options, 100).map { it.bytes })
        assertEquals(emptyList<SizeReduction>(), FileSizeReducer.worthwhile(options, 40))
    }

    @Test
    fun `samples pages across the whole pdf`() {
        assertEquals(emptyList<Int>(), PdfReducer.sampledPages(0))
        assertEquals(listOf(0, 1, 2), PdfReducer.sampledPages(3))
        assertEquals(listOf(10, 30, 50, 70, 90), PdfReducer.sampledPages(100))
    }

    @Test
    fun `finds the pictures in Office files`() {
        assertTrue(DocumentReducer.isPicture("word/media/image1.jpeg"))
        assertTrue(DocumentReducer.isPicture("ppt/media/image2.PNG"))
        assertFalse(DocumentReducer.isPicture("word/media/image1.emf"))
        assertFalse(DocumentReducer.isPicture("word/document.xml"))
    }
}
