package com.tk.quicksearch.search.fileConversion.docx

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout

/** Something drawn on a page, in points from its top left corner. */
internal sealed interface DrawOp {
    fun draw(
        canvas: Canvas,
        paint: Paint,
        images: DocxImages,
    )
}

internal class BoxOp(
    private val color: Int,
    private val left: Float,
    private val top: Float,
    private val right: Float,
    private val bottom: Float,
) : DrawOp {
    override fun draw(
        canvas: Canvas,
        paint: Paint,
        images: DocxImages,
    ) {
        paint.color = color
        canvas.drawRect(left, top, right, bottom, paint)
    }
}

internal class ImageOp(
    private val image: DocxImage,
    private val left: Float,
    private val top: Float,
) : DrawOp {
    override fun draw(
        canvas: Canvas,
        paint: Paint,
        images: DocxImages,
    ) = images.draw(canvas, image, RectF(left, top, left + image.width, top + image.height), 1f)
}

internal class TextOp(
    val layout: Layout,
    private val firstLine: Int,
    var lastLine: Int,
    val x: Float,
    val y: Float,
) : DrawOp {
    override fun draw(
        canvas: Canvas,
        paint: Paint,
        images: DocxImages,
    ) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(1 / TEXT_SCALE, 1 / TEXT_SCALE)
        val top = layout.getLineTop(firstLine)
        canvas.translate(0f, -top.toFloat())
        if (firstLine > 0 || lastLine < layout.lineCount - 1) {
            // Lines that only touch the clipped area would also be written to the file.
            canvas.clipRect(
                -SIDE_ROOM,
                top + 1f,
                layout.width + SIDE_ROOM,
                layout.getLineBottom(lastLine) - 1f,
            )
        }
        layout.draw(canvas)
        canvas.restore()
    }

    private companion object {
        const val SIDE_ROOM = 10_000f
    }
}

/** What has been placed on a page: backgrounds, and what goes on top of them. */
internal class Layer {
    val under = ArrayList<DrawOp>()
    val over = ArrayList<DrawOp>()
    val isEmpty get() = under.isEmpty() && over.isEmpty()

    fun addLine(
        layout: Layout,
        line: Int,
        x: Float,
        y: Float,
    ) {
        val last = over.lastOrNull()
        if (last is TextOp && last.layout === layout && last.lastLine == line - 1 && last.x == x) {
            last.lastLine = line
        } else {
            over += TextOp(layout, line, line, x, y)
        }
    }

    fun draw(
        canvas: Canvas,
        paint: Paint,
        images: DocxImages,
    ) {
        under.forEach { it.draw(canvas, paint, images) }
        over.forEach { it.draw(canvas, paint, images) }
    }
}

/** The area that floating images are placed in. */
internal class PlacementArea(
    val section: SectionProps,
    val columnX: Float,
    val columnWidth: Float,
)

/** A piece of a page that is never divided, except for table rows. */
internal sealed class Slice {
    abstract val height: Float

    /** Space to leave above and below. */
    var before = 0f
    var after = 0f

    /** Whether the next slice belongs on the same page. */
    var keepNext = false

    abstract fun place(
        layer: Layer,
        x: Float,
        y: Float,
        area: PlacementArea,
    )
}

internal class BreakSlice(val columnOnly: Boolean) : Slice() {
    override val height = 0f

    override fun place(
        layer: Layer,
        x: Float,
        y: Float,
        area: PlacementArea,
    ) = Unit
}

internal class ParagraphBox(
    val background: Int?,
    val borders: Borders,
    val left: Float,
    val right: Float,
)

/** One line of a paragraph, or an empty paragraph when there is no text. */
internal class LineSlice(
    private val text: ParagraphText?,
    private val line: Int,
    lineHeight: Float,
    /** Room inside the paragraph's border. */
    private val top: Float,
    bottom: Float,
    private val box: ParagraphBox?,
    private val isFirst: Boolean,
    private val isLast: Boolean,
    private val floats: List<DocxImage>,
) : Slice() {
    override val height = top + lineHeight + bottom

    override fun place(
        layer: Layer,
        x: Float,
        y: Float,
        area: PlacementArea,
    ) {
        if (box != null) {
            val left = x + box.left
            val right = x + box.right
            // A hair of overlap, as readers show gaps between touching boxes.
            box.background?.let { layer.under += BoxOp(it, left, y, right, y + height + if (isLast) 0f else 0.3f) }
            layer.under.addBorders(
                box.borders.copy(top = box.borders.top.takeIf { isFirst }, bottom = box.borders.bottom.takeIf { isLast }),
                left,
                y,
                right,
                y + height,
            )
        }
        floats.forEach { image ->
            val position = image.position ?: return@forEach
            val op = ImageOp(image, floatX(image, position, x, area), floatY(image, position, y, area))
            if (position.behindText) layer.under += op else layer.over += op
        }
        text?.let { layer.addLine(it.layout, line, x + it.x, y + top) }
    }

    private fun floatX(
        image: DocxImage,
        position: FloatPosition,
        x: Float,
        area: PlacementArea,
    ): Float {
        val left = if (position.fromPageX) 0f else x
        val width = if (position.fromPageX) area.section.pageWidth else area.columnWidth
        return when (position.alignX) {
            null -> left + (position.x ?: 0f)
            "center" -> left + (width - image.width) / 2
            "right", "outside" -> left + width - image.width
            else -> left
        }
    }

    private fun floatY(
        image: DocxImage,
        position: FloatPosition,
        y: Float,
        area: PlacementArea,
    ): Float {
        if (position.fromParagraphY) return y + (position.y ?: 0f)
        val section = area.section
        val top = if (position.fromPageY) 0f else section.margins.top
        val height = if (position.fromPageY) section.pageHeight else section.pageHeight - section.margins.top - section.margins.bottom
        return when (position.alignY) {
            null -> top + (position.y ?: 0f)
            "center" -> top + (height - image.height) / 2
            "bottom", "outside" -> top + height - image.height
            else -> top
        }
    }
}

