package com.tk.quicksearch.search.fileConversion.docx

import org.w3c.dom.Element

/** Reads formatting, and resolves the styles it is based on. */
internal class DocxStyles(
    styles: Element?,
    theme: Element?,
) {
    class Conditional(
        val run: RunProps,
        val paragraph: ParagraphProps,
        val background: Int?,
        val borders: Borders,
    )

    class TableStyle(
        val run: RunProps,
        val paragraph: ParagraphProps,
        val borders: Borders,
        val background: Int?,
        val padding: Element?,
        /** By name, such as "firstRow". */
        val conditions: Map<String, Conditional>,
    )

    private class Style(
        val element: Element,
        val basedOn: String?,
        val run: RunProps,
        val paragraph: ParagraphProps,
    )

    private val themeFonts: Map<String, String> =
        theme?.descendants("fontScheme")?.firstOrNull()?.children().orEmpty().mapNotNull { fonts ->
            fonts.child("latin")?.attr("typeface")?.let { fonts.simpleName.removeSuffix("Font") to it }
        }.toMap()

    private val elements = styles?.children().orEmpty().filter { it.simpleName == "style" }
    private val byId =
        elements.mapNotNull { element ->
            val id = element.attr("styleId") ?: return@mapNotNull null
            id to Style(element, element.childVal("basedOn"), runProps(element.child("rPr")), paragraphProps(element.child("pPr")))
        }.toMap()

    val defaultParagraphStyle = defaultStyle("paragraph")
    val defaultTableStyle = defaultStyle("table")
    private val defaults = styles?.child("docDefaults")
    val defaultRun =
        runProps(defaults?.child("rPrDefault")?.child("rPr")).over(RunProps(size = 10f, font = "Times New Roman"))
    val defaultParagraph = paragraphProps(defaults?.child("pPrDefault")?.child("pPr"))

    private val runCache = HashMap<String, RunProps>()
    private val paragraphCache = HashMap<String, ParagraphProps>()
    private val tableCache = HashMap<String, TableStyle>()

    private fun defaultStyle(type: String): String? =
        elements.firstOrNull { it.attr("type") == type && it.attr("default") != null && isOn(it.attr("default")) }?.attr("styleId")

    /** The style and those it is based on, starting with the most basic one. */
    private fun chain(id: String?): List<Style> {
        val result = ArrayList<Style>()
        var style = byId[id]
        while (style != null && style !in result) {
            result += style
            style = byId[style.basedOn]
        }
        return result.asReversed()
    }

    fun run(id: String?): RunProps =
        runCache.getOrPut(id.orEmpty()) { chain(id).fold(RunProps()) { base, style -> style.run.over(base) } }

    fun paragraph(id: String?): ParagraphProps =
        paragraphCache.getOrPut(id.orEmpty()) { chain(id).fold(ParagraphProps()) { base, style -> style.paragraph.over(base) } }

    fun table(id: String?): TableStyle =
        tableCache.getOrPut(id.orEmpty()) {
            val chain = chain(id)
            val conditions = LinkedHashMap<String, Conditional>()
            chain.forEach { style ->
                style.element.children().filter { it.simpleName == "tblStylePr" }.forEach { element ->
                    val name = element.attr("type") ?: return@forEach
                    val cell = element.child("tcPr")
                    val base = conditions[name]
                    conditions[name] =
                        Conditional(
                            run = runProps(element.child("rPr")).over(base?.run ?: RunProps()),
                            paragraph = paragraphProps(element.child("pPr")).over(base?.paragraph ?: ParagraphProps()),
                            background = background(cell?.child("shd")) ?: base?.background,
                            borders = borders(cell?.child("tcBorders")).over(base?.borders ?: Borders()),
                        )
                }
            }
            TableStyle(
                run = run(id),
                paragraph = paragraph(id),
                borders =
                    chain.fold(Borders()) { base, style ->
                        borders(style.element.child("tblPr")?.child("tblBorders")).over(base)
                    },
                background = chain.asReversed().firstNotNullOfOrNull { background(it.element.child("tcPr")?.child("shd")) },
                padding = chain.asReversed().firstNotNullOfOrNull { it.element.child("tblPr")?.child("tblCellMar") },
                conditions = conditions,
            )
        }

    fun runProps(element: Element?): RunProps {
        if (element == null) return RunProps()
        val fonts = element.child("rFonts")
        val color = element.child("color")
        return RunProps(
            bold = element.toggle("b"),
            italic = element.toggle("i"),
            underline = element.toggle("u"),
            strike = element.toggle("strike") ?: element.toggle("dstrike"),
            size = element.childVal("sz")?.toFloatOrNull()?.div(2f)?.takeIf { it > 0f },
            color = color?.let { parseColor(it.attr("val")) ?: RunProps.AUTO_COLOR },
            background =
                element.childVal("highlight")?.let { highlights[it] ?: 0 }
                    ?: element.child("shd")?.let { background(it) ?: 0 },
            font =
                (fonts?.attr("asciiTheme") ?: fonts?.attr("hAnsiTheme"))?.let { themeFonts[it.take(5)] }
                    ?: fonts?.attr("ascii") ?: fonts?.attr("hAnsi"),
            vertical =
                when (element.childVal("vertAlign")) {
                    "superscript" -> 1
                    "subscript" -> -1
                    "baseline" -> 0
                    else -> null
                },
            caps = element.toggle("caps"),
            smallCaps = element.toggle("smallCaps"),
            hidden = element.toggle("vanish"),
            letterSpacing = parseLength(element.childVal("spacing")),
        )
    }

    fun paragraphProps(element: Element?): ParagraphProps {
        if (element == null) return ParagraphProps()
        val spacing = element.child("spacing")
        val indent = element.child("ind")
        val numbering = element.child("numPr")
        return ParagraphProps(
            align =
                when (element.childVal("jc")) {
                    "left", "start" -> ParagraphAlign.START
                    "center" -> ParagraphAlign.CENTER
                    "right", "end" -> ParagraphAlign.END
                    "both", "distribute", "lowKashida", "mediumKashida", "highKashida" -> ParagraphAlign.JUSTIFY
                    else -> null
                },
            before = autoSpacing(spacing, "beforeAutospacing") ?: spacing?.length("before"),
            after = autoSpacing(spacing, "afterAutospacing") ?: spacing?.length("after"),
            line =
                spacing?.length("line")?.takeIf { it > 0f }?.let { value ->
                    when (spacing.attr("lineRule")) {
                        "exact" -> LineSpacing(value, LineRule.EXACT)
                        "atLeast" -> LineSpacing(value, LineRule.AT_LEAST)
                        // Stored in 240ths of a line.
                        else -> LineSpacing(value / 12f, LineRule.AUTO)
                    }
                },
            left = indent?.length("left") ?: indent?.length("start"),
            right = indent?.length("right") ?: indent?.length("end"),
            firstLine = indent?.length("hanging")?.unaryMinus() ?: indent?.length("firstLine"),
            numId = numbering?.childVal("numId"),
            numLevel = numbering?.childVal("ilvl")?.toIntOrNull(),
            keepNext = element.toggle("keepNext"),
            keepLines = element.toggle("keepLines"),
            pageBreakBefore = element.toggle("pageBreakBefore"),
            contextualSpacing = element.toggle("contextualSpacing"),
            rtl = element.toggle("bidi"),
            background = background(element.child("shd")),
            borders = element.child("pBdr")?.let(::borders),
            tabs = element.child("tabs")?.children().orEmpty().mapNotNull(::tabStop),
        )
    }

    private fun autoSpacing(
        spacing: Element?,
        name: String,
    ): Float? = spacing?.attr(name)?.takeIf(::isOn)?.let { AUTO_SPACING }

    private fun tabStop(element: Element): TabStop? {
        val position = element.length("pos") ?: return null
        val kind =
            when (element.attr("val")) {
                "center" -> TabKind.CENTER
                "right", "end", "decimal" -> TabKind.RIGHT
                "clear" -> TabKind.CLEAR
                "bar" -> return null
                else -> TabKind.LEFT
            }
        val leader =
            when (element.attr("leader")) {
                "dot" -> '.'
                "middleDot" -> '\u00B7'
                "hyphen" -> '-'
                "underscore", "heavy" -> '_'
                else -> null
            }
        return TabStop(position, kind, leader)
    }

    fun borders(element: Element?): Borders {
        fun side(vararg names: String): Border? {
            val side = names.firstNotNullOfOrNull { element?.child(it) } ?: return null
            if (side.attr("val") in setOf("nil", "none")) return Border(0f, 0)
            // Stored in eighths of a point.
            val width = (side.attr("sz")?.toFloatOrNull() ?: 4f) / 8f
            return Border(width.coerceIn(0.25f, 6f), parseColor(side.attr("color")) ?: BLACK)
        }
        return Borders(
            top = side("top"),
            bottom = side("bottom"),
            left = side("left", "start"),
            right = side("right", "end"),
            insideH = side("insideH"),
            insideV = side("insideV"),
        )
    }

    fun background(shading: Element?): Int? =
        if (shading?.attr("val") == "solid") {
            parseColor(shading.attr("color")) ?: BLACK
        } else {
            parseColor(shading?.attr("fill"))
        }

    companion object {
        const val BLACK = 0xFF shl 24

        /** What Word uses for spacing carried over from web pages. */
        private const val AUTO_SPACING = 14f

        private val highlights =
            mapOf(
                "yellow" to 0xFFFF00,
                "green" to 0x00FF00,
                "cyan" to 0x00FFFF,
                "magenta" to 0xFF00FF,
                "blue" to 0x0000FF,
                "red" to 0xFF0000,
                "darkBlue" to 0x000080,
                "darkCyan" to 0x008080,
                "darkGreen" to 0x008000,
                "darkMagenta" to 0x800080,
                "darkRed" to 0x800000,
                "darkYellow" to 0x808000,
                "darkGray" to 0x808080,
                "lightGray" to 0xC0C0C0,
                "black" to 0x000000,
                "white" to 0xFFFFFF,
            ).mapValues { it.value or BLACK }
    }
}
