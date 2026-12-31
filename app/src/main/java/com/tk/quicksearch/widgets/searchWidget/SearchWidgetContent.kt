package com.tk.quicksearch.widgets.searchWidget

import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.background
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.search.apps.appIconCacheVersion
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.widgets.customButtonsWidget.WidgetCommandActionCallback
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.WidgetActionActivity
import com.tk.quicksearch.widgets.customButtonsWidget.rememberWidgetButtonIcon
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.WidgetDefaults
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import kotlin.math.roundToInt

internal fun Context.customButtonWidgetClickAction(action: CustomWidgetButtonAction): Action =
    if (action is CustomWidgetButtonAction.Command) {
        actionRunCallback<WidgetCommandActionCallback>(
            actionParametersOf(
                WidgetCommandActionCallback.TYPE to action.type.value,
                WidgetCommandActionCallback.COMMAND_ID to action.commandId,
            ),
        )
    } else {
        actionStartActivity(WidgetActionActivity.createIntent(this, action))
    }

private fun Context.commandButtonIconKey(action: CustomWidgetButtonAction): Int? =
    (action as? CustomWidgetButtonAction.Command)?.choice()?.currentIcon?.invoke(this)

/** Rows and columns of custom buttons for a widget [widthDp] wide, matching [CustomButtonsOnlyWidgetContent]. */
internal fun customButtonsGridFor(
    widthDp: Dp,
    outerHorizontalPadding: Dp,
    availableHeight: Dp?,
    count: Int,
    iconSize: Dp,
): WidgetLayoutUtils.CustomButtonsGrid =
    WidgetLayoutUtils.customButtonsGrid(
        count = count,
        availableWidth = widthDp - outerHorizontalPadding * 2 - WidgetLayoutUtils.customButtonsInset * 2,
        gap = WidgetLayoutUtils.customButtonsGap(count, widthDp),
        availableHeight = availableHeight,
        cellSize = WidgetLayoutUtils.customButtonCellSize(iconSize),
    )

