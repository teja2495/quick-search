package com.tk.quicksearch.widgets.utils

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.shared.ui.theme.DesignTokens

object WidgetLayoutUtils {
    /**
     * How far to raise the Quick Search logo so its magnifier, which sits low under the flame, lines up
     * with the label. Matches the in-app bar's 1dp nudge at its 24dp icon size.
     */
    fun searchLogoNudge(iconSize: Dp): Dp = iconSize / 24

    const val DEFAULT_HEIGHT_DP = 72f

    /** Search bar icon size at 100% icon scale; the Custom Buttons widget keeps 20dp. */
    const val SEARCH_BAR_ICON_BASE_DP = 22f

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

    /** Room the bar adds around its rows of custom buttons; one row of 48dp cells makes a 58dp bar. */
    internal val customButtonsBarExtraHeight = 10.dp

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

    /**
     * How many custom buttons the search bar shows. With the mic on they sit inside the bar as plain
     * icons; with it off each gets its own container beside the bar, like the mic.
     */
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
        // Side containers match the bar's height; the default is close enough here.
        val sideButtonReserve = searchActionLayout(searchBarHeightInGroup(DEFAULT_HEIGHT_DP.dp)).sideButtonReserve
        val barSpace = innerWidth - searchGroupPadding * 2 - searchActionsInset * 2 - searchReserve
        if (!showMic) return (barSpace / sideButtonReserve).toInt().coerceAtLeast(0)
        return buttonCapacity(barSpace - sideButtonReserve, searchActionsGap)
    }

    /**
     * Where the search bar's icons sit, in the style of Google's search bar: the search icon and,
     * with the mic on, the custom buttons are plain icons in [slotWidth] cells inside the bar,
     * [slotEdgeInset] from its ends so each end icon is centered in the bar's rounded end, [slotGap]
     * apart. The mic, or with it off each custom button, gets its own [sideButtonSize] container
     * beside the bar, [sideButtonGap] away.
     */
    internal data class SearchActionLayout(
        val slotWidth: Dp,
        val slotEdgeInset: Dp,
        val slotGap: Dp,
        val sideButtonSize: Dp,
        val sideButtonGap: Dp,
    ) {
        /** Width from the bar's end edge to the far side of [count] custom buttons inside it. */
        fun buttonsReserve(count: Int): Dp =
            if (count == 0) 0.dp else slotEdgeInset + slotWidth * count + slotGap * (count - 1)

        /** Width from the bar's start edge to the far side of the search icon. */
        val searchIconReserve: Dp get() = slotEdgeInset + slotWidth

        /** Width one side container and its gap take beside the bar. */
        val sideButtonReserve: Dp get() = sideButtonSize + sideButtonGap
    }

    /** Padding inside the pill that holds the search bar and its side buttons. */
    internal val searchGroupPadding = 6.dp

    /** The search bar's height inside that pill, for a widget content height of [groupHeight]. */
    internal fun searchBarHeightInGroup(groupHeight: Dp): Dp = (groupHeight - searchGroupPadding * 2).coerceAtLeast(1.dp)

    /** The outer pill's corner radius: the widget's corner radius, at most a full pill. */
    internal fun searchGroupCornerRadius(cornerRadius: Dp, groupHeight: Dp): Dp =
        cornerRadius.coerceIn(0.dp, groupHeight / 2)

    /**
     * Corner radius of the bar and side containers inside the pill: the pill's radius less its
     * padding, so every inner corner stays concentric with the outer one.
     */
    internal fun searchInnerCornerRadius(cornerRadius: Dp, groupHeight: Dp): Dp =
        (searchGroupCornerRadius(cornerRadius, groupHeight) - searchGroupPadding).coerceAtLeast(0.dp)

    internal fun searchActionLayout(barHeight: Dp): SearchActionLayout =
        SearchActionLayout(
            slotWidth = DesignTokens.MinTouchTarget,
            slotEdgeInset = (barHeight / 2 - DesignTokens.MinTouchTarget / 2).coerceAtLeast(DesignTokens.SpacingXSmall),
            slotGap = searchActionsGap,
            sideButtonSize = barHeight,
            sideButtonGap = DesignTokens.SpacingSmall,
        )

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
