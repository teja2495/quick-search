package com.tk.quicksearch.shared.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * Scrollbar at the end edge of a [ScrollState]-scrolled container, drawn only while
 * the content overflows. Apply before `verticalScroll` so it stays fixed to the viewport. An
 * optional [trackColor] draws a faint full-height rail ([trackWidth] wide, centred on the thumb)
 * behind it. A negative [endInset] pushes it past the container's end edge.
 */
fun Modifier.verticalScrollbar(
    state: ScrollState,
    thumbColor: Color,
    trackColor: Color = Color.Unspecified,
    trackWidth: Dp = Dp.Unspecified,
    thumbWidth: Dp = DesignTokens.SpacingXSmall,
    minThumbHeight: Dp = DesignTokens.SpacingXXLarge,
    verticalInset: Dp = Dp.Hairline,
    endInset: Dp = Dp.Hairline,
): Modifier =
    drawWithContent {
        drawContent()
        val maxScroll = state.maxValue
        if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE) return@drawWithContent
        val insetPx = verticalInset.toPx()
        val railHeight = size.height - insetPx * 2
        if (railHeight <= 0f) return@drawWithContent
        val widthPx = thumbWidth.toPx()
        val left = size.width - widthPx - endInset.toPx()
        val radius = CornerRadius(widthPx / 2)
        if (trackColor.isSpecified) {
            val trackPx = if (trackWidth.isSpecified) trackWidth.toPx() else widthPx
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(left + (widthPx - trackPx) / 2, insetPx),
                size = Size(trackPx, railHeight),
                cornerRadius = CornerRadius(trackPx / 2),
            )
        }
        val viewport = size.height
        val thumbHeight =
            (railHeight * viewport / (viewport + maxScroll))
                .coerceAtLeast(minThumbHeight.toPx())
                .coerceAtMost(railHeight)
        val thumbTop = insetPx + (railHeight - thumbHeight) * state.value / maxScroll
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(left, thumbTop),
            size = Size(widthPx, thumbHeight),
            cornerRadius = radius,
        )
    }
