package com.tk.quicksearch.searchEngines.engineStrip

import com.tk.quicksearch.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.shared.searchTargetLongPress
import com.tk.quicksearch.searchEngines.shared.searchTargetLongPressLabel
import com.tk.quicksearch.searchEngines.getDisplayName
import com.tk.quicksearch.searchEngines.shared.IconRenderStyle
import com.tk.quicksearch.searchEngines.shared.SearchTargetIcon
import com.tk.quicksearch.shared.ui.components.AppPlainTooltip
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.util.hapticConfirm

/**
 * Composable for displaying a single search engine icon item.
 *
 * @param engine The search engine to display
 * @param query Supplies the current search query when clicked
 * @param iconSize The size of the icon
 * @param itemWidth The width of the clickable area
 * @param onSearchEngineClick Callback when the engine is clicked
 */
@Composable
fun SearchEngineIconItem(
    engine: SearchTarget,
    query: () -> String,
    iconSize: Dp,
    itemWidth: Dp,
    onSearchEngineClick: (String, SearchTarget) -> Unit,
    onSearchEngineLongPress: (() -> Unit)? = null,
    isPredicted: Boolean = false,
    appIconShape: AppIconShape = AppIconShape.DEFAULT,
    iconPackPackage: String? = null,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val longPress = searchTargetLongPress(engine, query, onSearchEngineLongPress)
    val compactVisualIconSize = (iconSize - 2.dp).coerceAtLeast(18.dp)
    val isLightMode = !LocalAppIsDarkTheme.current
    val iconShadowModifier = if (isLightMode) {
        Modifier.shadow(
            elevation = DesignTokens.ElevationLevel4,
            shape = AppShapes.full,
            clip = false,
            ambientColor = Color.Black.copy(alpha = AppColors.TintEmphasisAlpha),
            spotColor = Color.Black.copy(alpha = AppColors.ContentMutedAlpha),
        )
    } else {
        Modifier
    }
    val highlightExtraWidth = 8.dp
    val highlightExtraHeight = 12.dp
    val highlightShape = AppShapes.engineHighlight
    val highlightBackgroundColor = AppColors.InlineEngineHighlightBackground
    val highlightBorderColor = AppColors.InlineEngineHighlightBorder
    AppPlainTooltip(
        text = engine.getDisplayName(),
        modifier = modifier,
        preserveLongPress = longPress != null,
    ) {
        Box(
            modifier =
                Modifier
                    .width(itemWidth)
                    // A 48dp touch target that overflows into the strip's padding, so the strip
                    // keeps the icon's height instead of growing to fit the target.
                    .layout { measurable, constraints ->
                        val visibleHeight = compactVisualIconSize.roundToPx()
                        val placeable =
                            measurable.measure(
                                constraints.copy(
                                    minHeight = DesignTokens.MinTouchTarget.roundToPx()
                                        .coerceAtMost(constraints.maxHeight),
                                ),
                            )
                        val reportedHeight = visibleHeight.coerceIn(constraints.minHeight, placeable.height)
                        layout(placeable.width, reportedHeight) {
                            placeable.place(0, (reportedHeight - placeable.height) / 2)
                        }
                    }
                    .then(
                        if (!isPredicted) {
                            Modifier
                        } else {
                            Modifier.drawBehind {
                                val extraWidthPx = highlightExtraWidth.toPx()
                                val extraHeightPx = highlightExtraHeight.toPx()
                                val left = -extraWidthPx / 2f
                                // Outline the visible icon, not the taller touch target.
                                val visibleHeightPx = compactVisualIconSize.toPx().coerceAtMost(size.height)
                                val top = (size.height - visibleHeightPx - extraHeightPx) / 2f
                                val outlineWidth = size.width + extraWidthPx
                                val outlineHeight = visibleHeightPx + extraHeightPx
                                val strokeWidth = 1.dp.toPx()
                                val cornerRadius = highlightShape.topStart.toPx(size, this)

                                drawRoundRect(
                                    color = highlightBackgroundColor,
                                    topLeft = Offset(left, top),
                                    size = Size(outlineWidth, outlineHeight),
                                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                                )
                                drawRoundRect(
                                    color = highlightBorderColor,
                                    topLeft = Offset(left, top),
                                    size = Size(outlineWidth, outlineHeight),
                                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                                    style = Stroke(width = strokeWidth),
                                )
                            }
                        },
                    )
                    .combinedClickable(
                        role = Role.Button,
                        onClick = {
                            hapticConfirm(view)()
                            onSearchEngineClick(query(), engine)
                        },
                        onLongClickLabel = searchTargetLongPressLabel(engine),
                        onLongClick = longPress,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            SearchTargetIcon(
                target = engine,
                iconSize = compactVisualIconSize,
                style = IconRenderStyle.ADVANCED,
                appIconShape = appIconShape,
                iconPackPackage = iconPackPackage,
                modifier = iconShadowModifier,
            )
        }
    }
}
