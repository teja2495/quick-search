package com.tk.quicksearch.search.apps

import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.lerp
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlin.math.ceil

/** Fixed sizes of a category section in px, rounded so a settled section lands on whole pixels. */
internal data class AppCategorySectionMetrics(
    val collapsedHeadingHeight: Float,
    val expandedHeadingHeight: Float,
    /** The grid's own spacing between rows. */
    val rowSpacing: Float,
    /** Space between one section and the next. */
    val sectionGap: Float,
) {
    companion object {
        fun from(density: Density): AppCategorySectionMetrics =
            with(density) {
                AppCategorySectionMetrics(
                    collapsedHeadingHeight = DesignTokens.ListItemMinHeight.roundToPx().toFloat(),
                    expandedHeadingHeight = DesignTokens.MinTouchTarget.roundToPx().toFloat(),
                    rowSpacing = AllAppsDialogRowSpacing.roundToPx().toFloat(),
                    sectionGap = DesignTokens.SpacingMedium.roundToPx().toFloat(),
                )
            }
    }
}

/**
 * Where everything in a category section sits at [progress] (0 collapsed, 1 expanded), in px from the
 * top of its heading. It follows Home's collapsible sections: the area showing the apps grows out of the
 * collapsed heading's bounds while the heading rises above it. A section is a run of separate grid items
 * (heading, app rows, footer), so this also splits its height between them.
 */
internal class AppCategorySectionLayout(
    progress: Float,
    private val rowCount: Int,
    private val rowHeight: Float,
    private val metrics: AppCategorySectionMetrics,
) {
    private val rowPitch = rowHeight + metrics.rowSpacing
    private val expandedContentTop = metrics.expandedHeadingHeight + metrics.rowSpacing

    val headingHeight = lerp(metrics.collapsedHeadingHeight, metrics.expandedHeadingHeight, progress)
    val contentTop = lerp(0f, expandedContentTop, progress)
    val contentBottom =
        lerp(
            metrics.collapsedHeadingHeight,
            expandedContentTop + rowCount * rowPitch - metrics.rowSpacing,
            progress,
        )

    /** Height of the app area below the heading. */
    private val heightBelowHeading = (contentBottom - headingHeight).coerceAtLeast(0f)

    /** Rows the app area has reached; the rest don't need to be in the grid yet. */
    val visibleRowCount = ceil((heightBelowHeading - metrics.rowSpacing) / rowPitch).toInt().coerceIn(0, rowCount)

    /** Bottom of the last row in the app area, or of the heading without any. */
    private val rowsBottom =
        if (visibleRowCount == 0) {
            headingHeight
        } else {
            rowTop(visibleRowCount - 1) + revealedRowHeight(visibleRowCount - 1)
        }

    val footerTop = rowsBottom + metrics.rowSpacing

    /** The gap to the next section. */
    val footerHeight = headingHeight + heightBelowHeading + metrics.sectionGap - footerTop

    /** How far the apps are drawn from their slots so they move with the top of the app area. */
    val contentOffset = contentTop - rowTop(0)

    fun rowTop(row: Int): Float = headingHeight + metrics.rowSpacing + row * rowPitch

    fun revealedRowHeight(row: Int): Float =
        (heightBelowHeading - metrics.rowSpacing - row * rowPitch).coerceIn(0f, rowHeight)
}
