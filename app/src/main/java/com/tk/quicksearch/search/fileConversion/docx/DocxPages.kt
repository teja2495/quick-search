package com.tk.quicksearch.search.fileConversion.docx

import android.graphics.Canvas
import android.graphics.Paint
import java.util.IdentityHashMap

/** Puts a document's content on pages, then draws them. */
internal class DocxPages(
    private val document: DocxDocument,
    private val images: DocxImages,
    private val checkActive: () -> Unit,
    /** Called with how much of the document has been laid out, from 0 to 1. */
    private val onProgress: (Float) -> Unit,
) {
    class Page(
        val section: SectionProps,
        val number: Int,
        val isFirstOfSection: Boolean,
    ) {
        val content = Layer()
        val width get() = section.pageWidth
        val height get() = section.pageHeight
    }

    private val text = DocxText(DocxFonts(), images, document.defaultTab)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    var pages: List<Page> = emptyList()
        private set

    fun layOut() {
        pages = Pass(total = null).run()
        // A page count in the text itself, not just the footer, is only known now.
        if (document.sections.any { section -> section.blocks.any(::hasPageCount) }) pages = Pass(total = pages.size).run()
        images.finishLayout()
    }

    private fun hasPageCount(block: Block): Boolean =
        when (block) {
            is Block.Paragraph -> block.inlines.any { it is Inline.PageNumber && it.total }
            is Block.Table -> block.rows.any { row -> row.cells.any { it.blocks.any(::hasPageCount) } }
            is Block.Break -> false
        }

    fun draw(
        page: Page,
        canvas: Canvas,
    ) {
        val section = page.section
        val layer = Layer()
        val header = headerContent(page, section.headers)
        val footer = headerContent(page, section.footers)
        val info = pageInfo(page, pages.size)
        if (header != null) placeStack(header, section, info, layer) { section.headerDistance }
        if (footer != null) placeStack(footer, section, info, layer) { height -> section.pageHeight - section.footerDistance - height }
        layer.draw(canvas, paint, images)
        page.content.draw(canvas, paint, images)
    }

    private fun pageInfo(
        page: Page,
        total: Int?,
    ) = PageInfo(
        number = { DocxNumbering.formatNumber(page.number, page.section.pageNumberFormat) },
        total = { (total ?: 1).toString() },
    )

    private fun placeStack(
        blocks: List<Block>,
        section: SectionProps,
        info: PageInfo,
        layer: Layer,
        top: (height: Float) -> Float,
    ) {
        val width = section.pageWidth - section.margins.left - section.margins.right
        val (items, height) = DocxBlocks(text, info, checkActive).stack(blocks, width, section.pageHeight / 2)
        val y = top(height)
        val area = PlacementArea(section, section.margins.left, width)
        items.forEach { it.slice.place(layer, section.margins.left, y + it.y, area) }
    }

    private fun headerContent(
        page: Page,
        headers: HeaderFooter,
    ): List<Block>? =
        when {
            page.isFirstOfSection && page.section.differentFirstPage -> headers.first
            document.differentEvenPages && page.number % 2 == 0 -> headers.even
            else -> headers.default
        }

    private inner class Pass(private val total: Int?) {
        private val pages = ArrayList<Page>()
        private lateinit var page: Page
        private lateinit var section: SectionProps
        private var blocks = DocxBlocks(text, PageInfo({ "" }, { "" }), checkActive)

        private var columns: List<Pair<Float, Float>> = emptyList()
        private var column = 0
        private var columnTop = 0f
        private var columnBottom = 0f

        /** Where the next slice goes, not counting the space around it. */
        private var y = 0f
        private var spaceAfter = 0f

        /** The bottom of the longest column so far. */
        private var lowest = 0f
        private var isColumnEmpty = true

        /** Whether the column started because the one before was full, which hides space above the first line. */
        private var isOverflow = false

        /** For the current section. By identity, as comparing whole headers on every page is slow. */
        private val headerHeights = IdentityHashMap<List<Block>, Float>()

        fun run(): List<Page> {
            images.startLayout()
            val blockCount = document.sections.sumOf { it.blocks.size }.coerceAtLeast(1)
            var done = 0
            document.sections.forEachIndexed { index, next ->
                startSection(next.props, index)
                val width = columns.minOf { it.first }
                val slices = blocks.slices(next.blocks, width, columnBottomOfPage - columnTopOfPage)
                val isBalanced = columns.size > 1 && document.sections.getOrNull(index + 1)?.props?.continuous == true
                if (isBalanced) {
                    val chains = chains(slices).toList()
                    balance(chains)
                    chains.forEach(::placeChain)
                } else {
                    chains(slices).forEach(::placeChain)
                }
                done += next.blocks.size
                onProgress(done.toFloat() / blockCount)
            }
            if (pages.size > 1 && page.content.isEmpty) pages.removeAt(pages.lastIndex)
            return pages
        }

        private var columnTopOfPage = 0f
        private var columnBottomOfPage = 0f

        private fun startSection(
            next: SectionProps,
            index: Int,
        ) {
            val continues =
                index > 0 && next.continuous && next.pageWidth == section.pageWidth && next.pageHeight == section.pageHeight
            section = next
            // Sections can share a header but not a page width.
            headerHeights.clear()
            columns = next.columns.ifEmpty { listOf(next.pageWidth - next.margins.left - next.margins.right to 0f) }
            if (continues) {
                columnTop = maxOf(lowest, y) + spaceAfter
                spaceAfter = 0f
                columnBottom = columnBottomOfPage
                column = 0
                y = columnTop
                isColumnEmpty = page.content.isEmpty
                isOverflow = false
                if (columnTop >= columnBottom) newPage(false)
            } else {
                // An unused page at the end of a section would come out blank.
                if (index > 0 && page.content.isEmpty) pages.removeAt(pages.lastIndex)
                newPage(true)
            }
        }

        private fun newPage(isFirstOfSection: Boolean) {
            val previous = pages.lastOrNull()?.number ?: 0
            val number = section.firstPageNumber?.takeIf { isFirstOfSection } ?: (previous + 1)
            page = Page(section, number, isFirstOfSection)
            pages += page
            blocks = DocxBlocks(text, PageInfo({ pageInfo(page, total).number() }, { (total ?: 1).toString() }), checkActive)
            val header = headerContent(page, section.headers)?.let(::heightOf)?.plus(section.headerDistance) ?: 0f
            val footer = headerContent(page, section.footers)?.let(::heightOf)?.plus(section.footerDistance) ?: 0f
            // A tall header pushes the text down, unless there would be hardly any room left.
            val top = maxOf(section.margins.top, header)
            val bottom = section.pageHeight - maxOf(section.margins.bottom, footer)
            val fits = bottom - top >= section.pageHeight / 4
            columnTopOfPage = if (fits) top else section.margins.top
            columnBottomOfPage = if (fits) bottom else section.pageHeight - section.margins.bottom
            columnTop = columnTopOfPage
            columnBottom = columnBottomOfPage
            lowest = columnTop
            startColumn(0, overflow = false)
        }

        private fun heightOf(blocks: List<Block>): Float =
            headerHeights.getOrPut(blocks) {
                val width = section.pageWidth - section.margins.left - section.margins.right
                this.blocks.stack(blocks, width, section.pageHeight / 2).second
            }

        private fun startColumn(
            index: Int,
            overflow: Boolean,
        ) {
            column = index
            y = columnTop
            spaceAfter = 0f
            isColumnEmpty = true
            isOverflow = overflow
        }

        private fun nextColumn(overflow: Boolean) {
            if (column + 1 < columns.size) {
                startColumn(column + 1, overflow)
            } else {
                newPage(false)
                isOverflow = overflow
            }
        }

        /** Groups slices that belong on the same page. */
        private fun chains(slices: Sequence<Slice>): Sequence<List<Slice>> =
            sequence {
                var chain = ArrayList<Slice>()
                slices.forEach { slice ->
                    if (slice is BreakSlice && chain.isNotEmpty()) {
                        yield(chain)
                        chain = ArrayList()
                    }
                    chain += slice
                    if (!slice.keepNext) {
                        yield(chain)
                        chain = ArrayList()
                    }
                }
                if (chain.isNotEmpty()) yield(chain)
            }

        private fun heightOf(
            chain: List<Slice>,
            gapAbove: Float,
        ): Float {
            var height = 0f
            chain.forEachIndexed { index, slice ->
                height += if (index == 0) gapAbove else chain[index - 1].after + slice.before
                height += slice.height
            }
            return height
        }

        private fun gapAbove(slice: Slice) = if (isColumnEmpty && isOverflow) 0f else spaceAfter + slice.before

        private fun placeChain(chain: List<Slice>) {
            checkActive()
            val first = chain.first()
            if (first is BreakSlice) {
                if (first.columnOnly) nextColumn(overflow = false) else newPage(false)
                return
            }
            if (chain.size > 1 && y + heightOf(chain, gapAbove(first)) > columnBottom + TOLERANCE) {
                val repeated = (first as? RowSlice)?.headers.orEmpty().sumOf { it.height.toDouble() }.toFloat()
                if (!isColumnEmpty && heightOf(chain, 0f) + repeated <= columnBottomOfPage - columnTopOfPage) nextColumn(overflow = true)
            }
            chain.forEach(::placeSlice)
        }

        private fun placeSlice(slice: Slice) {
            var rest = slice
            while (true) {
                if (isColumnEmpty && isOverflow && rest is RowSlice) rest.headers.forEach { put(it, 0f) }
                val gap = gapAbove(rest)
                val available = columnBottom - y - gap
                if (rest.height <= available + TOLERANCE) return put(rest, gap)
                // Repeated headers don't count, or a tall row would never be split.
                val hasPage = isColumnEmpty || (isOverflow && y - columnTop <= headersHeight(rest) + TOLERANCE)
                val parts = (rest as? RowSlice)?.takeIf { it.canSplit || hasPage }?.split(available, force = hasPage)
                if (parts != null) {
                    put(parts.first, gap)
                    rest = parts.second
                } else if (hasPage) {
                    return put(rest, gap)
                }
                nextColumn(overflow = true)
            }
        }

        private fun headersHeight(slice: Slice): Float =
            (slice as? RowSlice)?.headers.orEmpty().sumOf { it.height.toDouble() }.toFloat()

        private fun put(
            slice: Slice,
            gap: Float,
        ) {
            y += gap
            val x = section.margins.left + columns.take(column).fold(0f) { sum, (width, space) -> sum + width + space }
            slice.place(page.content, x, y, PlacementArea(section, x, columns[column].first))
            y += slice.height
            spaceAfter = slice.after
            lowest = maxOf(lowest, y)
            isColumnEmpty = false
        }

        /** Shortens the columns of a section that ends partway down the page, so that they come out even. */
        private fun balance(chains: List<List<Slice>>) {
            if (chains.any { it.first() is BreakSlice }) return
            val heights = chains.map { heightOf(it, it.first().before) + it.last().after }
            var limit = maxOf(heights.sum() / columns.size, heights.maxOrNull() ?: 0f)
            while (columnTop + limit < columnBottom) {
                var used = 1
                var height = 0f
                heights.forEachIndexed { index, chain ->
                    if (height > 0f && height + chain - chains[index].last().after > limit) {
                        used++
                        height = 0f
                    }
                    height += chain
                }
                if (used <= columns.size) {
                    columnBottom = columnTop + limit + TOLERANCE
                    return
                }
                limit += BALANCE_STEP
            }
        }
    }

    private companion object {
        const val TOLERANCE = 0.25f
        const val BALANCE_STEP = 3f
    }
}
