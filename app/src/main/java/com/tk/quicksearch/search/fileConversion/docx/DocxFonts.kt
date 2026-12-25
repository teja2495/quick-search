package com.tk.quicksearch.search.fileConversion.docx

import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import java.util.Locale

/**
 * Stands in for the document's fonts, which phones don't have. The closest system font is stretched
 * to the original's average width and given its line height, so lines and pages break in nearly the
 * same places.
 */
internal class DocxFonts {
    class Font(
        private val family: Typeface,
        val scaleX: Float,
        /** Above and below the baseline, as multiples of the text size. */
        val ascent: Float,
        val descent: Float,
    ) {
        private val typefaces = arrayOfNulls<Typeface>(4)

        fun typeface(
            bold: Boolean,
            italic: Boolean,
        ): Typeface {
            val style = (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
            return typefaces[style] ?: Typeface.create(family, style).also { typefaces[style] = it }
        }
    }

    private class Metrics(val width: Float, val lineHeight: Float)

    private val fonts = HashMap<String, Font>()

    fun font(name: String?): Font =
        fonts.getOrPut(name.orEmpty().trim().lowercase(Locale.ROOT)) { create(name.orEmpty().trim().lowercase(Locale.ROOT)) }

    private fun create(name: String): Font {
        val family =
            when {
                monospaceNames.any { it in name } -> Typeface.MONOSPACE
                "sans" !in name && serifNames.any { it in name } -> Typeface.SERIF
                else -> Typeface.SANS_SERIF
            }
        val metrics = known.firstOrNull { name.startsWith(it.first) }?.second
        val scale =
            metrics?.let {
                val paint = TextPaint(Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
                paint.typeface = family
                paint.textSize = SAMPLE_SIZE
                it.width / (paint.measureText(SAMPLE) / SAMPLE.length / SAMPLE_SIZE)
            } ?: 1f
        val lineHeight = metrics?.lineHeight ?: DEFAULT_LINE_HEIGHT
        return Font(family, scale.coerceIn(0.75f, 1.25f), lineHeight * ASCENT_SHARE, lineHeight * (1 - ASCENT_SHARE))
    }

    private companion object {
        const val SAMPLE =
            "The quick brown fox jumps over the lazy dog and 0123456789 other common words, in a sentence of ordinary text."
        const val SAMPLE_SIZE = 100f
        const val DEFAULT_LINE_HEIGHT = 1.17f
        const val ASCENT_SHARE = 0.8f

        /** Average width of [SAMPLE] and line height, both as multiples of the text size. Longer names come first. */
        val known =
            listOf(
                "calibri light" to Metrics(0.4214f, 1.221f),
                "calibri" to Metrics(0.4259f, 1.221f),
                "carlito" to Metrics(0.4259f, 1.221f),
                "aptos" to Metrics(0.4435f, 1.221f),
                "arial narrow" to Metrics(0.3792f, 1.147f),
                "arial" to Metrics(0.4624f, 1.15f),
                "helvetica" to Metrics(0.4624f, 1.15f),
                "liberation sans" to Metrics(0.4624f, 1.15f),
                "times" to Metrics(0.4214f, 1.15f),
                "liberation serif" to Metrics(0.4214f, 1.15f),
                "cambria" to Metrics(0.4471f, 1.172f),
                "caladea" to Metrics(0.4471f, 1.172f),
                "georgia" to Metrics(0.4596f, 1.136f),
                "garamond" to Metrics(0.4086f, 1.125f),
                "palatino" to Metrics(0.4604f, 1.349f),
                "book antiqua" to Metrics(0.4604f, 1.206f),
                "bookman" to Metrics(0.5129f, 1.174f),
                "century gothic" to Metrics(0.5024f, 1.226f),
                "century" to Metrics(0.4788f, 1.202f),
                "constantia" to Metrics(0.4502f, 1.221f),
                "candara" to Metrics(0.4394f, 1.221f),
                "corbel" to Metrics(0.4264f, 1.208f),
                "verdana" to Metrics(0.533f, 1.215f),
                "tahoma" to Metrics(0.466f, 1.207f),
                "trebuchet" to Metrics(0.4707f, 1.161f),
                "franklin gothic" to Metrics(0.4427f, 1.134f),
                "gill sans" to Metrics(0.431f, 1.16f),
                "comic sans" to Metrics(0.4885f, 1.394f),
                "impact" to Metrics(0.4183f, 1.22f),
                "rockwell" to Metrics(0.5196f, 1.2f),
                "courier" to Metrics(0.6001f, 1.133f),
                "consolas" to Metrics(0.5498f, 1.171f),
                "lucida console" to Metrics(0.6025f, 1f),
            )
        val monospaceNames = listOf("courier", "consolas", "mono", "menlo", "lucida console", "source code", "fira code")
        val serifNames =
            listOf(
                "times", "serif", "cambria", "caladea", "georgia", "garamond", "palatino", "antiqua", "bookman", "century schoolbook",
                "constantia", "rockwell", "baskerville", "bodoni", "didot", "minion", "merriweather", "playfair", "lora",
                "roman", "sitka", "tinos", "book", "song", "ming", "mincho",
            )
    }
}
