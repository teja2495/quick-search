package com.tk.quicksearch.search.searchScreen.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/**
 * One centered row of quick-action pills. Each pill takes its natural width when the row has room
 * for all of them; when it does not, every label gives up the same fraction of its width, so the
 * labels auto-shrink to one shared size while icons and padding keep theirs.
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
                fitWidths(naturalWidths, measurables.map { it.parentData as? Int ?: 0 }, available)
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

/** Tells [QuickActionPillRow] how much of a pill's natural width is its full-size label, in px. */
internal fun Modifier.quickActionLabelWidth(widthPx: Int): Modifier = this then QuickActionLabelWidth(widthPx)

private data class QuickActionLabelWidth(val widthPx: Int) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = widthPx
}

/**
 * Splits [available] across pills that want [natural] widths, of which [labels] is text. Only the
 * text shrinks, by the same fraction in every pill.
 */
internal fun fitWidths(natural: List<Int>, labels: List<Int>, available: Int): List<Int> {
    val excess = natural.sum() - available
    val labelTotal = labels.sum()
    if (excess <= 0 || labelTotal <= 0) return natural
    val keptFraction = ((labelTotal - excess).toFloat() / labelTotal).coerceAtLeast(0f)
    return natural.mapIndexed { index, width -> width - labels[index] + (labels[index] * keptFraction).toInt() }
}
