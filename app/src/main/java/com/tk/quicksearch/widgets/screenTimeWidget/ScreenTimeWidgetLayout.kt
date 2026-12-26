package com.tk.quicksearch.widgets.screenTimeWidget

import android.content.res.Resources
import android.graphics.Typeface
import android.text.TextPaint
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** An app row's look. Its height stretches from [minHeight] to [maxHeight] with the room there is. */
internal enum class ScreenTimeRowStyle(
    val iconSize: Dp,
    val fontSize: TextUnit,
    val spacing: Dp,
    val minHeight: Dp,
    val maxHeight: Dp,
) {
    /** Under the total, across a wide widget. */
    LARGE(iconSize = 28.dp, fontSize = 15.sp, spacing = 10.dp, minHeight = 34.dp, maxHeight = 40.dp),

    /** Under the title and total on one line. */
    COMPACT(iconSize = 24.dp, fontSize = 15.sp, spacing = 10.dp, minHeight = 26.dp, maxHeight = 34.dp),

    /** Under the total in a narrow widget. */
    MEDIUM(iconSize = 24.dp, fontSize = 15.sp, spacing = 10.dp, minHeight = 28.dp, maxHeight = 34.dp),

    /** Beside the total in a short widget. */
    SMALL(iconSize = 18.dp, fontSize = 13.sp, spacing = 10.dp, minHeight = 22.dp, maxHeight = 32.dp),
}

/** How a Screen Time widget arranges its total and app rows at one size. */
internal data class ScreenTimeWidgetLayout(
    /** The apps sit beside the total instead of under it. */
    val sideBySide: Boolean,
    /** The title and total share the line above the apps. */
    val inlineTotal: Boolean = false,
    val showTitle: Boolean,
    /** Off when a row only has room for the app's icon and time. */
    val showNames: Boolean,
    val rowStyle: ScreenTimeRowStyle,
    val rowCount: Int,
    val rowHeight: Dp,
    /** The total's size before it shrinks to fit [totalWidth]. */
    val maxTotalFontSize: TextUnit,
    val totalWidth: Dp,
    /** Between the total and the apps under it; unused side by side. */
    val gap: Dp,
)

/**
 * Lays out [appCount] apps in a [width] by [height] widget. Wide widgets put the apps under a large
 * total when all of them fit there, then under a line with the title and a smaller total, and beside
 * the total otherwise. Too short for all of them, they show the total alone. Narrow widgets keep them under the total without names. [textScale] is the widget's text size times the system font scale.
 */
