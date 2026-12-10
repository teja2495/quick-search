package com.tk.quicksearch.search.notes

import android.text.SpannableString
import android.text.util.Linkify
import android.text.style.URLSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.core.text.util.LinkifyCompat
import com.tk.quicksearch.search.utils.SearchTextNormalizer

internal object NotesTextUtils {
    private const val NOTE_LINK_ANNOTATION_TAG = "note_link"

    fun toSearchablePlainText(text: String): String =
        toSearchablePlainTextSlice(text, 0, text.length)

    /**
     * First [maxLines] lines of [text], preserving line breaks. Normalizes `\r\n` and lone `\r` to `\n`.
     */
    fun firstLinesPreview(
        text: String,
        maxLines: Int = 3,
    ): String {
        if (text.isEmpty() || maxLines <= 0) return ""
        val length = text.length
        var linesCompleted = 0
        var hasCr = false
        var i = 0
        while (i < length) {
            val ch = text[i]
            if (ch == '\r' || ch == '\n') {
                if (ch == '\r') hasCr = true
                linesCompleted++
                if (linesCompleted == maxLines) {
                    return if (!hasCr) {
                        text.substring(0, i)
                    } else {
                        normalizeLineBreaks(text, 0, i)
                    }
                }
                if (ch == '\r' && i + 1 < length && text[i + 1] == '\n') {
                    i += 2
                    continue
                }
            }
            i++
        }
        return if (!hasCr) {
            text.trimEnd()
        } else {
            normalizeLineBreaks(text, 0, length).trimEnd()
        }
    }

    /** Returns the matching line with up to [contextLines] lines on either side. */
    fun matchCenteredPreview(
        text: String,
        query: String,
        contextLines: Int = 2,
    ): String? {
        if (text.isEmpty() || query.isBlank() || contextLines < 0) return null
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return null

        val length = text.length
        var lineStarts = IntArray(16)
        var lineEnds = IntArray(16)
        var lineCount = 0

        fun addLine(start: Int, end: Int) {
            if (lineCount == lineStarts.size) {
                lineStarts = lineStarts.copyOf(lineStarts.size * 2)
                lineEnds = lineEnds.copyOf(lineEnds.size * 2)
            }
            lineStarts[lineCount] = start
            lineEnds[lineCount] = end
            lineCount++
        }

        // Advance line-by-line so an early match avoids scanning or normalizing the rest of the note.
        var cursor = 0
        var hasMoreLines = true
        fun readNextLine(): Boolean {
            if (!hasMoreLines) return false
            val lineStart = cursor
            var i = cursor
            while (i < length) {
                val ch = text[i]
                if (ch == '\n') {
                    addLine(lineStart, i)
                    cursor = i + 1
                    return true
                }
                if (ch == '\r') {
                    addLine(lineStart, i)
                    cursor = if (i + 1 < length && text[i + 1] == '\n') i + 2 else i + 1
                    return true
                }
                i++
            }
            addLine(lineStart, length)
            cursor = length
            hasMoreLines = false
            return true
        }

        var matchedLine = -1
        while (readNextLine()) {
            val idx = lineCount - 1
            val linePlain = toSearchablePlainTextSlice(text, lineStarts[idx], lineEnds[idx])
            if (linePlain.isNotEmpty() && normalize(linePlain).contains(normalizedQuery)) {
                matchedLine = idx
                break
            }
        }

        if (matchedLine >= 0) {
            // Read only the trailing context lines needed for the snippet.
            repeat(contextLines) { readNextLine() }
        } else {
            // A space-free query cannot span a line break (breaks collapse to a single space).
            if (!normalizedQuery.contains(' ')) return null
            if (!normalize(toSearchablePlainText(text)).contains(normalizedQuery)) return null

            val firstToken = normalizedQuery.substringBefore(' ')
            matchedLine = 0
            for (idx in 0 until lineCount) {
                val linePlain = toSearchablePlainTextSlice(text, lineStarts[idx], lineEnds[idx])
                if (linePlain.isNotEmpty() && normalize(linePlain).contains(firstToken)) {
                    matchedLine = idx
                    break
                }
            }
        }

        val start = (matchedLine - contextLines).coerceAtLeast(0)
        val endExclusive = (matchedLine + contextLines + 1).coerceAtMost(lineCount)
        val builder = StringBuilder()
        for (idx in start until endExclusive) {
            if (idx > start) builder.append('\n')
            builder.append(text, lineStarts[idx], lineEnds[idx])
        }
        return builder.toString().trimEnd()
    }

    private fun isRegexWhitespace(ch: Char): Boolean =
        ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\u000B' || ch == '\u000C'

    private fun toSearchablePlainTextSlice(
        text: String,
        rangeStart: Int,
        rangeEnd: Int,
    ): String {
        var start = rangeStart
        var end = rangeEnd
        while (start < end && text[start].isWhitespace()) start++
        while (end > start && text[end - 1].isWhitespace()) end--
        if (start >= end) return ""

        var needsCollapse = false
        var prevSpace = false
        for (i in start until end) {
            val ch = text[i]
            if (isRegexWhitespace(ch)) {
                if (ch != ' ' || prevSpace) {
                    needsCollapse = true
                    break
                }
                prevSpace = true
            } else {
                prevSpace = false
            }
        }
        if (!needsCollapse) {
            return if (start == 0 && end == text.length) text else text.substring(start, end)
        }

        val builder = StringBuilder(end - start)
        var inWs = false
        for (i in start until end) {
            val ch = text[i]
            if (isRegexWhitespace(ch)) {
                if (!inWs) {
                    builder.append(' ')
                    inWs = true
                }
            } else {
                builder.append(ch)
                inWs = false
            }
        }
        return builder.toString()
    }

