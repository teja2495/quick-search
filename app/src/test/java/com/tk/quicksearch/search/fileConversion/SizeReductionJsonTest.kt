package com.tk.quicksearch.search.fileConversion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SizeReductionJsonTest {
    @Test
    fun `every kind of reduction survives being saved`() {
        listOf(
            SizeReduction.Image(PictureSize.SMALL, ConversionFormat.WEBP, 1_000L),
            SizeReduction.Document(PictureSize.MEDIUM, ConversionFormat.PPTX, 2_000L),
            SizeReduction.Pdf(PictureSize.LARGE, 3_000L),
            SizeReduction.Video(720, true, 2_000_000, 128_000, isHdr = true, hasAudio = false, bytes = 5_000_000_000L),
            SizeReduction.Audio(96_000, 4_000L),
        ).forEach { reduction ->
            val saved = SizeReductionJson.encode(reduction).toString()
            assertEquals(reduction, SizeReductionJson.decode(JSONObject(saved)))
        }
    }
}