@Composable
internal fun CustomButtonsOnlyWidgetContent(
    widthDp: Dp,
    heightDp: Dp,
    backgroundBitmap: Bitmap?,
    useDefaultBackground: Boolean,
    textIconColor: Color,
    textIconColorProvider: ColorProvider,
    backgroundColorProvider: ColorProvider,
    borderColorProvider: ColorProvider?,
    borderWidthDp: Dp,
    cornerRadius: Dp,
    iconSize: Dp,
    internalHorizontalPaddingDp: Float,
    internalVerticalPaddingDp: Float,
    customButtons: List<CustomWidgetButtonAction>,
    grid: WidgetLayoutUtils.CustomButtonsGrid,
) {
    val context = LocalContext.current
    // Read on every redraw: a running widget session outlives an icon pack change.
    val iconPackPackage = UserAppPreferences(context).uiPreferences.getSelectedIconPackPackage()
    val density = context.resources.displayMetrics.density
    val iconSizePx = (iconSize.value * density).roundToInt().coerceAtLeast(1)
    val touchSpace = grid.cellSize
    val outerHorizontalPadding =
        computeSafeOuterHorizontalPadding(
            widthDp = widthDp,
            requestedPaddingDp = internalHorizontalPaddingDp,
        )
    val verticalInset = internalVerticalPaddingDp.finiteOr(0f).dp
    val contentHorizontalPadding = WidgetLayoutUtils.customButtonsInset
    val barHeight = (heightDp - (verticalInset * 2)).coerceAtLeast(1.dp)
    val containerWidth = (widthDp.value - (outerHorizontalPadding.value * 2f)).coerceAtLeast(0f)
    val visibleButtons = customButtons.take(grid.capacity)
    // Every row spaces its buttons as a full row would, so columns line up and a short last row centers.
    val columnsPerRow = minOf(grid.columns, visibleButtons.size)
    val gapWidth =
        if (columnsPerRow == 0) {
            0.dp
        } else {
            val totalButtonWidth = touchSpace.value * columnsPerRow
            val available =
                (containerWidth - (contentHorizontalPadding.value * 2f) - totalButtonWidth).coerceAtLeast(0f)
            (available / (columnsPerRow + 1)).dp
        }
    val buttonHorizontalPadding = (gapWidth.value / 2f).dp

    Box(
        modifier = GlanceModifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier.fillMaxSize().padding(0.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    GlanceModifier
                        .fillMaxSize()
                        .padding(start = outerHorizontalPadding, end = outerHorizontalPadding),
                contentAlignment = Alignment.Center,
            ) {
                WidgetBarContainer(
                    barHeight = barHeight,
                    backgroundBitmap = backgroundBitmap,
                    useDefaultBackground = useDefaultBackground,
                    backgroundColorProvider = backgroundColorProvider,
                    borderColorProvider = borderColorProvider,
                    borderWidthDp = borderWidthDp,
                    cornerRadius = cornerRadius,
                    contentHorizontalPadding = contentHorizontalPadding,
                    contentAlignment = Alignment.Center,
                ) {}
                Column(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    visibleButtons.chunked(grid.columns.coerceAtLeast(1)).forEach { rowButtons ->
                        Row(
                            modifier = GlanceModifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            rowButtons.forEach { action ->
                                CustomWidgetButtonCell(
                                    action = action,
                                    iconPackPackage = iconPackPackage,
                                    iconSize = iconSize,
                                    iconSizePx = iconSizePx,
                                    textIconColor = textIconColor,
                                    textIconColorProvider = textIconColorProvider,
                                    horizontalPadding = buttonHorizontalPadding,
                                    cellSize = touchSpace,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomWidgetButtonCell(
    action: CustomWidgetButtonAction,
    iconPackPackage: String?,
    iconSize: Dp,
    iconSizePx: Int,
    textIconColor: Color,
    textIconColorProvider: ColorProvider,
    horizontalPadding: Dp,
    cellSize: Dp,
) {
    val context = LocalContext.current
    val touchSpace = cellSize

    val icon =
        remember(
            action,
            iconPackPackage,
            iconSizePx,
            textIconColor,
            context.commandButtonIconKey(action),
            appIconCacheVersion.value,
        ) {
            rememberWidgetButtonIcon(
                context = context,
                action = action,
                iconSizePx = iconSizePx,
                textIconColor = textIconColor,
                iconPackPackage = iconPackPackage,
            )
        }
    Box(
        modifier =
            GlanceModifier
                .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                GlanceModifier
                    .size(touchSpace)
                    .clickable(context.customButtonWidgetClickAction(action)),
            contentAlignment = Alignment.Center,
        ) {
            val imageProvider =
                when {
                    icon.bitmap != null -> ImageProvider(icon.bitmap)
                    icon.drawableResId != null -> ImageProvider(icon.drawableResId)
                    else -> ImageProvider(R.drawable.ic_widget_search)
                }
            Image(
                provider = imageProvider,
                contentDescription = action.contentDescription(),
                modifier = GlanceModifier.size(iconSize),
                colorFilter =
                    if (icon.shouldTint) {
                        ColorFilter.tint(textIconColorProvider)
                    } else {
                        null
                    },
            )
        }
    }
}

@Composable
internal fun WidgetContent(
    widthDp: Dp,
    heightDp: Dp,
    backgroundBitmap: Bitmap?,
    sideButtonBackgroundBitmap: Bitmap?,
    groupFillBitmap: Bitmap?,
    groupBorderBitmap: Bitmap?,
    useDefaultBackground: Boolean,
    textIconColor: Color,
    textIconColorProvider: ColorProvider,
    backgroundColorProvider: ColorProvider,
    cornerRadius: Dp,
    iconSize: Dp,
    showLabel: Boolean,
    showSearchIcon: Boolean,
    showMicIcon: Boolean,
    iconAlignLeft: Boolean,
    internalHorizontalPaddingDp: Float,
    internalVerticalPaddingDp: Float,
    launchIntent: Intent,
    voiceLaunchIntent: Intent,
    /** Already limited to what fits, by [WidgetLayoutUtils.searchShortcutCapacity]. */
    customButtons: List<CustomWidgetButtonAction>,
) {
    val context = LocalContext.current
    // Read on every redraw: a running widget session outlives an icon pack change.
    val iconPackPackage = UserAppPreferences(context).uiPreferences.getSelectedIconPackPackage()
    val density = context.resources.displayMetrics.density
    val iconSizePx = (iconSize.value * density).roundToInt().coerceAtLeast(1)
    val outerHorizontalPadding =
        computeSafeOuterHorizontalPadding(
            widthDp = widthDp,
            requestedPaddingDp = internalHorizontalPaddingDp,
        )
    val verticalInset = internalVerticalPaddingDp.finiteOr(0f).dp
    // Laid out like Google's search bar, inside a pill that carries the theme and border: plain
    // icons in the bar, each end icon centered in the bar's rounded end, and the mic in its own
    // container beside the bar. With the mic off, each custom button gets that container instead.
    // The bar and containers' corners stay concentric with the pill's.
    val insideButtons = if (showMicIcon) customButtons else emptyList()
    val sideButtons = if (showMicIcon) emptyList() else customButtons
    val labelEdgePadding = WidgetLayoutUtils.searchActionsInset
    val groupHeight = (heightDp - (verticalInset * 2)).coerceAtLeast(1.dp)
    val barHeight = WidgetLayoutUtils.searchBarHeightInGroup(groupHeight)
    val innerCornerRadius = WidgetLayoutUtils.searchInnerCornerRadius(cornerRadius, groupHeight)
    val actionLayout = WidgetLayoutUtils.searchActionLayout(barHeight)
    val buttonsReserve = actionLayout.buttonsReserve(insideButtons.size)
    val labelEndPadding = maxOf(labelEdgePadding, buttonsReserve + DesignTokens.SpacingSmall)
    Box(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .padding(start = outerHorizontalPadding, end = outerHorizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        if (groupBorderBitmap != null) {
            Image(
                provider = ImageProvider(groupBorderBitmap),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxWidth().height(groupHeight),
                contentScale = ContentScale.FillBounds,
            )
        }
        Row(
            modifier =
                GlanceModifier
                    .fillMaxWidth()
                    .height(groupHeight)
                    .then(
                        groupFillBitmap?.let { GlanceModifier.background(ImageProvider(it)) } ?: GlanceModifier,
                    ).padding(WidgetLayoutUtils.searchGroupPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier.defaultWeight().height(barHeight),
                contentAlignment = Alignment.Center,
            ) {
                WidgetBarContainer(
                    barHeight = barHeight,
                    backgroundBitmap = backgroundBitmap,
                    useDefaultBackground = useDefaultBackground,
                    backgroundColorProvider = backgroundColorProvider,
                    borderColorProvider = null,
                    borderWidthDp = 0.dp,
                    cornerRadius = innerCornerRadius,
                    contentHorizontalPadding = 0.dp,
                    contentAlignment = Alignment.Center,
                    onClick = actionStartActivity(launchIntent),
                ) {
                    if (iconAlignLeft) {
                        if (showLabel) {
                            // With no buttons in the bar the label centers across the whole bar.
                            Box(
                                modifier = GlanceModifier.fillMaxSize().padding(
                                    start =
                                        if (buttonsReserve > 0.dp && showSearchIcon) {
                                            actionLayout.searchIconReserve
                                        } else {
                                            labelEdgePadding
                                        },
                                    end = if (buttonsReserve > 0.dp) labelEndPadding else labelEdgePadding,
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                SearchBarLabel(textIconColorProvider)
                            }
                        }
                        if (showSearchIcon) {
                            Box(
                                modifier =
                                    GlanceModifier
                                        .fillMaxSize()
                                        .padding(start = actionLayout.slotEdgeInset),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    modifier = GlanceModifier.size(actionLayout.slotWidth),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SearchBarIcon(iconSize, textIconColorProvider)
                                }
                            }
                        }
                    } else {
                        // Center alignment: icon and text together, centered as a unit.
                        Row(
                            modifier =
                                GlanceModifier
                                    .fillMaxWidth()
                                    .padding(start = labelEdgePadding, end = labelEndPadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (showSearchIcon) {
                                SearchBarIcon(iconSize, textIconColorProvider)
                            }
                            if (showLabel) {
                                Box(modifier = GlanceModifier.padding(start = if (showSearchIcon) 8.dp else 0.dp)) {
                                    SearchBarLabel(textIconColorProvider)
                                }
                            }
                        }
                    }
                }

                if (insideButtons.isNotEmpty()) {
                    Box(
                        modifier =
                            GlanceModifier
                                .fillMaxSize()
                                .padding(end = actionLayout.slotEdgeInset),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalAlignment = Alignment.End,
                        ) {
                            insideButtons.forEachIndexed { index, action ->
                                Box(
                                    modifier =
                                        GlanceModifier
                                            .size(actionLayout.slotWidth)
                                            .clickable(context.customButtonWidgetClickAction(action)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SearchCustomButtonIcon(
                                        action = action,
                                        iconSize = iconSize,
                                        iconSizePx = iconSizePx,
                                        iconPackPackage = iconPackPackage,
                                        textIconColor = textIconColor,
                                        textIconColorProvider = textIconColorProvider,
                                    )
                                }
                                if (index != insideButtons.lastIndex) {
                                    Spacer(modifier = GlanceModifier.width(actionLayout.slotGap))
                                }
                            }
                        }
                    }
                }
            }

            if (showMicIcon) {
                SearchSideButton(
                    layout = actionLayout,
                    backgroundBitmap = sideButtonBackgroundBitmap,
                    useDefaultBackground = useDefaultBackground,
                    backgroundColorProvider = backgroundColorProvider,
                    cornerRadius = innerCornerRadius,
                    onClick = actionStartActivity(voiceLaunchIntent),
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_mic),
                        contentDescription = context.getString(R.string.desc_voice_search_icon),
                        modifier = GlanceModifier.size(iconSize),
                        colorFilter = ColorFilter.tint(textIconColorProvider),
                    )
                }
            }
            sideButtons.forEach { action ->
                SearchSideButton(
                    layout = actionLayout,
                    backgroundBitmap = sideButtonBackgroundBitmap,
                    useDefaultBackground = useDefaultBackground,
                    backgroundColorProvider = backgroundColorProvider,
                    cornerRadius = innerCornerRadius,
                    onClick = context.customButtonWidgetClickAction(action),
                ) {
                    SearchCustomButtonIcon(
                        action = action,
                        iconSize = iconSize,
                        iconSizePx = iconSizePx,
                        iconPackPackage = iconPackPackage,
                        textIconColor = textIconColor,
                        textIconColorProvider = textIconColorProvider,
                    )
                }
            }
        }
    }
}

/** A container beside the search bar, matching the bar's background and corners. */
@Composable
private fun SearchSideButton(
    layout: WidgetLayoutUtils.SearchActionLayout,
    backgroundBitmap: Bitmap?,
    useDefaultBackground: Boolean,
    backgroundColorProvider: ColorProvider,
    cornerRadius: Dp,
    onClick: Action,
    content: @Composable () -> Unit,
) {
    Spacer(modifier = GlanceModifier.width(layout.sideButtonGap))
    WidgetBarContainer(
        barHeight = layout.sideButtonSize,
        barWidth = layout.sideButtonSize,
        backgroundBitmap = backgroundBitmap,
        useDefaultBackground = useDefaultBackground,
        backgroundColorProvider = backgroundColorProvider,
        borderColorProvider = null,
        borderWidthDp = 0.dp,
        cornerRadius = cornerRadius,
        contentHorizontalPadding = 0.dp,
        contentAlignment = Alignment.Center,
        onClick = onClick,
        content = content,
    )
}

@Composable
private fun SearchCustomButtonIcon(
    action: CustomWidgetButtonAction,
    iconSize: Dp,
    iconSizePx: Int,
    iconPackPackage: String?,
    textIconColor: Color,
    textIconColorProvider: ColorProvider,
) {
    val context = LocalContext.current
    val icon =
        remember(
            action,
            iconPackPackage,
            iconSizePx,
            textIconColor,
            context.commandButtonIconKey(action),
            appIconCacheVersion.value,
        ) {
            rememberWidgetButtonIcon(
                context = context,
                action = action,
                iconSizePx = iconSizePx,
                textIconColor = textIconColor,
                iconPackPackage = iconPackPackage,
            )
        }
    val imageProvider =
        when {
            icon.bitmap != null -> ImageProvider(icon.bitmap)
            icon.drawableResId != null -> ImageProvider(icon.drawableResId)
            else -> ImageProvider(R.drawable.ic_widget_search) // Fallback
        }
    Image(
        provider = imageProvider,
        contentDescription = action.contentDescription(),
        modifier = GlanceModifier.size(iconSize),
        colorFilter =
            if (icon.shouldTint) {
                ColorFilter.tint(textIconColorProvider)
            } else {
                null
            },
    )
}

@Composable
private fun SearchBarIcon(
    iconSize: Dp,
    tint: ColorProvider,
) {
    val context = LocalContext.current
    // Glance has no offset; twice the nudge as bottom padding raises the centered logo by the nudge.
    Box(modifier = GlanceModifier.padding(bottom = WidgetLayoutUtils.searchLogoNudge(iconSize) * 2)) {
        Image(
            provider = ImageProvider(R.drawable.ic_quick_search_logo),
            contentDescription = context.getString(R.string.common_search),
            modifier = GlanceModifier.size(iconSize),
            colorFilter = ColorFilter.tint(tint),
        )
    }
}

@Composable
private fun SearchBarLabel(color: ColorProvider) {
    val context = LocalContext.current
    Text(
        text = context.getString(R.string.app_name),
        style =
            TextStyle(
                color = color,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            ),
        maxLines = 1,
    )
}

internal fun computeSafeOuterHorizontalPadding(
    widthDp: Dp,
    requestedPaddingDp: Float,
): Dp {
    val safeWidth = widthDp.value.finiteOr(WidgetLayoutUtils.DEFAULT_WIDTH_DP).coerceAtLeast(1f)
    val requested = requestedPaddingDp.finiteOr(0f).coerceAtLeast(0f)
    val maxPadding = ((safeWidth - MIN_RENDERABLE_WIDTH_DP) / 2f).coerceAtLeast(0f)
    return requested.coerceAtMost(maxPadding).dp
}

@Composable
private fun WidgetBarContainer(
    barHeight: Dp,
    barWidth: Dp? = null,
    backgroundBitmap: Bitmap?,
    useDefaultBackground: Boolean,
    backgroundColorProvider: ColorProvider,
    borderColorProvider: ColorProvider?,
    borderWidthDp: Dp,
    cornerRadius: Dp,
    contentHorizontalPadding: Dp,
    contentAlignment: Alignment,
    onClick: Action? = null,
    content: @Composable () -> Unit,
) {
    // The tap target is the bar itself, clipped to its corners, so the press ripple covers only
    // the bar and not the widget's empty space around it.
    val clickModifier = onClick?.let { GlanceModifier.clickable(it) } ?: GlanceModifier
    if (useDefaultBackground || backgroundBitmap != null) {
        Box(
            modifier =
                (barWidth?.let { GlanceModifier.width(it) } ?: GlanceModifier.fillMaxWidth())
                    .height(barHeight)
                    .background(
                        if (useDefaultBackground) {
                            ImageProvider(R.drawable.widget_quick_search_placeholder_outline)
                        } else {
                            ImageProvider(backgroundBitmap!!)
                        },
                    ).cornerRadius(cornerRadius)
                    .then(clickModifier)
                    .padding(horizontal = contentHorizontalPadding),
            contentAlignment = contentAlignment,
        ) {
            content()
        }
        return
    }

    val safeBorderWidth = borderWidthDp.coerceAtLeast(0.dp)
    val innerRadius = (cornerRadius - safeBorderWidth).coerceAtLeast(0.dp)
    Box(
        modifier =
            (barWidth?.let { GlanceModifier.width(it) } ?: GlanceModifier.fillMaxWidth())
                .height(barHeight)
                .background(borderColorProvider ?: backgroundColorProvider)
                .cornerRadius(cornerRadius)
                .then(clickModifier)
                .padding(safeBorderWidth),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                GlanceModifier
                    .fillMaxSize()
                    .background(backgroundColorProvider)
                    .cornerRadius(innerRadius)
                    .padding(horizontal = contentHorizontalPadding),
            contentAlignment = contentAlignment,
        ) {
            content()
        }
    }
}

internal fun isDefaultBackgroundStyle(config: WidgetPreferences): Boolean =
    nearlyEqual(config.borderRadiusDp, WidgetDefaults.BORDER_RADIUS_DP) &&
        nearlyEqual(config.borderWidthDp, WidgetDefaults.BORDER_WIDTH_DP) &&
        nearlyEqual(config.backgroundAlpha, WidgetDefaults.BACKGROUND_ALPHA) &&
        nearlyEqual(config.borderAlpha, WidgetDefaults.BORDER_ALPHA) &&
        config.theme == WidgetDefaults.THEME &&
        config.backgroundColor == WidgetDefaults.BACKGROUND_COLOR &&
        config.useDeviceThemeBackground == WidgetDefaults.USE_DEVICE_THEME_BACKGROUND &&
        config.borderColor == WidgetDefaults.BORDER_COLOR_ARGB &&
        config.borderColorOption == WidgetDefaults.BORDER_COLOR_OPTION

private fun nearlyEqual(
    first: Float,
    second: Float,
    epsilon: Float = DEFAULT_FLOAT_COMPARISON_EPSILON,
): Boolean = kotlin.math.abs(first - second) <= epsilon

internal fun deviceThemeBackgroundColorRes(backgroundAlpha: Float): Int {
    val clampedAlpha = backgroundAlpha.coerceIn(0f, 1f)
    if (nearlyEqual(clampedAlpha, WidgetDefaults.BACKGROUND_ALPHA)) {
        return R.color.quick_search_widget_device_primary
    }
    return WidgetMaterialYou.surfaceColorRes(clampedAlpha)
}

internal fun Float.finiteOr(default: Float): Float = if (isFinite()) this else default
