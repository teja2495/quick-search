package com.tk.quicksearch.search.apps

import kotlin.math.ceil
import kotlin.math.roundToInt

/** Whole-pixel sizes for one app grid row. */
internal data class AppGridTileSizing(
        val tileWidthPx: Int,
        /** Gap between two tiles as `Arrangement.spacedBy` places them. */
        val spacingPx: Int,
        /** Shift from the start edge that centers a full row. */
        val centeringOffsetPx: Int,
)

/**
 * Sizes tiles so [columns] of them always fit in [gridWidthPx]. `FlowRow` rounds spacing up when it
 * decides whether a tile fits but to the nearest pixel when it places tiles, so tiles are sized with
 * the former and centered with the latter. Center with an offset, not padding: padding narrows the
 * row, which can push the last tile onto the next one.
 */
internal fun appGridTileSizing(gridWidthPx: Int, columns: Int, spacingPx: Float): AppGridTileSizing {
    val tileCount = columns.coerceAtLeast(1)
    val gapCount = tileCount - 1
    val fitSpacingPx = ceil(spacingPx).toInt()
    val placedSpacingPx = spacingPx.roundToInt()
    val tileWidthPx = ((gridWidthPx - fitSpacingPx * gapCount) / tileCount).coerceAtLeast(0)
    val leftoverPx = gridWidthPx - tileWidthPx * tileCount - placedSpacingPx * gapCount
    return AppGridTileSizing(
            tileWidthPx = tileWidthPx,
            spacingPx = placedSpacingPx,
            centeringOffsetPx = (leftoverPx / 2).coerceAtLeast(0),
    )
}
