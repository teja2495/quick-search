package com.tk.quicksearch.search.fileConversion.docx

import java.io.IOException
import org.w3c.dom.Element

/** Reads a document into blocks with their formatting worked out, ready to be laid out. */
internal class DocxReader(private val docx: DocxPackage) {
    private val styles =
        DocxStyles(
            docx.mainRelated("styles")?.let(docx::xml),
            docx.mainRelated("theme")?.let(docx::xml),
        )
    private val numbering = DocxNumbering(docx.mainRelated("numbering")?.let(docx::xml), styles)
    private val settings = docx.mainRelated("settings")?.let(docx::xml)

    private val sections = ArrayList<DocxSection>()
    private var headers = HeaderFooter()
    private var footers = HeaderFooter()
    private val notes = ArrayList<Note>()

    private class Note(val number: Int, val element: Element, val part: String)

    fun read(): DocxDocument {
        val main = docx.mainPart
        val body = docx.xml(main)?.child("body") ?: throw IOException("Not a Word document")
        val blocks = ArrayList<Block>()
        val reader = BodyReader(main)
        body.children().forEach { element ->
            if (element.simpleName == "sectPr") return@forEach
            blocks += reader.blocks(element, CellFormat())
            element.child("pPr")?.child("sectPr")?.let { section ->
                sections += DocxSection(sectionProps(section, main), blocks.toList())
                blocks.clear()
            }
        }
        blocks += noteBlocks()
        sections += DocxSection(body.child("sectPr")?.let { sectionProps(it, main) } ?: SectionProps(), blocks)
        return DocxDocument(
            sections = sections,
            differentEvenPages = settings?.toggle("evenAndOddHeaders") == true,
            defaultTab = parseLength(settings?.childVal("defaultTabStop"))?.takeIf { it > 1f } ?: 36f,
        )
    }

    /** Footnotes and endnotes, which all go at the end of the document. */
    private fun noteBlocks(): List<Block> {
        if (notes.isEmpty()) return emptyList()
        val rule =
            Block.Paragraph(
                ParagraphProps(before = 12f, after = 4f, borders = Borders(top = Border(0.5f, DocxStyles.BLACK))),
                null,
                emptyList(),
                RunProps(size = 4f),
            )
        // Reading a note can't add another one, as notes don't have notes.
        return listOf(rule) +
            notes.toList().flatMap { note ->
                val reader = BodyReader(note.part, note.number)
                note.element.children().flatMap { reader.blocks(it, CellFormat()) }
            }
    }

    private fun sectionProps(
        element: Element,
        part: String,
    ): SectionProps {
        val size = element.child("pgSz")
        val margin = element.child("pgMar")
        val defaults = SectionProps()
        val references = element.children().filter { it.simpleName == "headerReference" || it.simpleName == "footerReference" }
        references.forEach { reference ->
            val target = docx.target(part, reference.attr("id")) ?: return@forEach
            val blocks = docx.xml(target)?.children().orEmpty().let { children ->
                val reader = BodyReader(target)
                children.flatMap { reader.blocks(it, CellFormat()) }
            }
            // A section without its own header keeps the one before it.
            if (reference.simpleName == "headerReference") {
                headers = headers.with(reference.attr("type"), blocks)
            } else {
                footers = footers.with(reference.attr("type"), blocks)
            }
        }
        val pageWidth = size?.length("w")?.takeIf { it >= MIN_PAGE } ?: defaults.pageWidth
        val pageHeight = size?.length("h")?.takeIf { it >= MIN_PAGE } ?: defaults.pageHeight
        val gutter = margin?.length("gutter") ?: 0f
        val margins =
            Insets(
                left = (margin?.length("left") ?: 72f).coerceAtLeast(0f) + gutter,
                // Negative margins let the header overlap the text.
                top = kotlin.math.abs(margin?.length("top") ?: 72f),
                right = (margin?.length("right") ?: 72f).coerceAtLeast(0f),
                bottom = kotlin.math.abs(margin?.length("bottom") ?: 72f),
            )
        val fits = margins.left + margins.right < pageWidth - MIN_PAGE / 2 && margins.top + margins.bottom < pageHeight - MIN_PAGE / 2
        val usedMargins = if (fits) margins else Insets(36f, 36f, 36f, 36f)
        val numbers = element.child("pgNumType")
        return SectionProps(
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            margins = usedMargins,
            headerDistance = margin?.length("header") ?: 36f,
            footerDistance = margin?.length("footer") ?: 36f,
            columns = columns(element.child("cols"), pageWidth - usedMargins.left - usedMargins.right),
            continuous = element.childVal("type") == "continuous",
            differentFirstPage = element.toggle("titlePg") == true,
            firstPageNumber = numbers?.attr("start")?.toIntOrNull(),
            pageNumberFormat = numbers?.attr("fmt") ?: "decimal",
            headers = headers,
            footers = footers,
        )
    }