internal fun resolveScreenTimeWidgetLayout(
    width: Dp,
    height: Dp,
    textScale: Float,
    appCount: Int,
): ScreenTimeWidgetLayout {
    val scale = textScale.coerceAtLeast(1f)
    val contentWidth = (width - ScreenTimeWidgetDimens.CONTENT_PADDING * 2).coerceAtLeast(0.dp)
    val contentHeight = (height - ScreenTimeWidgetDimens.CONTENT_PADDING * 2).coerceAtLeast(0.dp)
    val titleHeight = ScreenTimeWidgetDimens.TITLE_HEIGHT * scale

    fun fitsUnder(
        summaryHeight: Dp,
        style: ScreenTimeRowStyle,
    ) = summaryHeight + ScreenTimeWidgetDimens.MIN_SUMMARY_GAP + style.minHeight * scale * appCount <= contentHeight

    fun stacked(
        style: ScreenTimeRowStyle,
        totalFontSize: TextUnit,
        totalHeight: Dp,
        showTitle: Boolean,
        showNames: Boolean,
    ): ScreenTimeWidgetLayout {
        val room = contentHeight - totalHeight - if (showTitle) titleHeight else 0.dp
        val rows = rowsThatFit(room, style.minHeight * scale).coerceAtMost(appCount)
        val rowHeight = rowHeight(room - ScreenTimeWidgetDimens.MIN_SUMMARY_GAP, rows, style, scale)
        return ScreenTimeWidgetLayout(
            sideBySide = false,
            showTitle = showTitle,
            showNames = showNames,
            rowStyle = style,
            rowCount = rows,
            rowHeight = rowHeight,
            maxTotalFontSize = totalFontSize,
            totalWidth = contentWidth,
            gap = (room - rowHeight * rows).coerceIn(0.dp, ScreenTimeWidgetDimens.MAX_SUMMARY_GAP),
        )
    }

    if (width < ScreenTimeWidgetDimens.WIDE_MIN_WIDTH) {
        val totalHeight = ScreenTimeWidgetDimens.TOTAL_HEIGHT * scale
        return stacked(
            style = ScreenTimeRowStyle.MEDIUM,
            totalFontSize = ScreenTimeWidgetDimens.TOTAL_FONT_SIZE,
            totalHeight = totalHeight,
            // With no apps the title is needed to explain what is missing.
            showTitle = appCount == 0 || fitsUnder(titleHeight + totalHeight, ScreenTimeRowStyle.MEDIUM),
            showNames = false,
        )
    }

    val largeTotalHeight = ScreenTimeWidgetDimens.LARGE_TOTAL_HEIGHT * scale
    if (appCount == 0 || fitsUnder(titleHeight + largeTotalHeight, ScreenTimeRowStyle.LARGE)) {
        return stacked(
            style = ScreenTimeRowStyle.LARGE,
            totalFontSize =
                if (titleHeight + largeTotalHeight <= contentHeight) {
                    ScreenTimeWidgetDimens.LARGE_TOTAL_FONT_SIZE
                } else {
                    ScreenTimeWidgetDimens.TOTAL_FONT_SIZE
                },
            totalHeight = largeTotalHeight,
            showTitle = true,
            showNames = true,
        )
    }

    val inlineRoom =
        contentHeight - ScreenTimeWidgetDimens.TOTAL_HEIGHT * scale - ScreenTimeWidgetDimens.INLINE_SUMMARY_GAP
    if (
        width >= ScreenTimeWidgetDimens.INLINE_MIN_WIDTH * scale &&
        ScreenTimeRowStyle.COMPACT.minHeight * scale * appCount <= inlineRoom
    ) {
        return ScreenTimeWidgetLayout(
            sideBySide = false,
            inlineTotal = true,
            showTitle = true,
            showNames = true,
            rowStyle = ScreenTimeRowStyle.COMPACT,
            rowCount = appCount,
            rowHeight = rowHeight(inlineRoom, appCount, ScreenTimeRowStyle.COMPACT, scale),
            maxTotalFontSize = ScreenTimeWidgetDimens.TOTAL_FONT_SIZE,
            totalWidth = contentWidth * ScreenTimeWidgetDimens.INLINE_TOTAL_FRACTION,
            gap = ScreenTimeWidgetDimens.INLINE_SUMMARY_GAP,
        )
    }

    val style = ScreenTimeRowStyle.SMALL
    if (rowsThatFit(contentHeight, style.minHeight * scale) < appCount) {
        val inlineTotal = width >= ScreenTimeWidgetDimens.INLINE_MIN_WIDTH * scale
        return ScreenTimeWidgetLayout(
            sideBySide = false,
            inlineTotal = inlineTotal,
            showTitle = inlineTotal || titleHeight + ScreenTimeWidgetDimens.TOTAL_HEIGHT * scale <= contentHeight,
            showNames = false,
            rowStyle = style,
            rowCount = 0,
            rowHeight = 0.dp,
            maxTotalFontSize = ScreenTimeWidgetDimens.TOTAL_FONT_SIZE,
            totalWidth = if (inlineTotal) contentWidth * ScreenTimeWidgetDimens.INLINE_TOTAL_FRACTION else contentWidth,
            gap = 0.dp,
        )
    }

    return ScreenTimeWidgetLayout(
        sideBySide = true,
        showTitle = true,
        showNames = width >= ScreenTimeWidgetDimens.SIDE_NAMES_MIN_WIDTH * scale,
        rowStyle = style,
        rowCount = appCount,
        rowHeight = rowHeight(contentHeight, appCount, style, scale),
        maxTotalFontSize = ScreenTimeWidgetDimens.TOTAL_FONT_SIZE,
        totalWidth = contentWidth * ScreenTimeWidgetDimens.SIDE_SUMMARY_FRACTION,
        gap = 0.dp,
    )
}

/** The card's height in a slot of [height]; the rest of a taller slot stays empty below it. */
internal fun screenTimeCardHeight(
    height: Dp,
    textScale: Float,
): Dp = height.coerceAtMost(ScreenTimeWidgetDimens.MAX_CARD_HEIGHT * textScale.coerceAtLeast(1f))

/** How many app rows of [rowHeight] fit in [height] without the last one being cut off. */
internal fun rowsThatFit(
    height: Dp,
    rowHeight: Dp,
): Int = (height / rowHeight).toInt().coerceAtLeast(0)

private fun rowHeight(
    room: Dp,
    rows: Int,
    style: ScreenTimeRowStyle,
    scale: Float,
): Dp = if (rows == 0) 0.dp else (room / rows).coerceIn(style.minHeight * scale, style.maxHeight * scale)

/** [text]'s size on one line of [width]: [maxSize], or smaller when a long or translated total needs it. */
internal fun fitTotalFontSize(
    resources: Resources,
    text: String,
    maxSize: TextUnit,
    width: Dp,
): TextUnit {
    val metrics = resources.displayMetrics
    val maxSizePx = maxSize.value * metrics.density * resources.configuration.fontScale
    val paint =
        TextPaint().apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = maxSizePx
        }
    val textWidthPx = paint.measureText(text)
    val widthPx = width.value * metrics.density
    if (textWidthPx <= widthPx) return maxSize
    return (maxSize.value * widthPx / textWidthPx).coerceAtLeast(ScreenTimeWidgetDimens.MIN_TOTAL_FONT_SIZE.value).sp
}
