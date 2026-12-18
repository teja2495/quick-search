package com.tk.quicksearch.search.searchScreen.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * One centered row of quick-action pills. Each pill takes its natural width when the row has room
 * for all of them; only when it does not is width taken from the widest pills first, so short
 * labels keep their full size and the longest ones are the ones that shrink. A weighted [Row]
 * would instead cap every pill at an equal share and leave the unused part of short pills' shares
 * empty, squeezing long labels while the row still has space.
 */
@Composable
internal fun QuickActionPillRow(
    spacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        if (measurables.isEmpty()) return@Layout layout(constraints.minWidth, constraints.minHeight) {}
        val spacingPx = spacing.roundToPx()
        val naturalWidths = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
        val widths =
            if (constraints.hasBoundedWidth) {
                val available = (constraints.maxWidth - spacingPx * (measurables.size - 1)).coerceAtLeast(0)
                fitWidths(naturalWidths, available)
            } else {
                naturalWidths
            }
        val placeables =
            measurables.mapIndexed { index, measurable ->
                measurable.measure(
                    Constraints(
                        minWidth = 0,
                        maxWidth = widths[index],
                        minHeight = 0,
                        maxHeight = constraints.maxHeight,
                    ),
                )
            }
        val contentWidth = placeables.sumOf { it.width } + spacingPx * (placeables.size - 1)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else contentWidth
        val height = (placeables.maxOf { it.height }).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width.coerceAtLeast(constraints.minWidth), height) {
            var x = ((width - contentWidth) / 2).coerceAtLeast(0)
            placeables.forEach { placeable ->
                placeable.placeRelative(x, (height - placeable.height) / 2)
                x += placeable.width + spacingPx
            }
        }
    }
}

/**
 * Splits [available] across pills that want [natural] widths: narrow pills get all they need, and
 * whatever is left is shared equally among the rest, smallest first, so the widest give up width.
 */
internal fun fitWidths(natural: List<Int>, available: Int): List<Int> {
    if (natural.sum() <= available) return natural
    val result = IntArray(natural.size)
    var remaining = available
    var left = natural.size
    natural.indices.sortedBy { natural[it] }.forEach { index ->
        val share = remaining / left
        val width = minOf(natural[index], share)
        result[index] = width
        remaining -= width
        left--
    }
    return result.toList()
}