    private fun HeaderFooter.with(
        type: String?,
        blocks: List<Block>,
    ) = when (type) {
        "first" -> copy(first = blocks)
        "even" -> copy(even = blocks)
        else -> copy(default = blocks)
    }

    private fun columns(
        element: Element?,
        contentWidth: Float,
    ): List<Pair<Float, Float>> {
        val count = element?.attr("num")?.toIntOrNull() ?: element?.children()?.size ?: 1
        if (element == null || count !in 2..MAX_COLUMNS) return emptyList()
        val own = element.children().mapNotNull { column -> column.length("w")?.let { it to (column.length("space") ?: 0f) } }
        val space = element.length("space") ?: 36f
        val width = (contentWidth - space * (count - 1)) / count
        val columns =
            if (element.attr("equalWidth")?.let(::isOn) == false && own.size == count) own else List(count) { width to space }
        return columns.takeIf { all -> all.all { it.first >= MIN_COLUMN } }.orEmpty()
    }

    /** What a table passes down to the paragraphs in one of its cells. */
    private class CellFormat(
        val run: RunProps = RunProps(),
        val paragraph: ParagraphProps = ParagraphProps(),
        val background: Int? = null,
    )

    /** Reads the blocks of one part, as fields can run across paragraphs and image ids belong to a part. */
    private inner class BodyReader(
        private val part: String,
        private val noteNumber: Int? = null,
    ) {
        private inner class Field {
            var instruction = ""
            var showsResult = false
            val name get() = instruction.trim().substringBefore(' ').uppercase(java.util.Locale.ROOT)
        }

        private val fields = ArrayList<Field>()

        fun blocks(
            element: Element,
            format: CellFormat,
        ): List<Block> =
            when (element.simpleName) {
                "p" -> paragraph(element, format)
                "tbl" -> listOfNotNull(table(element, format))
                "sdt" -> element.child("sdtContent")?.children().orEmpty().flatMap { blocks(it, format) }
                "customXml", "ins", "moveTo", "smartTag" -> element.children().flatMap { blocks(it, format) }
                "AlternateContent" -> alternative(element)?.children().orEmpty().flatMap { blocks(it, format) }
                else -> emptyList()
            }

        private fun paragraph(
            element: Element,
            format: CellFormat,
        ): List<Block> {
            val own = element.child("pPr")
            val styleId = own?.childVal("pStyle") ?: styles.defaultParagraphStyle
            val direct = styles.paragraphProps(own)
            val styled = styles.paragraph(styleId)
            val unlisted = direct.over(styled)
            val numId = unlisted.numId?.takeIf { it != "0" }
            val levelIndex = numbering.levelIndex(numId, unlisted.numLevel, styleId)
            val level = numbering.level(numId, levelIndex)
            val base = format.paragraph.over(styles.defaultParagraph)
            val props =
                if (level == null) {
                    unlisted.over(base)
                } else if (direct.numId != null) {
                    direct.over(level.paragraph).over(styled).over(base)
                } else {
                    // The style that picked the list also has the last word on its indent.
                    direct.over(styled).over(level.paragraph).over(base)
                }
            val baseRun = styles.run(styleId).over(format.run).over(styles.defaultRun)
            val markRun = styles.runProps(own?.child("rPr")).over(baseRun)
            val runs = RunReader(baseRun, format, props.background ?: format.background)

            if (numId != null && level != null) {
                val marker = numbering.next(numId, levelIndex)
                if (marker.isNotEmpty()) {
                    val markerProps = level.run.over(markRun.copy(underline = false, background = 0, vertical = 0))
                    runs.inlines += Inline.Text(marker, runs.visible(markerProps.copy(font = markerProps.font.takeUnless(::isSymbolFont))))
                    when (level.suffix) {
                        "tab" -> runs.inlines += Inline.Tab(markerProps, isMarker = true)
                        "space" -> runs.inlines += Inline.Text(" ", markerProps)
                    }
                }
            }
            runs.readAll(element)
            val paragraph = Block.Paragraph(props, styleId, runs.inlines, runs.visible(markRun))
            // A paragraph that only holds a picture or a text box doesn't need a line of its own.
            val onlyAnchors = runs.inlines.isEmpty() && (runs.pictures.isNotEmpty() || runs.boxes.isNotEmpty())
            return runs.pictures + (if (onlyAnchors) emptyList() else split(paragraph)) + runs.boxes
        }

        /** Page breaks sit inside paragraphs, but are laid out between them. */
        private fun split(paragraph: Block.Paragraph): List<Block> {
            if (paragraph.inlines.none { it is Inline.PageBreak }) return listOf(paragraph)
            val result = ArrayList<Block>()
            var rest = paragraph.inlines
            var props = paragraph.props
            while (true) {
                val at = rest.indexOfFirst { it is Inline.PageBreak }
                val inlines = if (at < 0) rest else rest.take(at)
                if (inlines.isNotEmpty()) result += paragraph.copy(props = props, inlines = inlines)
                if (at < 0) return result
                result += Block.Break((rest[at] as Inline.PageBreak).columnOnly)
                rest = rest.drop(at + 1)
                props = props.copy(before = 0f, pageBreakBefore = false, firstLine = 0f)
            }
        }

        /** Word writes newer content along with a fallback for older versions. */
        private fun alternative(element: Element): Element? {
            val choice = element.child("Choice")
            val fallback = element.child("Fallback")
            // Charts and such can't be drawn, but may come with a picture.
            val canDraw = choice != null && listOf("blip", "txbxContent", "t").any { choice.descendants(it).any() }
            return if (canDraw || fallback == null) choice else fallback
        }

        private inner class RunReader(
            private val base: RunProps,
            private val format: CellFormat,
            private val background: Int?,
        ) {
            val inlines = ArrayList<Inline>()

            /** Pictures that text wraps around, which get their own line above the paragraph. */
            val pictures = ArrayList<Block>()

            /** Text boxes, which follow the paragraph they are attached to. */
            val boxes = ArrayList<Block>()

            fun readAll(parent: Element) = parent.children().forEach(::read)

            private fun read(element: Element) {
                when (element.simpleName) {
                    "r" -> run(element)
                    "hyperlink", "ins", "moveTo", "smartTag", "customXml", "dir", "bdo" -> readAll(element)
                    "sdt" -> element.child("sdtContent")?.let(::readAll)
                    "fldSimple" -> {
                        val field = Field().apply { instruction = element.attr("instr").orEmpty() }
                        if (!pageField(field, base)) readAll(element)
                    }
                    "AlternateContent" -> alternative(element)?.let(::readAll)
                    "oMath", "oMathPara" -> inlines += DocxMath(visible(base)).read(element)
                }
            }

            private fun run(element: Element) {
                val own = element.child("rPr")
                val styleRun = own?.childVal("rStyle")?.let(styles::run) ?: RunProps()
                val props = visible(styles.runProps(own).over(styleRun).over(base))
                if (props.hidden == true) {
                    // A hidden field still has to be tracked.
                    element.children().filter { it.simpleName in setOf("fldChar", "instrText") }.forEach { content(it, props) }
                } else {
                    element.children().forEach { content(it, props) }
                }
            }

            fun visible(props: RunProps): RunProps {
                if (props.color != null && props.color != RunProps.AUTO_COLOR) return props
                val behind = props.background?.takeIf { it != 0 } ?: background
                return props.copy(color = if (behind != null && isDark(behind)) WHITE else DocxStyles.BLACK)
            }

            private fun content(
                element: Element,
                props: RunProps,
            ) {
                when (element.simpleName) {
                    "fldChar" -> fieldChar(element, props)
                    "instrText" -> fields.lastOrNull()?.let { it.instruction += element.textContent }
                }
                // What is before a field's result is its code.
                if (fields.any { !it.showsResult }) return
                when (element.simpleName) {
                    "t" -> text(element.textContent.replace('\n', ' '), props)
                    "tab", "ptab" -> inlines += Inline.Tab(props)
                    "br" ->
                        inlines +=
                            when (element.attr("type")) {
                                "page" -> Inline.PageBreak(columnOnly = false)
                                "column" -> Inline.PageBreak(columnOnly = true)
                                else -> Inline.LineBreak
                            }
                    "cr" -> inlines += Inline.LineBreak
                    "noBreakHyphen" -> text("\u2011", props)
                    "softHyphen" -> text("\u00AD", props)
                    "sym" -> {
                        val char = element.attr("char")?.toIntOrNull(16)?.toChar() ?: return
                        inlines += Inline.Text(DocxSymbols.map(char.toString(), element.attr("font")), props.copy(font = null))
                    }
                    "drawing" -> drawing(element)
                    "pict", "object" -> legacyPicture(element)
                    "AlternateContent" -> alternative(element)?.children().orEmpty().forEach { content(it, props) }
                    "footnoteReference" -> note(element, "footnote", props)
                    "endnoteReference" -> note(element, "endnote", props)
                    "footnoteRef", "endnoteRef" -> noteNumber?.let { text(it.toString(), props) }
                }
            }

            private fun text(
                text: String,
                props: RunProps,
            ) {
                if (text.isEmpty()) return
                val mapped = DocxSymbols.map(text, props.font)
                inlines += Inline.Text(mapped, if (isSymbolFont(props.font)) props.copy(font = null) else props)
            }

            private fun fieldChar(
                element: Element,
                props: RunProps,
            ) {
                when (element.attr("fldCharType")) {
                    "begin" -> fields += Field()
                    "separate" -> fields.lastOrNull()?.let { it.showsResult = it.name !in pageFields }
                    "end" -> {
                        val field = fields.removeLastOrNull() ?: return
                        if (fields.all { it.showsResult }) pageField(field, props)
                    }
                }
            }

            /** Page numbers are written out again, as the pages differ from Word's. */
            private fun pageField(
                field: Field,
                props: RunProps,
            ): Boolean {
                if (field.name !in pageFields) return false
                inlines += Inline.PageNumber(total = field.name != "PAGE", props = visible(props))
                return true
            }

            private fun note(
                reference: Element,
                type: String,
                props: RunProps,
            ) {
                val id = reference.attr("id") ?: return
                val notePart = docx.mainRelated("${type}s") ?: return
                val element =
                    noteElements.getOrPut(notePart) { docx.xml(notePart)?.children().orEmpty() }.firstOrNull { it.attr("id") == id }
                        ?: return
                val number = notes.size + 1
                notes += Note(number, element, notePart)
                text(number.toString(), props.copy(vertical = 1))
            }

            private fun drawing(element: Element) {
                val frame = element.child("inline") ?: element.child("anchor") ?: return
                val extent = frame.child("extent")
                val pictures = frame.descendants("pic").filterNot { it.isInTextBox(frame) }.toList()
                pictures.forEach { picture ->
                    val blip = picture.descendants("blip").firstOrNull() ?: return@forEach
                    val target = docx.target(part, blip.attr("embed")) ?: return@forEach
                    // A picture in a group has its own size.
                    val size = if (pictures.size == 1) extent else picture.descendants("ext").firstOrNull { it.attr("cx") != null }
                    val width = emu(size?.attr("cx")) ?: return@forEach
                    val height = emu(size?.attr("cy")) ?: return@forEach
                    val crop =
                        picture.descendants("srcRect").firstOrNull()?.let { rect ->
                            listOf("l", "t", "r", "b").map { side -> (rect.attr(side)?.toFloatOrNull() ?: 0f) / 100_000f }
                        }?.takeIf { sides -> sides.any { it > 0f } && sides[0] + sides[2] < 0.95f && sides[1] + sides[3] < 0.95f }
                    // Stored in 60,000ths of a degree.
                    val rotation = (picture.descendants("xfrm").firstOrNull()?.attr("rot")?.toFloatOrNull() ?: 0f) / 60_000f
                    val isAnchored = frame.simpleName == "anchor" && pictures.size == 1
                    val position = if (isAnchored) floatPosition(frame) else null
                    val image = Inline.Image(DocxImage(target, width, height, crop, rotation, position))
                    if (isAnchored && position == null) pictures(frame, image) else inlines += image
                }
                textBoxes(frame)
            }

            private fun pictures(
                anchor: Element,
                image: Inline.Image,
            ) {
                val horizontal = anchor.child("positionH")
                val align =
                    when (horizontal?.child("align")?.textContent?.trim()) {
                        "center" -> ParagraphAlign.CENTER
                        "right", "outside" -> ParagraphAlign.END
                        else -> ParagraphAlign.START
                    }
                val offset = horizontal?.child("posOffset")?.textContent?.trim()?.toFloatOrNull()?.div(EMU_PER_POINT)
                val left = offset?.takeIf { it > 0f && horizontal.attr("relativeFrom") != "page" }
                pictures +=
                    Block.Paragraph(ParagraphProps(align = align, left = left, after = 4f, keepNext = true), null, listOf(image), base)
            }

            /** Only pictures in front of or behind the text float. */
            private fun floatPosition(anchor: Element): FloatPosition? {
                val behind = anchor.attr("behindDoc")?.let(::isOn) == true
                if (!behind && anchor.child("wrapNone") == null) return null
                val horizontal = anchor.child("positionH")
                val vertical = anchor.child("positionV")
                return FloatPosition(
                    fromPageX = horizontal?.attr("relativeFrom") == "page",
                    fromPageY = vertical?.attr("relativeFrom") == "page",
                    fromParagraphY = vertical?.attr("relativeFrom") in setOf("paragraph", "line"),
                    x = horizontal?.child("posOffset")?.textContent?.trim()?.toFloatOrNull()?.div(EMU_PER_POINT),
                    y = vertical?.child("posOffset")?.textContent?.trim()?.toFloatOrNull()?.div(EMU_PER_POINT),
                    alignX = horizontal?.child("align")?.textContent?.trim(),
                    alignY = vertical?.child("align")?.textContent?.trim(),
                    behindText = behind,
                )
            }

            /** Pictures from old versions of Word, and previews of embedded files. */
            private fun legacyPicture(element: Element) {
                element.descendants("imagedata").forEach { data ->
                    val target = docx.target(part, data.attr("id")) ?: return@forEach
                    val style = (data.parentNode as? Element)?.attr("style").orEmpty()
                    val sizes =
                        style.split(';').associate { it.substringBefore(':').trim() to it.substringAfter(':', "").trim() }
                    val width = parseLength(sizes["width"]) ?: return@forEach
                    val height = parseLength(sizes["height"]) ?: return@forEach
                    if (width > 0f && height > 0f) inlines += Inline.Image(DocxImage(target, width, height))
                }
                textBoxes(element)
            }

            private fun textBoxes(element: Element) {
                element.descendants("txbxContent").forEach { box ->
                    // A box inside this one is read along with it.
                    if (!box.isInTextBox(element)) box.children().forEach { boxes += readable(blocks(it, format)) }
                }
            }
        }

        /** A text box's shape isn't drawn, so light text meant for a dark one wouldn't show. */
        private fun readable(blocks: List<Block>): List<Block> =
            blocks.map { block ->
                when {
                    block is Block.Paragraph && block.props.background == null ->
                        block.copy(
                            inlines =
                                block.inlines.map { inline ->
                                    if (inline is Inline.Text && inline.props.background.let { it == null || it == 0 } && isLight(inline.props.color)) {
                                        inline.copy(props = inline.props.copy(color = DocxStyles.BLACK))
                                    } else {
                                        inline
                                    }
                                },
                        )
                    block is Block.Table ->
                        block.copy(
                            rows =
                                block.rows.map { row ->
                                    row.copy(cells = row.cells.map { if (it.background == null) it.copy(blocks = readable(it.blocks)) else it })
                                },
                        )
                    else -> block
                }
            }

        private fun table(
            element: Element,
            outer: CellFormat,
        ): Block.Table? {
            val rowElements = rows(element)
            if (rowElements.isEmpty()) return null
            val props = element.child("tblPr")
            val style = styles.table(props?.childVal("tblStyle") ?: styles.defaultTableStyle)
            val borders = styles.borders(props?.child("tblBorders")).over(style.borders)
            val tablePadding = padding(props?.child("tblCellMar"), padding(style.padding, Insets(5.4f, 0f, 5.4f, 0f)))
            val look = TableLook(props?.child("tblLook"))

            val grid = element.child("tblGrid")?.children().orEmpty().filter { it.simpleName == "gridCol" }.map { it.length("w") ?: 0f }
            val cellElements = rowElements.map(::cells)
            val spans = cellElements.map { row -> row.map { it.child("tcPr")?.childVal("gridSpan")?.toIntOrNull()?.coerceIn(1, MAX_SPAN) ?: 1 } }
            val skips = rowElements.map { it.child("trPr")?.childVal("gridBefore")?.toIntOrNull()?.coerceIn(0, MAX_SPAN) ?: 0 }
            val columnCount = maxOf(1, spans.indices.maxOf { skips[it] + spans[it].sum() })
            val conditions = TableConditions(style, look, rowElements.size, columnCount)

            val rows =
                rowElements.mapIndexed { rowIndex, row ->
                    val rowProps = row.child("trPr")
                    val height = rowProps?.child("trHeight")
                    var column = skips[rowIndex]
                    TableRow(
                        cells =
                            cellElements[rowIndex].mapIndexed { index, cell ->
                                val span = spans[rowIndex][index]
                                val start = column
                                column += span
                                val matching = conditions.at(rowIndex, start, span)
                                val cellProps = cell.child("tcPr")
                                val shading = cellProps?.child("shd")
                                val background =
                                    if (shading != null) {
                                        styles.background(shading)
                                    } else {
                                        matching.firstNotNullOfOrNull { it.background } ?: style.background ?: outer.background
                                    }
                                val format =
                                    CellFormat(
                                        run = matching.asReversed().fold(style.run) { base, it -> it.run.over(base) },
                                        paragraph = matching.asReversed().fold(style.paragraph) { base, it -> it.paragraph.over(base) },
                                        background = background,
                                    )
                                val edges =
                                    Borders(
                                        top = if (rowIndex == 0) borders.top else borders.insideH,
                                        bottom = if (rowIndex == rowElements.lastIndex) borders.bottom else borders.insideH,
                                        left = if (start == 0) borders.left else borders.insideV,
                                        right = if (start + span >= columnCount) borders.right else borders.insideV,
                                    )
                                TableCell(
                                    blocks = cell.children().flatMap { blocks(it, format) },
                                    span = span,
                                    merge =
                                        cellProps?.child("vMerge")?.let {
                                            if (it.attr("val") == "restart") VerticalMerge.START else VerticalMerge.CONTINUE
                                        } ?: VerticalMerge.NONE,
                                    background = background,
                                    borders =
                                        styles.borders(cellProps?.child("tcBorders"))
                                            .over(matching.asReversed().fold(edges) { base, it -> it.borders.over(base) }),
                                    padding = padding(cellProps?.child("tcMar"), tablePadding),
                                    align =
                                        when (cellProps?.childVal("vAlign")) {
                                            "center" -> CellAlign.CENTER
                                            "bottom" -> CellAlign.BOTTOM
                                            else -> CellAlign.TOP
                                        },
                                )
                            },
                        height = parseLength(height?.attr("val")),
                        exactHeight = height?.attr("hRule") == "exact",
                        isHeader = rowProps?.toggle("tblHeader") == true,
                        canSplit = rowProps?.toggle("cantSplit") != true,
                        skipBefore = skips[rowIndex],
                    )
                }
            return Block.Table(
                columnWidths = columnWidths(grid, columnCount, cellElements, spans, skips),
                fitsWords = props?.child("tblLayout")?.attr("type") != "fixed",
                align =
                    when (props?.childVal("jc")) {
                        "center" -> ParagraphAlign.CENTER
                        "right", "end" -> ParagraphAlign.END
                        else -> ParagraphAlign.START
                    },
                indent = props?.child("tblInd")?.takeIf { it.attr("type") != "pct" }?.length("w") ?: 0f,
                rtl = props?.toggle("bidiVisual") == true,
                rows = rows,
            )
        }

        private fun rows(element: Element): List<Element> =
            element.children().flatMap {
                when (it.simpleName) {
                    "tr" -> if (it.child("trPr")?.child("del") == null) listOf(it) else emptyList()
                    "sdt" -> it.child("sdtContent")?.let(::rows).orEmpty()
                    "customXml", "ins" -> rows(it)
                    else -> emptyList()
                }
            }

        private fun cells(row: Element): List<Element> =
            row.children().flatMap {
                when (it.simpleName) {
                    "tc" -> listOf(it)
                    "sdt" -> it.child("sdtContent")?.let(::cells).orEmpty()
                    "customXml" -> cells(it)
                    else -> emptyList()
                }
            }

        /** The saved grid, or the cells' own widths when a program left the grid out. */
        private fun columnWidths(
            grid: List<Float>,
            count: Int,
            cells: List<List<Element>>,
            spans: List<List<Int>>,
            skips: List<Int>,
        ): List<Float> {
            if (grid.size >= count && grid.all { it > 0f }) return grid
            val widths = FloatArray(count)
            cells.forEachIndexed { row, rowCells ->
                var column = skips[row]
                rowCells.forEachIndexed { index, cell ->
                    val span = spans[row][index]
                    val width = cell.child("tcPr")?.child("tcW")?.takeIf { it.attr("type") == "dxa" }?.length("w") ?: 0f
                    for (at in column until column + span) if (at < count) widths[at] = maxOf(widths[at], width / span)
                    column += span
                }
            }
            // No widths at all: an even split of whatever room there is.
            return if (widths.all { it > 0f }) widths.toList() else List(count) { 0f }
        }

        private fun padding(
            element: Element?,
            base: Insets,
        ): Insets {
            fun side(vararg names: String) = names.firstNotNullOfOrNull { element?.child(it) }?.length("w")
            return Insets(
                left = side("left", "start") ?: base.left,
                top = side("top") ?: base.top,
                right = side("right", "end") ?: base.right,
                bottom = side("bottom") ?: base.bottom,
            )
        }
    }

