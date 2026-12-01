package com.tk.quicksearch.widgets.utils

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.shared.ui.theme.DesignTokens

object WidgetLayoutUtils {
    const val DEFAULT_HEIGHT_DP = 58f

    /**
     * Default widget width in dp. Keep this aligned with the provider's
     * declared min width so the fallback bitmap size matches the host.
     */
    const val DEFAULT_WIDTH_DP = 280f

    /**
     * Approximate width for a 2-column widget. When the widget is this narrow
     * or less, we collapse to icon-only to keep layout intact.
     */
    const val TWO_COLUMN_WIDTH_DP = 220f

    /**
     * Very narrow width threshold for hiding custom buttons. When the widget
     * is this narrow or less, custom buttons are hidden to preserve space.
     */
    const val NARROW_WIDTH_DP = 200f

    internal val customButtonsInset = DesignTokens.SpacingMedium
    internal val searchActionsInset = DesignTokens.SpacingLarge
    internal val searchActionsGap = DesignTokens.ConnectedGroupGap

    internal fun customButtonsGap(count: Int, width: Dp): Dp =
        if (count >= 5 || width <= DEFAULT_WIDTH_DP.dp) DesignTokens.ConnectedGroupGap
        else DesignTokens.SpacingSmall

    internal fun buttonCapacity(width: Dp, gap: Dp, cellSize: Dp = DesignTokens.MinTouchTarget): Int =
        ((width + gap) / (cellSize + gap)).toInt().coerceAtLeast(0)

    /** Room the bar adds around its rows of custom buttons; one row of 48dp cells makes the default height. */
    internal val customButtonsBarExtraHeight = (DEFAULT_HEIGHT_DP.dp - DesignTokens.MinTouchTarget).coerceAtLeast(0.dp)

    /** Glance drops children past this many in a Row or Column. */
    private const val GLANCE_MAX_CHILDREN = 10

    /** A custom button's square tap cell: at least a touch target, and a little room around a large icon. */
    internal fun customButtonCellSize(iconSize: Dp): Dp =
        maxOf(DesignTokens.MinTouchTarget, iconSize + DesignTokens.SpacingSmall)

    internal data class CustomButtonsGrid(
        val columns: Int,
        val rows: Int,
        val cellSize: Dp = DesignTokens.MinTouchTarget,
        /** The widget's room for the bar; the bar's own padding gives way so a row that fits isn't dropped. */
        val maxHeight: Dp? = null,
    ) {
        val capacity: Int get() = columns * rows

        /** The bar's height before the user's vertical inset. */
        val barHeight: Dp
            get() {
                val rowsHeight = cellSize * rows.coerceAtLeast(1)
                val padded = rowsHeight + customButtonsBarExtraHeight
                return maxHeight?.let { padded.coerceAtMost(maxOf(it, rowsHeight)) } ?: padded
            }
    }

    /**
     * Lays [count] custom buttons out in rows of [cellSize] cells that fit [availableWidth]. With
     * [availableHeight] (the height the bar may take before the user's vertical inset is drawn) it adds only as many
     * rows as fit; without it, every row needed is shown, as in the configure screen's preview.
     */
    internal fun customButtonsGrid(
        count: Int,
        availableWidth: Dp,
        gap: Dp,
        availableHeight: Dp? = null,
        cellSize: Dp = DesignTokens.MinTouchTarget,
    ): CustomButtonsGrid {
        val columns = buttonCapacity(availableWidth, gap, cellSize).coerceAtMost(GLANCE_MAX_CHILDREN)
        if (columns == 0 || count == 0) {
            return CustomButtonsGrid(columns = columns, rows = 1, cellSize = cellSize, maxHeight = availableHeight)
        }
        val rowsNeeded = (count + columns - 1) / columns
        // A row fits when its cells do; the bar's padding is trimmed to make room rather than costing a row.
        val rowsThatFit = availableHeight?.let { (it / cellSize).toInt() }?.coerceAtLeast(1) ?: rowsNeeded
        return CustomButtonsGrid(
            columns = columns,
            rows = minOf(rowsNeeded, rowsThatFit, GLANCE_MAX_CHILDREN).coerceAtLeast(1),
            cellSize = cellSize,
            maxHeight = availableHeight,
        )
    }

    internal fun searchShortcutCapacity(
        widgetWidth: Dp,
        innerWidth: Dp,
        showLabel: Boolean,
        showSearchIcon: Boolean,
        iconSize: Dp,
        showMic: Boolean,
    ): Int {
        if (widgetWidth <= NARROW_WIDTH_DP.dp) return 0
        val searchReserve = when {
            showLabel -> 96.dp
            showSearchIcon -> maxOf(DesignTokens.MinTouchTarget, iconSize + DesignTokens.SpacingLarge)
            else -> DesignTokens.MinTouchTarget
        }
        val micReserve = if (showMic) DesignTokens.MinTouchTarget + searchActionsGap else 0.dp
        return buttonCapacity(innerWidth - searchActionsInset * 2 - searchReserve - micReserve, searchActionsGap)
    }

    internal fun searchActionsWidth(count: Int): Dp =
        if (count == 0) 0.dp
        else DesignTokens.MinTouchTarget * count + searchActionsGap * (count - 1)


    fun resolveOr(
        value: Dp,
        default: Dp,
    ): Dp =
        if (value == Dp.Unspecified || value.value <= 0f) {
            default
        } else {
            value
        }
}
