package com.tk.quicksearch.search.fileConversion.docx

/** All lengths are in points. Null means "not set here", so the value comes from the style below. */
internal data class RunProps(
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strike: Boolean? = null,
    val size: Float? = null,
    /** [AUTO_COLOR] is black, or white on a dark background. */
    val color: Int? = null,
    /** 0 is no background. */
    val background: Int? = null,
    val font: String? = null,
    /** 1 for superscript, -1 for subscript, 0 for neither. */
    val vertical: Int? = null,
    val caps: Boolean? = null,
    val smallCaps: Boolean? = null,
    val hidden: Boolean? = null,
    val letterSpacing: Float? = null,
) {
    fun over(base: RunProps) =
        RunProps(
            bold = bold ?: base.bold,
            italic = italic ?: base.italic,
            underline = underline ?: base.underline,
            strike = strike ?: base.strike,
            size = size ?: base.size,
            color = color ?: base.color,
            background = background ?: base.background,
            font = font ?: base.font,
            vertical = vertical ?: base.vertical,
            caps = caps ?: base.caps,
            smallCaps = smallCaps ?: base.smallCaps,
            hidden = hidden ?: base.hidden,
            letterSpacing = letterSpacing ?: base.letterSpacing,
        )

    companion object {
        const val AUTO_COLOR = 1
    }
}

internal enum class ParagraphAlign { START, CENTER, END, JUSTIFY }

internal enum class LineRule { AUTO, EXACT, AT_LEAST }

/** With [LineRule.AUTO], [value] is a multiple of the font's own line height. */
internal data class LineSpacing(val value: Float, val rule: LineRule)

internal enum class TabKind { LEFT, CENTER, RIGHT, CLEAR }

internal data class TabStop(val position: Float, val kind: TabKind, val leader: Char?)

internal data class Border(val width: Float, val color: Int)

/** A null side isn't set; a side with no width is set to nothing. */
internal data class Borders(
    val top: Border? = null,
    val bottom: Border? = null,
    val left: Border? = null,
    val right: Border? = null,
    val insideH: Border? = null,
    val insideV: Border? = null,
) {
    fun over(base: Borders) =
        Borders(
            top ?: base.top,
            bottom ?: base.bottom,
            left ?: base.left,
            right ?: base.right,
            insideH ?: base.insideH,
            insideV ?: base.insideV,
        )
}

internal data class ParagraphProps(
    val align: ParagraphAlign? = null,
    val before: Float? = null,
    val after: Float? = null,
    val line: LineSpacing? = null,
    val left: Float? = null,
    val right: Float? = null,
    /** Negative for a hanging indent. */
    val firstLine: Float? = null,
    val numId: String? = null,
    val numLevel: Int? = null,
    val keepNext: Boolean? = null,
    val keepLines: Boolean? = null,
    val pageBreakBefore: Boolean? = null,
    val contextualSpacing: Boolean? = null,
    val rtl: Boolean? = null,
    val background: Int? = null,
    val borders: Borders? = null,
    val tabs: List<TabStop> = emptyList(),
) {
    fun over(base: ParagraphProps) =
        ParagraphProps(
            align = align ?: base.align,
            before = before ?: base.before,
            after = after ?: base.after,
            line = line ?: base.line,
            left = left ?: base.left,
            right = right ?: base.right,
            firstLine = firstLine ?: base.firstLine,
            numId = numId ?: base.numId,
            numLevel = numLevel ?: base.numLevel,
            keepNext = keepNext ?: base.keepNext,
            keepLines = keepLines ?: base.keepLines,
            pageBreakBefore = pageBreakBefore ?: base.pageBreakBefore,
            contextualSpacing = contextualSpacing ?: base.contextualSpacing,
            rtl = rtl ?: base.rtl,
            background = background ?: base.background,
            borders = borders?.over(base.borders ?: Borders()) ?: base.borders,
            tabs =
                if (tabs.isEmpty()) {
                    base.tabs
                } else {
                    (base.tabs.filter { old -> tabs.none { it.position == old.position } } + tabs).sortedBy { it.position }
                },
        )
}

/** Where a floating image sits. A null offset with a null alignment is where its paragraph is. */
internal data class FloatPosition(
    val fromPageX: Boolean,
    val fromPageY: Boolean,
    val fromParagraphY: Boolean,
    val x: Float?,
    val y: Float?,
    val alignX: String?,
    val alignY: String?,
    val behindText: Boolean,
)

internal data class DocxImage(
    /** The image's path in the package. */
    val part: String,
    val width: Float,
    val height: Float,
    /** Fractions cut off the left, top, right and bottom. */
    val crop: List<Float>? = null,
    /** Clockwise, in degrees. */
    val rotation: Float = 0f,
    val position: FloatPosition? = null,
)

internal sealed interface Inline {
    data class Text(val text: String, val props: RunProps) : Inline

    data class Tab(
        val props: RunProps,
        /** The space after a list's bullet or number. */
        val isMarker: Boolean = false,
    ) : Inline

    data object LineBreak : Inline

    data class PageBreak(val columnOnly: Boolean) : Inline

    /** The page number, or the page count when [total]. */
    data class PageNumber(val total: Boolean, val props: RunProps) : Inline

    data class Image(val image: DocxImage) : Inline
}

internal sealed interface Block {
    data class Paragraph(
        val props: ParagraphProps,
        val styleId: String?,
        val inlines: List<Inline>,
        /** What an empty paragraph's height comes from. */
        val markProps: RunProps,
    ) : Block

    data class Break(val columnOnly: Boolean) : Block

    data class Table(
        val columnWidths: List<Float>,
        /** Columns widen for words that don't fit, as Word does unless told not to. */
        val fitsWords: Boolean,
        val align: ParagraphAlign,
        val indent: Float,
        /** Columns run from right to left. */
        val rtl: Boolean,
        val rows: List<TableRow>,
    ) : Block
}

internal data class TableRow(
    val cells: List<TableCell>,
    val height: Float?,
    val exactHeight: Boolean,
    val isHeader: Boolean,
    val canSplit: Boolean,
    /** Grid columns left empty before the first cell. */
    val skipBefore: Int,
)

internal enum class VerticalMerge { NONE, START, CONTINUE }

internal enum class CellAlign { TOP, CENTER, BOTTOM }

internal data class Insets(val left: Float, val top: Float, val right: Float, val bottom: Float)

internal data class TableCell(
    val blocks: List<Block>,
    val span: Int,
    val merge: VerticalMerge,
    val background: Int?,
    val borders: Borders,
    val padding: Insets,
    val align: CellAlign,
)

internal data class HeaderFooter(
    val default: List<Block>? = null,
    val first: List<Block>? = null,
    val even: List<Block>? = null,
)

internal data class SectionProps(
    val pageWidth: Float = 612f,
    val pageHeight: Float = 792f,
    val margins: Insets = Insets(72f, 72f, 72f, 72f),
    val headerDistance: Float = 36f,
    val footerDistance: Float = 36f,
    /** The width of each column and the space after it. Empty for a single column. */
    val columns: List<Pair<Float, Float>> = emptyList(),
    val continuous: Boolean = false,
    val differentFirstPage: Boolean = false,
    val firstPageNumber: Int? = null,
    val pageNumberFormat: String = "decimal",
    val headers: HeaderFooter = HeaderFooter(),
    val footers: HeaderFooter = HeaderFooter(),
)

internal data class DocxSection(val props: SectionProps, val blocks: List<Block>)

internal data class DocxDocument(
    val sections: List<DocxSection>,
    val differentEvenPages: Boolean,
    val defaultTab: Float,
)
