package com.tk.quicksearch.search.fileConversion.docx

/** Lays out paragraphs and tables to a width, as slices that can then be put on pages. */
internal class DocxBlocks(
    private val text: DocxText,
    private val page: PageInfo,
    private val checkActive: () -> Unit,
) {
    fun slices(
        blocks: List<Block>,
        width: Float,
        /** The tallest an image can be. */
        maxHeight: Float,
        /** How far a table can stick out into the margin. */
        overhang: Float = MAX_OVERHANG,
    ): Sequence<Slice> =
        sequence {
            blocks.forEachIndexed { index, block ->
                checkActive()
                when (block) {
                    is Block.Paragraph -> {
                        if (block.props.pageBreakBefore == true && index > 0) yield(BreakSlice(columnOnly = false))
                        yieldAll(paragraph(block, blocks.getOrNull(index - 1), blocks.getOrNull(index + 1), width, maxHeight))
                    }
                    is Block.Table -> yieldAll(table(block, width, maxHeight, overhang))
                    is Block.Break -> yield(BreakSlice(block.columnOnly))
                }
            }
        }

    /** For cells, headers and footers, which have no pages of their own. Returns their height as well. */
    fun stack(
        blocks: List<Block>,
        width: Float,
        maxHeight: Float,
    ): Pair<List<CellItem>, Float> {
        var y = 0f
        val items = ArrayList<CellItem>()
        slices(blocks, width, maxHeight, overhang = 0f).forEach { slice ->
            if (slice is BreakSlice) return@forEach
            y += slice.before
            items += CellItem(y, slice)
            y += slice.height + slice.after
        }
        return items to y
    }

    private fun paragraph(
        paragraph: Block.Paragraph,
        previous: Block?,
        next: Block?,
        width: Float,
        maxHeight: Float,
    ): List<Slice> {
        val props = paragraph.props
        val floats = paragraph.inlines.mapNotNull { (it as? Inline.Image)?.image?.takeIf { image -> image.position != null } }
        val inlines = if (floats.isEmpty()) paragraph.inlines else paragraph.inlines.filterNot { it is Inline.Image && it.image.position != null }
        val laidOut = text.layout(inlines, props, width, maxHeight, page)

        val joinsPrevious = sharesBox(paragraph, previous)
        val joinsNext = sharesBox(paragraph, next)
        val contextual = props.contextualSpacing == true
        val before = if (contextual && isSameStyle(paragraph, previous)) 0f else (props.before ?: 0f).coerceAtLeast(0f)
        val after = if (contextual && isSameStyle(paragraph, next)) 0f else (props.after ?: 0f).coerceAtLeast(0f)
        val borders = props.borders ?: Borders()
        val hasBorder = listOf(borders.top, borders.bottom, borders.left, borders.right).any { it != null && it.width > 0f }
        val box =
            if (props.background == null && !hasBorder) {
                null
            } else {
                val side = if (borders.left != null || borders.right != null) BORDER_SPACE else 0f
                ParagraphBox(
                    background = props.background,
                    borders = borders.copy(top = borders.top.takeUnless { joinsPrevious }, bottom = borders.bottom.takeUnless { joinsNext }),
                    left = (props.left ?: 0f) + minOf(0f, props.firstLine ?: 0f) - side,
                    right = width - (props.right ?: 0f) + side,
                )
            }
        // Space between joined paragraphs is inside their box.
        val top = (if (joinsPrevious) before else 0f) + if (box?.borders?.top != null) BORDER_SPACE else 0f
        val bottom = (if (joinsNext) after else 0f) + if (box?.borders?.bottom != null) BORDER_SPACE else 0f

        val count = laidOut?.layout?.lineCount ?: 1
        val slices =
            List(count) { line ->
                val isFirst = line == 0
                val isLast = line == count - 1
                LineSlice(
                    text = laidOut,
                    line = line,
                    lineHeight =
                        laidOut?.layout?.let { (it.getLineBottom(line) - it.getLineTop(line)) / TEXT_SCALE }
                            // Floating images alone take no room in the text.
                            ?: if (floats.isNotEmpty() && floats.size == paragraph.inlines.size) {
                                0f
                            } else {
                                text.lineHeight(paragraph.markProps, props.line)
                            },
                    top = if (isFirst) top else 0f,
                    bottom = if (isLast) bottom else 0f,
                    box = box,
                    isFirst = isFirst,
                    isLast = isLast,
                    floats = if (isFirst) floats else emptyList(),
                ).apply {
                    // Never leaves a single line of a paragraph on a page of its own.
                    keepNext =
                        if (isLast) {
                            props.keepNext == true
                        } else {
                            props.keepLines == true || isFirst || line == count - 2
                        }
                }
            }
        if (!joinsPrevious) slices.first().before = before
        if (!joinsNext) slices.last().after = after
        return slices
    }

    private fun isSameStyle(
        paragraph: Block.Paragraph,
        other: Block?,
    ) = other is Block.Paragraph && other.styleId == paragraph.styleId

    /** Neighbors with the same border or background are drawn as one box. */
    private fun sharesBox(
        paragraph: Block.Paragraph,
        other: Block?,
    ): Boolean {
        val props = paragraph.props
        if (props.borders == null && props.background == null) return false
        return other is Block.Paragraph &&
            other.props.borders == props.borders &&
            other.props.background == props.background &&
            other.props.left == props.left &&
            other.props.right == props.right &&
            other.props.pageBreakBefore != true
    }

    /** A cell's content before its row's height is known. */
    private class Content(
        val cell: TableCell,
        val column: Int,
        val x: Float,
        val width: Float,
        val items: List<CellItem>,
        val height: Float,
    ) {
        val fullHeight get() = height + cell.padding.top + cell.padding.bottom
        val placed = ArrayList<CellItem>()
    }

    private fun table(
        table: Block.Table,
        width: Float,
        maxHeight: Float,
        overhang: Float,
    ): List<Slice> {
        val total = table.columnWidths.sum()
        val set =
            when {
                total <= 0f -> table.columnWidths.map { width / table.columnWidths.size }
                total > width + overhang -> table.columnWidths.map { it * width / total }
                else -> table.columnWidths
            }
        val widths = if (table.fitsWords) fitWords(table, set, maxOf(width, set.sum())) else set
        val edges = widths.runningFold(0f, Float::plus)
        val tableWidth = edges.last()
        val left =
            when (table.align) {
                ParagraphAlign.CENTER -> (width - tableWidth) / 2
                ParagraphAlign.END -> width - tableWidth
                else -> table.indent.coerceIn(-overhang, (width + overhang - tableWidth).coerceAtLeast(0f))
            }

        val rows =
            table.rows.map { row ->
                checkActive()
                var column = row.skipBefore
                row.cells.map { cell ->
                    val start = edges[column.coerceAtMost(widths.size)]
                    val end = edges[(column + cell.span).coerceAtMost(widths.size)]
                    val cellWidth = end - start
                    val contentWidth = (cellWidth - cell.padding.left - cell.padding.right).coerceAtLeast(MIN_CELL_WIDTH)
                    val (items, height) = stack(cell.blocks, contentWidth, maxHeight)
                    val x = left + if (table.rtl) tableWidth - end else start
                    Content(cell, column, x, cellWidth, items, height).also { column += cell.span }
                }
            }

        val groups = mergedCells(rows)
        val heights =
            FloatArray(rows.size) { index ->
                val row = table.rows[index]
                val content = rows[index].filter { groups[it] == null }.maxOfOrNull { it.fullHeight } ?: 0f
                if (row.exactHeight && row.height != null) row.height else maxOf(content, row.height ?: 0f, MIN_ROW_HEIGHT)
            }
        groups.forEach { (content, lastRow) ->
            val first = rows.indexOfFirst { content in it }
            val missing = content.fullHeight - (first..lastRow).sumOf { heights[it].toDouble() }.toFloat()
            if (missing > 0f) heights[lastRow] += missing
        }

        rows.forEachIndexed { index, row ->
            row.forEach { content ->
                if (content.cell.merge != VerticalMerge.CONTINUE || groups[content] != null) {
                    placeContent(content, index, groups[content] ?: index, rows, heights)
                }
            }
        }
        return rowSlices(table, rows, heights, maxHeight)
    }

    /** Widens columns to their longest word, taking room from the others once the table is [limit] wide. */
    private fun fitWords(
        table: Block.Table,
        widths: List<Float>,
        limit: Float,
    ): List<Float> {
        val needed = FloatArray(widths.size)
        table.rows.forEach { row ->
            checkActive()
            var column = row.skipBefore
            row.cells.forEach { cell ->
                if (cell.span == 1 && column < widths.size) {
                    cell.blocks.filterIsInstance<Block.Paragraph>().forEach { paragraph ->
                        val sides =
                            cell.padding.left + cell.padding.right + (paragraph.props.left ?: 0f).coerceAtLeast(0f) +
                                (paragraph.props.right ?: 0f).coerceAtLeast(0f)
                        val word = text.longestWord(paragraph.inlines, widths[column] - sides, page)
                        // A little more, so that rounding doesn't break the word after all.
                        if (word > 0f) needed[column] = maxOf(needed[column], word + sides + 0.5f)
                    }
                }
                column += cell.span
            }
        }
        if (widths.indices.none { needed[it] > widths[it] }) return widths
        val wanted = widths.mapIndexed { index, width -> maxOf(width, needed[index]) }
        val excess = wanted.sum() - limit
        if (excess <= 0f) return wanted
        val spare = wanted.mapIndexed { index, width -> width - maxOf(needed[index], minOf(width, MIN_COLUMN)) }
        val totalSpare = spare.sum()
        // Some words have to break when there is no room for all of them.
        if (totalSpare < excess) return widths
        return wanted.mapIndexed { index, width -> width - excess * spare[index] / totalSpare }
    }

    /** The last row of every cell that spans more than one. */
    private fun mergedCells(rows: List<List<Content>>): Map<Content, Int> {
        val groups = LinkedHashMap<Content, Int>()
        rows.forEachIndexed { index, row ->
            row.filter { it.cell.merge == VerticalMerge.START }.forEach { content ->
                var last = index
                while (rows.getOrNull(last + 1)?.any { it.column == content.column && it.cell.merge == VerticalMerge.CONTINUE } == true) last++
                if (last > index) groups[content] = last
            }
        }
        return groups
    }

    /** Lines up a cell's content, handing it out to the rows it spans so that it can break between them. */
    private fun placeContent(
        content: Content,
        firstRow: Int,
        lastRow: Int,
        rows: List<List<Content>>,
        heights: FloatArray,
    ) {
        val room = (firstRow..lastRow).sumOf { heights[it].toDouble() }.toFloat() - content.fullHeight
        val offset =
            content.cell.padding.top +
                when (content.cell.align) {
                    CellAlign.TOP -> 0f
                    CellAlign.CENTER -> (room / 2).coerceAtLeast(0f)
                    CellAlign.BOTTOM -> room.coerceAtLeast(0f)
                }
        var row = firstRow
        var rowTop = 0f
        content.items.forEach { item ->
            val y = item.y + offset
            while (row < lastRow && y >= rowTop + heights[row]) rowTop += heights[row++]
            // What doesn't fit in a row with a fixed height is cut off, as in Word.
            if (firstRow == lastRow && y > heights[row]) return
            rows[row].firstOrNull { it.column == content.column }?.placed?.add(CellItem(y - rowTop, item.slice))
        }
    }

    private fun rowSlices(
        table: Block.Table,
        rows: List<List<Content>>,
        heights: FloatArray,
        maxHeight: Float,
    ): List<Slice> {
        fun slice(
            index: Int,
            headers: List<RowSlice>,
        ): RowSlice {
            val row = table.rows[index]
            val cells =
                rows[index].map { content ->
                    val continues = rows.getOrNull(index + 1)?.any { it.column == content.column && it.cell.merge == VerticalMerge.CONTINUE } == true
                    val isContinued = content.cell.merge == VerticalMerge.CONTINUE
                    CellBox(
                        x = content.x,
                        width = content.width,
                        background = content.cell.background,
                        borders =
                            content.cell.borders.copy(
                                top = content.cell.borders.top.takeUnless { isContinued },
                                bottom = content.cell.borders.bottom.takeUnless { continues && content.cell.merge != VerticalMerge.NONE },
                            ).let { if (table.rtl) it.copy(left = it.right, right = it.left) else it },
                        padding = content.cell.padding,
                        items = content.placed,
                    )
                }
            return RowSlice(heights[index], cells, row.canSplit && !row.exactHeight, headers)
        }

        val headerCount = table.rows.takeWhile { it.isHeader }.size.takeIf { it < table.rows.size } ?: 0
        val headers = List(headerCount) { slice(it, emptyList()) }
        val repeated = headers.takeIf { it.sumOf { row -> row.height.toDouble() } < maxHeight / 3 }.orEmpty()
        headers.forEach { it.keepNext = true }
        return headers +
            (headerCount until rows.size).map { index ->
                slice(index, repeated).apply {
                    keepNext = (table.rows[index].cells.firstOrNull()?.blocks?.firstOrNull() as? Block.Paragraph)?.props?.keepNext == true
                }
            }
    }

    private companion object {
        const val BORDER_SPACE = 3f
        const val MAX_OVERHANG = 36f
        const val MIN_CELL_WIDTH = 8f
        const val MIN_COLUMN = 36f
        const val MIN_ROW_HEIGHT = 2f
    }
}
