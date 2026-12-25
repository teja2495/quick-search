package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Html
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Lays text out on A4 pages. */
internal object TextToPdfConverter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48
    private const val TEXT_SIZE = 11f
    private const val LINE_SPACING = 1.2f

    /** Beyond this, a page layout takes too long and too much memory to finish on a phone. */
    private const val MAX_BYTES = 5 * 1024 * 1024

    /** A long line is laid out in parts, so Stop still works while it runs. */
    private const val MAX_BLOCK_CHARS = 20_000

    suspend fun convert(
        context: Context,
        source: Uri,
        kind: ConversionSourceKind,
        monospace: Boolean,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        val bytes = context.contentResolver.openInputStream(source)?.use(::readLimited) ?: throw IOException("Can't read the file")
        val text = decodeText(bytes)
        val styled: CharSequence =
            when (kind) {
                ConversionSourceKind.MARKDOWN -> parseHtml(MarkdownHtml.convert(text))
                ConversionSourceKind.HTML -> parseHtml(stripUnrenderedHtml(text))
                else -> text
            }
        currentCoroutineContext().ensureActive()
        writePdf(styled.trimEnd(), monospace, output, onProgress)
    }

    private fun readLimited(input: java.io.InputStream): ByteArray {
        val result = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return result.toByteArray()
            result.write(buffer, 0, read)
            if (result.size() > MAX_BYTES) throw IOException("The file is too large")
        }
    }

    private fun parseHtml(html: String): CharSequence = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT)

    /** Html.fromHtml shows the contents of tags it doesn't know, including styles and scripts. */
    internal fun stripUnrenderedHtml(html: String): String =
        html
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .replace(
                Regex(
                    "<(head|style|script|noscript|template)\\b[^>]*>.*?</\\1\\s*>",
                    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
                ),
                "",
            ).replace(Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("</t[dh]\\s*>", RegexOption.IGNORE_CASE), "&nbsp;&nbsp; ")
            .replace(Regex("</tr\\s*>", RegexOption.IGNORE_CASE), "<br>")

    internal fun decodeText(bytes: ByteArray): String {
        fun startsWith(vararg prefix: Int) =
            bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it].toByte() }
        return when {
            startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else ->
                try {
                    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                } catch (_: CharacterCodingException) {
                    String(bytes, Charset.forName("windows-1252"))
                }
        }
    }

    private suspend fun writePdf(
        text: CharSequence,
        monospace: Boolean,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        val paint =
            TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                linkColor = Color.rgb(0x0B, 0x57, 0xD0)
                textSize = TEXT_SIZE
                typeface = if (monospace) Typeface.MONOSPACE else Typeface.SANS_SERIF
            }
        val contentWidth = PAGE_WIDTH - 2 * MARGIN
        val contentHeight = PAGE_HEIGHT - 2 * MARGIN
        val document = PdfDocument()
        var page: PdfDocument.Page? = null
        try {
            var pageNumber = 0

            fun startPage(): PdfDocument.Page =
                document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, ++pageNumber).create())

            page = startPage()
            var used = 0
            var start = 0
            while (start < text.length) {
                currentCoroutineContext().ensureActive()
                val end = blockEnd(text, start)
                val block = text.subSequence(start, end)
                val layout =
                    StaticLayout.Builder
                        .obtain(block, 0, block.length, paint, contentWidth)
                        .setLineSpacing(0f, LINE_SPACING)
                        .setIncludePad(false)
                        .build()
                var line = 0
                while (line < layout.lineCount) {
                    val top = layout.getLineTop(line)
                    var last = line
                    while (last < layout.lineCount && layout.getLineBottom(last) - top <= contentHeight - used) last++
                    if (last == line) {
                        if (used > 0) {
                            document.finishPage(page)
                            page = null
                            page = startPage()
                            used = 0
                            continue
                        }
                        // A single line taller than the page; draw what fits.
                        last = line + 1
                    }
                    val height = (layout.getLineBottom(last - 1) - top).coerceAtMost(contentHeight)
                    page!!.canvas.apply {
                        save()
                        translate(MARGIN.toFloat(), (MARGIN + used).toFloat())
                        // A line that only touches the clipped area would also be written to the file.
                        clipRect(0, 0, contentWidth, if (last < layout.lineCount) height - 1 else height)
                        translate(0f, -top.toFloat())
                        layout.draw(this)
                        restore()
                    }
                    used += height
                    line = last
                }
                start = if (end < text.length && text[end] == '\n') end + 1 else end
                onProgress(start.toFloat() / text.length)
            }
            document.finishPage(page)
            page = null
            output.outputStream().buffered().use(document::writeTo)
        } finally {
            // Closing a document with an open page throws.
            page?.let(document::finishPage)
            document.close()
        }
    }

    private fun blockEnd(
        text: CharSequence,
        start: Int,
    ): Int {
        var end = start
        val limit = minOf(text.length, start + MAX_BLOCK_CHARS)
        while (end < limit && text[end] != '\n') end++
        // Don't split a surrogate pair.
        if (end == limit && end < text.length && text[end - 1].isHighSurrogate() && end - 1 > start) end--
        return end
    }
}