/** A slice inside a table cell, and how far it is from the top of the row. */
internal class CellItem(val y: Float, val slice: Slice)

internal class CellBox(
    val x: Float,
    val width: Float,
    val background: Int?,
    val borders: Borders,
    val padding: Insets,
    val items: List<CellItem>,
) {
    val contentWidth get() = width - padding.left - padding.right

    fun with(items: List<CellItem>) = CellBox(x, width, background, borders, padding, items)
}

internal class RowSlice(
    override val height: Float,
    val cells: List<CellBox>,
    val canSplit: Boolean,
    /** Rows to repeat when this one starts a new page. */
    val headers: List<RowSlice>,
) : Slice() {
    override fun place(
        layer: Layer,
        x: Float,
        y: Float,
        area: PlacementArea,
    ) {
        cells.forEach { cell ->
            cell.background?.let { layer.under += BoxOp(it, x + cell.x, y, x + cell.x + cell.width, y + height) }
        }
        cells.forEach { cell ->
            val left = x + cell.x
            layer.over.addBorders(cell.borders, left, y, left + cell.width, y + height)
            val content = PlacementArea(area.section, left + cell.padding.left, cell.contentWidth)
            cell.items.forEach { it.slice.place(layer, content.columnX, y + it.y, content) }
        }
    }

    /**
     * What fits in [available], and the rest. Null when the row should move to the next page whole,
     * unless [force] is set because it already has a page to itself.
     */
    fun split(
        available: Float,
        force: Boolean,
    ): Pair<RowSlice, RowSlice>? {
        val parts = cells.map { cell -> splitCell(cell, available) }
        val movesSomething = parts.any { it.second.isNotEmpty() }
        val keepsSomething = parts.any { it.first.isNotEmpty() }
        if (!movesSomething || !keepsSomething) return null
        if (!force && parts.any { it.first.isEmpty() && it.second.isNotEmpty() }) return null
        val restHeight =
            cells.indices.maxOf { index ->
                (parts[index].second.lastOrNull()?.let { it.y + it.slice.height } ?: 0f) + cells[index].padding.bottom
            }
        fun part(
            height: Float,
            items: (Pair<List<CellItem>, List<CellItem>>) -> List<CellItem>,
        ) = RowSlice(height, cells.mapIndexed { index, cell -> cell.with(items(parts[index])) }, true, headers)
        val rest = part(restHeight) { it.second }
        rest.after = after
        rest.keepNext = keepNext
        return part(available) { it.first } to rest
    }

    private fun splitCell(
        cell: CellBox,
        available: Float,
    ): Pair<List<CellItem>, List<CellItem>> {
        val limit = available - cell.padding.bottom
        val at = cell.items.indexOfFirst { it.y + it.slice.height > limit + 0.01f }
        if (at < 0) return cell.items to emptyList()
        val fits = cell.items.take(at).toMutableList()
        val rest = cell.items.drop(at).toMutableList()
        val first = rest.first()
        if (first.slice is RowSlice && first.slice.canSplit) {
            first.slice.split(limit - first.y, force = false)?.let { (top, bottom) ->
                fits += CellItem(first.y, top)
                rest[0] = CellItem(first.y, bottom)
            }
        }
        // Moves up to the top of the new page, along with the change in the first slice's height.
        val firstShift = cell.padding.top - first.y
        val shift = firstShift + rest[0].slice.height - first.slice.height
        return fits to rest.mapIndexed { index, item -> CellItem(item.y + if (index == 0) firstShift else shift, item.slice) }
    }
}

/** Borders are centered on the edge of what they surround. */
internal fun MutableList<DrawOp>.addBorders(
    borders: Borders,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
) {
    fun half(border: Border?) = (border?.width ?: 0f) / 2
    val leftHalf = half(borders.left)
    val rightHalf = half(borders.right)
    fun horizontal(
        border: Border?,
        y: Float,
    ) {
        if (border == null || border.width <= 0f) return
        this += BoxOp(border.color, left - leftHalf, y - border.width / 2, right + rightHalf, y + border.width / 2)
    }
    fun vertical(
        border: Border?,
        x: Float,
    ) {
        if (border == null || border.width <= 0f) return
        this += BoxOp(border.color, x - border.width / 2, top, x + border.width / 2, bottom)
    }
    horizontal(borders.top, top)
    horizontal(borders.bottom, bottom)
    vertical(borders.left, left)
    vertical(borders.right, right)
}
