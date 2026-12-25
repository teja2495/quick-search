package com.tk.quicksearch.search.fileConversion.docx

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.LeadingMarginSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.ReplacementSpan
import kotlin.math.floor
import kotlin.math.roundToInt

/** Android lays text out in whole units, so a point is this many of them. */
internal const val TEXT_SCALE = 8f

/** What page number fields say. The total isn't known until everything is laid out. */
internal class PageInfo(val number: () -> String, val total: () -> String)

/** The lines of a paragraph. [x] is negative when the text starts to the left of its column. */
internal class ParagraphText(val layout: StaticLayout, val x: Float)

/** Turns a paragraph's text, tabs and images into lines. */
internal class DocxText(
    private val fonts: DocxFonts,
    private val images: DocxImages,
    private val defaultTab: Float,
) {
    fun lineHeight(
        props: RunProps,
        spacing: LineSpacing?,
    ): Float {
        val font = fonts.font(props.font)
        val height = (font.ascent + font.descent) * (props.size ?: DEFAULT_SIZE)
        return when (spacing?.rule) {
            null -> height
            LineRule.AUTO -> height * spacing.value
            LineRule.EXACT -> spacing.value
            LineRule.AT_LEAST -> maxOf(height, spacing.value)
        }
    }

    /** Null for a paragraph with no text. */
    fun layout(
        inlines: List<Inline>,
        props: ParagraphProps,
        width: Float,
        maxHeight: Float,
        page: PageInfo,
    ): ParagraphText? {
        val left = props.left ?: 0f
        val first = props.firstLine ?: 0f
        val x = minOf(0f, left, left + first)
        val available = (width - (props.right ?: 0f) - x).coerceAtLeast(MIN_WIDTH)
        val builder = Builder(available - (left - x).coerceAtMost(available - MIN_WIDTH), maxHeight, page)
        inlines.forEach(builder::add)
        val text = builder.text
        if (text.isEmpty()) return null

        // Only the paragraph's own first line is indented, not one after a line break.
        val firstMargin = ((left + first - x) * TEXT_SCALE).roundToInt()
        val restMargin = ((left - x) * TEXT_SCALE).roundToInt()
        val layoutWidth = (available * TEXT_SCALE).toInt()
        // Before the indents are set, as measuring text would count them too.
        sizeTabs(text, builder.tabs, props, x, available, firstMargin, restMargin, layoutWidth)
        val firstEnd = text.indexOf('\n').let { if (it < 0) text.length else it + 1 }
        text.setSpan(LeadingMarginSpan.Standard(firstMargin, restMargin), 0, firstEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (firstEnd < text.length) {
            text.setSpan(LeadingMarginSpan.Standard(restMargin), firstEnd, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val unscaled = builder.pieces.any { it.useFallbackMetrics }
        text.setSpan(LineMetrics(builder.pieces, props.line), 0, text.length, Spannable.SPAN_INCLUSIVE_INCLUSIVE)

        val justify = props.align == ParagraphAlign.JUSTIFY && builder.tabs.none { !it.isMarker }
        val layout =
            StaticLayout.Builder.obtain(text, 0, text.length, basePaint, layoutWidth)
                .setAlignment(
                    when (props.align) {
                        ParagraphAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                        ParagraphAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
                        else -> Layout.Alignment.ALIGN_NORMAL
                    },
                ).setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setTextDirection(if (props.rtl == true) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .apply {
                    if (justify && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                    }
                    if (unscaled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setUseLineSpacingFromFallbacks(true)
                }.build()
        return ParagraphText(layout, x)
    }

    /** The width needed to not break [inlines] within a word, or 0 when all words clearly fit in [width]. */
    fun longestWord(
        inlines: List<Inline>,
        width: Float,
        page: PageInfo,
    ): Float {
        val words = inlines.filter { it is Inline.Text || it is Inline.PageNumber || it is Inline.Tab }
        // No letter is wider than about its size, so most cells don't need measuring.
        val largest = words.maxOfOrNull { ((it as? Inline.Text)?.props?.size ?: DEFAULT_SIZE) } ?: return 0f
        val longest = words.sumOf { (it as? Inline.Text)?.text?.length ?: 1 }
        if (longest * largest * MAX_LETTER_WIDTH <= width) return 0f
        val text = Builder(width, width, page).apply { words.forEach(::add) }.text
        var widest = 0f
        var start = 0
        for (index in 0..text.length) {
            if (index < text.length && !canBreakAt(text[index])) continue
            if (index > start) widest = maxOf(widest, Layout.getDesiredWidth(text, start, index, basePaint))
            start = index + 1
        }
        return widest / TEXT_SCALE
    }

    /** Thai, Chinese and other scripts have no spaces between words. */
    private fun canBreakAt(char: Char) = char.isWhitespace() || char == '-' || char in '\u0E00'..'\u0EFF' || char in '\u1780'..'\u17FF' || char >= '\u2E80'

    private inner class Builder(
        private val maxWidth: Float,
        private val maxHeight: Float,
        private val page: PageInfo,
    ) {
        val text = SpannableStringBuilder()
        val pieces = ArrayList<Piece>()
        val tabs = ArrayList<TabSpan>()

        fun add(inline: Inline) {
            when (inline) {
                is Inline.Text -> addText(inline.text, inline.props)
                is Inline.PageNumber -> addText(if (inline.total) page.total() else page.number(), inline.props)
                is Inline.Tab -> {
                    val tab = TabSpan(inline.props.underline == true, isMarker = inline.isMarker)
                    tabs += tab
                    append(TAB, inline.props, inline.props.size ?: DEFAULT_SIZE, true, tab)
                }
                is Inline.Image -> addImage(inline.image)
                Inline.LineBreak -> text.append('\n')
                is Inline.PageBreak -> Unit
            }
        }

        private fun addText(
            value: String,
            props: RunProps,
        ) {
            val size = props.size ?: DEFAULT_SIZE
            if (props.caps == true) {
                addScripts(value.uppercase(), props, size)
            } else if (props.smallCaps == true) {
                split(value) { it.isLowerCase() }.forEach { (part, isLower) ->
                    addScripts(part.uppercase(), props, if (isLower) size * SMALL_CAPS_SIZE else size)
                }
            } else {
                addScripts(value, props, size)
            }
        }

        /** Only letters like those the fonts were measured with are stretched to match them. */
        private fun addScripts(
            value: String,
            props: RunProps,
            size: Float,
        ) = split(value) { it < '\u0590' || it in '\u1E00'..'\u22FF' || it.isWhitespace() }.forEach { (part, isMeasured) ->
            append(part, props, size, isMeasured)
        }

        private fun append(
            value: String,
            props: RunProps,
            size: Float,
            isMeasured: Boolean,
            replacement: ReplacementSpan? = null,
        ) {
            val font = fonts.font(props.font)
            val start = text.length
            text.append(value)
            val shift = props.vertical ?: 0
            val drawnSize = if (shift != 0) size * SCRIPT_SIZE else size
            text.setSpan(
                RunSpan(props, font, drawnSize, if (isMeasured) font.scaleX else 1f, -shift * size * SCRIPT_SHIFT),
                start,
                text.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            if (replacement != null) text.setSpan(replacement, start, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            pieces += Piece(start, text.length, font.ascent * size, font.descent * size, false, !isMeasured)
        }

        private fun addImage(image: DocxImage) {
            val sideways = image.rotation % 180f != 0f && image.rotation % 90f == 0f
            val width = if (sideways) image.height else image.width
            val height = if (sideways) image.width else image.height
            val scale = minOf(1f, maxWidth / width, maxHeight / height)
            images.reserve(width * scale, height * scale)
            val start = text.length
            text.append(IMAGE)
            text.setSpan(ImageSpan(images, image, width * scale, height * scale), start, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            pieces += Piece(start, text.length, height * scale, 0f, true, false)
        }
    }

    /** How wide a tab is depends on where it is on its line, so earlier text is measured first. */
    private fun sizeTabs(
        text: SpannableStringBuilder,
        tabs: List<TabSpan>,
        props: ParagraphProps,
        x: Float,
        available: Float,
        firstMargin: Int,
        restMargin: Int,
        layoutWidth: Int,
    ) {
        val stops = props.tabs.filter { it.kind != TabKind.CLEAR }
        val hanging = (props.left ?: 0f).takeIf { (props.firstLine ?: 0f) < 0f }
        tabs.forEachIndexed { index, tab ->
            val at = text.getSpanStart(tab)
            val lineStart = text.lastIndexOf('\n', at - 1).let { if (at == 0) 0 else it + 1 }
            val margin = if (lineStart == 0) firstMargin else restMargin
            var end = margin + Layout.getDesiredWidth(text, lineStart, at, basePaint)
            if (end > layoutWidth) {
                val earlier = SpannableStringBuilder(text, lineStart, at)
                earlier.setSpan(LeadingMarginSpan.Standard(margin, restMargin), 0, earlier.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                val wrapped =
                    StaticLayout.Builder.obtain(earlier, 0, earlier.length, basePaint, layoutWidth)
                        .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                        .build()
                val last = wrapped.lineCount - 1
                end = wrapped.getLineRight(last)
            }
            // From here on, in points from the edge of the column.
            val position = end / TEXT_SCALE + x
            val limit = available + x
            val custom = stops.firstOrNull { it.position > position + 0.5f }
            val stop =
                if (hanging != null && hanging > position + 0.5f && (custom == null || custom.position > hanging)) {
                    TabStop(hanging, TabKind.LEFT, null)
                } else {
                    custom ?: TabStop((floor((position + 0.5f) / defaultTab) + 1) * defaultTab, TabKind.LEFT, null)
                }
            val nextBreak = text.indexOf('\n', at).let { if (it < 0) text.length else it }
            val next = minOf(nextBreak, tabs.getOrNull(index + 1)?.let(text::getSpanStart) ?: text.length)
            val following = if (stop.kind == TabKind.LEFT) 0f else Layout.getDesiredWidth(text, at + 1, next, basePaint) / TEXT_SCALE
            val target = minOf(stop.position, limit - ROUNDING)
            val space =
                when (stop.kind) {
                    TabKind.RIGHT -> target - position - following
                    TabKind.CENTER -> minOf(target - position - following / 2, limit - ROUNDING - position - following)
                    else -> target - position
                }
            tab.width = (space.coerceAtLeast(MIN_TAB) * TEXT_SCALE).toInt()
            tab.leader = stop.leader
        }
    }

    /** Part of the text with its height above and below the baseline, in points. */
    private class Piece(
        val start: Int,
        val end: Int,
        val ascent: Float,
        val descent: Float,
        val isImage: Boolean,
        /** Drawn with a fallback font, which can be taller than the document's own. */
        val useFallbackMetrics: Boolean,
    )

    /** Gives lines the height they have with the original fonts. */
    private class LineMetrics(
        private val pieces: List<Piece>,
        private val spacing: LineSpacing?,
    ) : LineHeightSpan {
        override fun chooseHeight(
            text: CharSequence,
            start: Int,
            end: Int,
            spanstartv: Int,
            lineHeight: Int,
            fm: Paint.FontMetricsInt,
        ) {
            var ascent = 0f
            var descent = 0f
            var image = 0f
            // Lines come in order, but the same paragraph can be laid out more than once.
            var index = firstPiece(start)
            while (index < pieces.size && pieces[index].start < end) {
                val piece = pieces[index++]
                if (piece.end <= start) continue
                if (piece.isImage) {
                    image = maxOf(image, piece.ascent)
                } else {
                    ascent = maxOf(ascent, piece.ascent)
                    descent = maxOf(descent, piece.descent)
                    if (piece.useFallbackMetrics) {
                        ascent = maxOf(ascent, -fm.ascent / TEXT_SCALE)
                        descent = maxOf(descent, fm.descent / TEXT_SCALE)
                    }
                }
            }
            if (ascent == 0f && image == 0f) {
                // A line with nothing but a break is as tall as the text before it.
                val piece = pieces.lastOrNull { it.start <= start && !it.isImage } ?: pieces.firstOrNull { !it.isImage }
                ascent = piece?.ascent ?: 10f
                descent = piece?.descent ?: 2f
            }
            val height = ascent + descent
            when (spacing?.rule) {
                LineRule.AUTO -> {
                    val extra = height * (spacing.value - 1)
                    if (extra >= 0) descent += extra else ascent += extra
                }
                LineRule.EXACT -> {
                    ascent += spacing.value - height
                }
                LineRule.AT_LEAST -> ascent += (spacing.value - height).coerceAtLeast(0f)
                null -> Unit
            }
            ascent = maxOf(ascent, image)
            fm.ascent = -(ascent * TEXT_SCALE).roundToInt()
            fm.top = fm.ascent
            fm.descent = (descent * TEXT_SCALE).roundToInt()
            fm.bottom = fm.descent
        }

        private fun firstPiece(start: Int): Int {
            var low = 0
            var high = pieces.size
            while (low < high) {
                val middle = (low + high) / 2
                if (pieces[middle].end <= start) low = middle + 1 else high = middle
            }
            return low
        }
    }

    private class RunSpan(
        private val props: RunProps,
        private val font: DocxFonts.Font,
        private val size: Float,
        private val scaleX: Float,
        private val shift: Float,
    ) : MetricAffectingSpan() {
        override fun updateMeasureState(paint: TextPaint) {
            paint.typeface = font.typeface(props.bold == true, props.italic == true)
            paint.textSize = size * TEXT_SCALE
            paint.textScaleX = scaleX
            paint.letterSpacing = (props.letterSpacing ?: 0f) / size
            paint.baselineShift += (shift * TEXT_SCALE).roundToInt()
        }

        override fun updateDrawState(paint: TextPaint) {
            updateMeasureState(paint)
            paint.color = props.color?.takeIf { it != RunProps.AUTO_COLOR } ?: DocxStyles.BLACK
            paint.isUnderlineText = props.underline == true
            paint.isStrikeThruText = props.strike == true
            paint.bgColor = props.background ?: 0
        }
    }

    private class TabSpan(
        private val underline: Boolean,
        val isMarker: Boolean,
    ) : ReplacementSpan() {
        var width = 0
        var leader: Char? = null

        override fun getSize(
            paint: Paint,
            text: CharSequence?,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?,
        ): Int = width

        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint,
        ) {
            leader?.toString()?.let { char ->
                val step = paint.measureText(char)
                val count = if (step > 0f) ((width - step) / step).toInt() else 0
                // Lined up on the right, so that rows of dots match.
                if (count > 0) canvas.drawText(char.repeat(count), x + width - (count + 0.5f) * step, y.toFloat(), paint)
            }
            if (underline) {
                val thickness = paint.textSize / 18f
                val at = y + paint.textSize / 9f
                canvas.drawRect(x, at, x + width, at + thickness, paint)
            }
        }
    }

    private class ImageSpan(
        private val images: DocxImages,
        private val image: DocxImage,
        private val width: Float,
        private val height: Float,
    ) : ReplacementSpan() {
        override fun getSize(
            paint: Paint,
            text: CharSequence?,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?,
        ): Int = (width * TEXT_SCALE).toInt()

        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint,
        ) = images.draw(canvas, image, RectF(x, y - height * TEXT_SCALE, x + width * TEXT_SCALE, y.toFloat()), TEXT_SCALE)
    }

    private val basePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)

    private companion object {
        const val DEFAULT_SIZE = 10f
        const val MAX_LETTER_WIDTH = 1.1f
        const val MIN_WIDTH = 12f
        const val MIN_TAB = 2f
        const val ROUNDING = 0.5f
        const val SMALL_CAPS_SIZE = 0.8f
        const val SCRIPT_SIZE = 0.65f
        const val SCRIPT_SHIFT = 0.33f

        /** Stands for a tab, as Android would measure a real one itself. */
        const val TAB = "\u2003"
        const val IMAGE = "\uFFFC"

        inline fun split(
            value: String,
            test: (Char) -> Boolean,
        ): List<Pair<String, Boolean>> {
            val parts = ArrayList<Pair<String, Boolean>>()
            var start = 0
            while (start < value.length) {
                val matches = test(value[start])
                var end = start + 1
                while (end < value.length && test(value[end]) == matches) end++
                parts += value.substring(start, end) to matches
                start = end
            }
            return parts
        }
    }
}
