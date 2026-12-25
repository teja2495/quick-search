package com.tk.quicksearch.search.fileConversion

/** Turns Markdown into the small set of HTML tags that Android's Html.fromHtml can style. */
internal object MarkdownHtml {
    private val heading = Regex("^(#{1,6})\\s+(.*?)\\s*#*$")
    private val bullet = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val numbered = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    private val inlineCode = Regex("`([^`]+)`")
    private val image = Regex("!\\[([^\\]]*)\\]\\([^)]*\\)")
    private val link = Regex("\\[([^\\]]+)\\]\\(([^)\\s]+)[^)]*\\)")
    private val bold = Regex("\\*\\*(.+?)\\*\\*|(?<!\\w)__(.+?)__(?!\\w)")
    private val italic = Regex("\\*([^*\\s](?:[^*]*[^*\\s])?)\\*|(?<!\\w)_([^_\\s](?:[^_]*[^_\\s])?)_(?!\\w)")
    private val strikethrough = Regex("~~(.+?)~~")
    private val codeSpan = Regex("\uE000(\\d+)\uE000")

    fun convert(markdown: String): String {
        val html = StringBuilder()
        val paragraph = ArrayList<String>()

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) html.append("<p>").append(paragraph.joinToString(" ")).append("</p>")
            paragraph.clear()
        }

        var inCodeBlock = false
        markdown.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd()
            if (line.trimStart().startsWith("```")) {
                flushParagraph()
                inCodeBlock = !inCodeBlock
                html.append(if (inCodeBlock) "<p><tt>" else "</tt></p>")
                return@forEach
            }
            if (inCodeBlock) {
                html.append(escape(line).replace(" ", "&nbsp;")).append("<br>")
                return@forEach
            }
            val headingMatch = heading.find(line)
            val bulletMatch = bullet.find(line)
            val numberedMatch = numbered.find(line)
            when {
                line.isBlank() -> flushParagraph()
                rule.matches(line) -> {
                    flushParagraph()
                    html.append("<p>").append("\u2014".repeat(RULE_LENGTH)).append("</p>")
                }
                headingMatch != null -> {
                    flushParagraph()
                    val level = headingMatch.groupValues[1].length
                    html.append("<h$level>").append(inline(headingMatch.groupValues[2])).append("</h$level>")
                }
                bulletMatch != null -> {
                    flushParagraph()
                    html.append(listItem(bulletMatch.groupValues[1], "\u2022", bulletMatch.groupValues[2]))
                }
                numberedMatch != null -> {
                    flushParagraph()
                    val (indent, number, text) = numberedMatch.destructured
                    html.append(listItem(indent, "$number.", text))
                }
                line.startsWith(">") -> {
                    flushParagraph()
                    html.append("<blockquote>").append(inline(line.trimStart('>', ' '))).append("</blockquote>")
                }
                else -> paragraph += inline(line.trim())
            }
        }
        flushParagraph()
        if (inCodeBlock) html.append("</tt></p>")
        return html.toString()
    }

    private const val RULE_LENGTH = 12

    /** Written out rather than as `<li>`, which Html.fromHtml can't number or nest. */
    private fun listItem(
        indent: String,
        marker: String,
        text: String,
    ): String {
        val level = indent.replace("\t", "    ").length / 2
        return "<div>${"&nbsp;".repeat(2 + level * 4)}$marker&nbsp;${inline(text)}</div>"
    }

    private fun inline(text: String): String {
        // Code spans are set aside so their contents aren't read as other markup.
        val codeSpans = ArrayList<String>()
        val withoutCode =
            inlineCode.replace(escape(text)) { match ->
                codeSpans += match.groupValues[1]
                "\uE000${codeSpans.lastIndex}\uE000"
            }
        val styled =
            withoutCode
                .replace(image) { it.groupValues[1] }
                .replace(link) { "<a href=\"${it.groupValues[2]}\">${it.groupValues[1]}</a>" }
                .replace(bold) { "<b>${it.groupValues[1]}${it.groupValues[2]}</b>" }
                .replace(italic) { "<i>${it.groupValues[1]}${it.groupValues[2]}</i>" }
                .replace(strikethrough) { "<s>${it.groupValues[1]}</s>" }
        return codeSpan.replace(styled) { "<tt>${codeSpans[it.groupValues[1].toInt()]}</tt>" }
    }

    private fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