    private val noteElements = HashMap<String, List<Element>>()

    /** Which parts of a table's style the table has turned on. */
    private class TableLook(element: Element?) {
        private val bits = element?.attr("val")?.toIntOrNull(16) ?: 0x04A0
        private val source = element

        private fun on(
            name: String,
            bit: Int,
        ) = source?.attr(name)?.let(::isOn) ?: (bits and bit != 0)

        val firstRow = on("firstRow", 0x20)
        val lastRow = on("lastRow", 0x40)
        val firstColumn = on("firstColumn", 0x80)
        val lastColumn = on("lastColumn", 0x100)
        val rowBands = !on("noHBand", 0x200)
        val columnBands = !on("noVBand", 0x400)
    }

    private class TableConditions(
        private val style: DocxStyles.TableStyle,
        private val look: TableLook,
        private val rowCount: Int,
        private val columnCount: Int,
    ) {
        /** The conditional formatting of a cell, strongest first. */
        fun at(
            row: Int,
            column: Int,
            span: Int,
        ): List<DocxStyles.Conditional> {
            if (style.conditions.isEmpty()) return emptyList()
            val firstRow = look.firstRow && row == 0
            val lastRow = look.lastRow && row == rowCount - 1
            val firstColumn = look.firstColumn && column == 0
            val lastColumn = look.lastColumn && column + span >= columnCount
            val names = ArrayList<String>()
            if (firstRow && firstColumn) names += "nwCell"
            if (firstRow && lastColumn) names += "neCell"
            if (lastRow && firstColumn) names += "swCell"
            if (lastRow && lastColumn) names += "seCell"
            if (firstRow) names += "firstRow"
            if (lastRow) names += "lastRow"
            if (firstColumn) names += "firstCol"
            if (lastColumn) names += "lastCol"
            if (look.rowBands && !firstRow && !lastRow) {
                names += if ((row - (if (look.firstRow) 1 else 0)) % 2 == 0) "band1Horz" else "band2Horz"
            }
            if (look.columnBands && !firstColumn && !lastColumn) {
                names += if ((column - (if (look.firstColumn) 1 else 0)) % 2 == 0) "band1Vert" else "band2Vert"
            }
            names += "wholeTable"
            return names.mapNotNull { style.conditions[it] }
        }
    }

    private companion object {
        const val EMU_PER_POINT = 12_700f
        const val WHITE = -1
        const val MIN_PAGE = 72f
        const val MIN_COLUMN = 36f
        const val MAX_COLUMNS = 12
        const val MAX_SPAN = 63
        val pageFields = setOf("PAGE", "NUMPAGES", "SECTIONPAGES")

        fun emu(value: String?): Float? = value?.toFloatOrNull()?.div(EMU_PER_POINT)?.takeIf { it > 0f }

        fun Element.isInTextBox(root: Element): Boolean =
            generateSequence(parentNode) { it.parentNode }.takeWhile { it !== root }.any { it.simpleName == "txbxContent" }

        fun isSymbolFont(font: String?): Boolean =
            font != null && (font.startsWith("Wingdings", ignoreCase = true) || font.equals("Symbol", ignoreCase = true))

        fun isDark(color: Int): Boolean = brightness(color) < 100

        fun isLight(color: Int?): Boolean = color != null && brightness(color) > 215

        /** From 0 to 255. */
        fun brightness(color: Int): Int = ((color shr 16 and 0xFF) * 299 + (color shr 8 and 0xFF) * 587 + (color and 0xFF) * 114) / 1000
    }
}