    private fun normalizeLineBreaks(
        text: String,
        start: Int,
        end: Int,
    ): String {
        val builder = StringBuilder(end - start)
        var i = start
        while (i < end) {
            val ch = text[i]
            if (ch == '\r') {
                builder.append('\n')
                if (i + 1 < end && text[i + 1] == '\n') i++
            } else {
                builder.append(ch)
            }
            i++
        }
        return builder.toString()
    }

    fun normalize(value: String): String = SearchTextNormalizer.normalizeForSearch(value.trim())

    /** A detected link: [start] inclusive, [end] exclusive, and the URL it opens. */
    internal data class LinkRange(val start: Int, val end: Int, val url: String)

    fun buildLinkHighlightedAnnotatedString(
        text: String,
        linkColor: Color,
    ): AnnotatedString = linkAnnotatedString(text, findLinks(text), linkColor)

    /**
     * [newText] highlighted like [buildLinkHighlightedAnnotatedString], reusing the links of
     * [previous] outside the edited lines so a keystroke scans only its own paragraph instead of the
     * whole note. Links never span a line break, so the result matches a full rescan.
     */
    fun updateLinkHighlightedAnnotatedString(
        previous: AnnotatedString,
        newText: String,
        linkColor: Color,
    ): AnnotatedString {
        if (previous.spanStyles.any { it.item.color != linkColor }) {
            return buildLinkHighlightedAnnotatedString(newText, linkColor)
        }
        if (previous.text == newText) return previous
        val previousLinks =
            previous
                .getStringAnnotations(NOTE_LINK_ANNOTATION_TAG, 0, previous.length)
                .map { LinkRange(it.start, it.end, it.item) }
        val links = updateLinkRanges(previous.text, previousLinks, newText, ::findLinks)
        return linkAnnotatedString(newText, links, linkColor)
    }

    /**
     * The links of [newText], given [previousLinks] for [previousText]: links outside the lines the
     * edit touched are kept (shifted past it), and only those lines are passed to [findLinks].
     */
    internal fun updateLinkRanges(
        previousText: String,
        previousLinks: List<LinkRange>,
        newText: String,
        findLinks: (String) -> List<LinkRange>,
    ): List<LinkRange> {
        if (previousText == newText) return previousLinks
        val minLength = minOf(previousText.length, newText.length)
        var prefix = 0
        while (prefix < minLength && previousText[prefix] == newText[prefix]) prefix++
        var suffix = 0
        while (
            suffix < minLength - prefix &&
            previousText[previousText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
        ) {
            suffix++
        }
        val delta = newText.length - previousText.length
        val regionStart = if (prefix == 0) 0 else newText.lastIndexOf('\n', prefix - 1) + 1
        val regionEnd =
            newText.indexOf('\n', newText.length - suffix).let { if (it < 0) newText.length else it }
        val previousRegionEnd = regionEnd - delta
        val before = previousLinks.filter { it.end <= regionStart }
        val after =
            previousLinks
                .filter { it.start >= previousRegionEnd }
                .map { it.copy(start = it.start + delta, end = it.end + delta) }
        val edited =
            findLinks(newText.substring(regionStart, regionEnd))
                .map { it.copy(start = it.start + regionStart, end = it.end + regionStart) }
        return (before + edited + after).sortedBy { it.start }
    }

    private fun findLinks(text: String): List<LinkRange> {
        if (text.isEmpty()) return emptyList()
        val s = SpannableString(text)
        LinkifyCompat.addLinks(
            s,
            Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES or Linkify.PHONE_NUMBERS,
        )
        return s.getSpans(0, s.length, URLSpan::class.java).mapNotNull { span ->
            val start = s.getSpanStart(span)
            val end = s.getSpanEnd(span)
            if (start >= 0 && end > start && end <= text.length) LinkRange(start, end, span.url) else null
        }
    }

    private fun linkAnnotatedString(
        text: String,
        links: List<LinkRange>,
        linkColor: Color,
    ): AnnotatedString {
        if (text.isEmpty()) return AnnotatedString("")
        return buildAnnotatedString {
            append(text)
            for (link in links) {
                addStyle(SpanStyle(color = linkColor), link.start, link.end)
                addStringAnnotation(NOTE_LINK_ANNOTATION_TAG, link.url, link.start, link.end)
            }
        }
    }

    fun linkUrlAtCharOffset(
        annotated: AnnotatedString,
        charOffset: Int,
    ): String? {
        val len = annotated.text.length
        if (len == 0) return null
        val idx = charOffset.coerceIn(0, len - 1)
        return annotated
            .getStringAnnotations(NOTE_LINK_ANNOTATION_TAG, idx, idx + 1)
            .firstOrNull()
            ?.item
    }
}
