package com.tk.quicksearch.widgets.utils

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import com.tk.quicksearch.shared.ui.theme.AppShapes
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.WallpaperUtils
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonIcon
import com.tk.quicksearch.widgets.mediaControlsWidget.MediaControlsWidgetPreview
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetPreview
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetPreview
import com.tk.quicksearch.widgets.searchWidget.MicAction

/** The home screen wallpaper to draw widget previews on, or null without wallpaper access. */
@Composable
fun rememberWidgetPreviewWallpaper(): ImageBitmap? {
    val context = LocalContext.current
    val hasWallpaperAccess = remember(context) { WallpaperUtils.hasWallpaperAccessPermission(context) }
    val wallpaperBitmap by
        produceState<ImageBitmap?>(
            initialValue =
                if (hasWallpaperAccess) {
                    WallpaperUtils.getCachedWallpaperBitmap()?.asImageBitmap()
                } else {
                    null
                },
            key1 = hasWallpaperAccess,
        ) {
            value =
                if (hasWallpaperAccess) {
                    WallpaperUtils.getCachedWallpaperBitmap()?.asImageBitmap()
                        ?: WallpaperUtils.getWallpaperBitmap(context)?.asImageBitmap()
                } else {
                    null
                }
        }
    return wallpaperBitmap
}

@Composable
fun WidgetPreviewCard(
    state: WidgetPreferences,
    widgetVariant: WidgetVariant = WidgetVariant.STANDARD,
    /** The launcher's scale for the placed widget's content; see [launcherWidgetContentScale]. */
    launcherContentScale: Float = 1f,
) {
    val previewState = state.enforceVariantConstraints(widgetVariant)
    val wallpaperBitmap = rememberWidgetPreviewWallpaper()
    if (widgetVariant == WidgetVariant.MEDIA_CONTROLS) {
        MediaControlsWidgetPreview(state = previewState, wallpaperBitmap = wallpaperBitmap)
        return
    }
    if (widgetVariant == WidgetVariant.NOTE) {
        NoteWidgetPreview(state = previewState, wallpaperBitmap = wallpaperBitmap)
        return
    }
    if (widgetVariant == WidgetVariant.AT_A_GLANCE) {
        AtAGlanceWidgetPreview(
            state = previewState,
            wallpaperBitmap = wallpaperBitmap,
            launcherContentScale = launcherContentScale,
        )
        return
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        SearchBarWidgetPreview(
            previewState = previewState,
            widgetVariant = widgetVariant,
            wallpaperBitmap = wallpaperBitmap,
            measuredWidth = maxWidth - PREVIEW_WALLPAPER_HORIZONTAL_PADDING * 2,
        )
    }
}

/** The search bar and Custom Buttons previews; [measuredWidth] is the room the bar gets on screen. */
@Composable
private fun SearchBarWidgetPreview(
    previewState: WidgetPreferences,
    widgetVariant: WidgetVariant,
    wallpaperBitmap: ImageBitmap?,
    measuredWidth: androidx.compose.ui.unit.Dp,
) {
    val context = LocalContext.current
    val colors = calculatePreviewColors(previewState)
    val borderShape = RoundedCornerShape(previewState.borderRadiusDp.dp)
    val shouldShowBorder = previewState.borderWidthDp >= WidgetConfigConstants.BORDER_VISIBILITY_THRESHOLD
    val iconPackPackage =
        remember(context) {
            UserAppPreferences(context).uiPreferences.getSelectedIconPackPackage()
        }
    val previewWidth = WidgetLayoutUtils.DEFAULT_WIDTH_DP.dp
    val outerHorizontalPadding =
        computeSafePreviewOuterPadding(
            previewWidth = previewWidth,
            requestedPaddingDp = previewState.internalHorizontalPaddingDp,
        )
    val verticalInset = previewState.internalVerticalPaddingDp.finiteOr(0f).dp
    val innerHorizontalPadding = WidgetConfigConstants.PREVIEW_INNER_PADDING
    val customButtons = previewState.customButtons.filterNotNull()
    val iconSize =
        if (widgetVariant == WidgetVariant.STANDARD) {
            WidgetLayoutUtils.SEARCH_BAR_ICON_BASE_DP.dp * previewState.iconSizeScale
        } else {
            WidgetConfigConstants.PREVIEW_ICON_SIZE * previewState.iconSizeScale
        }
    // Shows every row the buttons need at the width the preview has; the placed widget shows as many
    // rows as its height allows.
    val customButtonsGrid =
        if (widgetVariant == WidgetVariant.CUSTOM_BUTTONS_ONLY) {
            WidgetLayoutUtils.customButtonsGrid(
                count = customButtons.size,
                availableWidth = measuredWidth - (outerHorizontalPadding + WidgetLayoutUtils.customButtonsInset) * 2,
                gap = WidgetLayoutUtils.customButtonsGap(customButtons.size, measuredWidth),
                cellSize = WidgetLayoutUtils.customButtonCellSize(iconSize),
            )
        } else {
            null
        }
    val previewBarHeight =
        ((customButtonsGrid?.barHeight ?: WidgetConfigConstants.PREVIEW_HEIGHT) - (verticalInset * 2)).coerceAtLeast(1.dp)
    val showMic = previewState.micAction != MicAction.OFF
    val searchShortcuts = if (widgetVariant == WidgetVariant.STANDARD) {
        customButtons.take(
            WidgetLayoutUtils.searchShortcutCapacity(
                widgetWidth = previewWidth,
                innerWidth = previewWidth - outerHorizontalPadding * 2,
                showLabel = previewState.showLabel,
                showSearchIcon = previewState.showSearchIcon,
                iconSize = iconSize,
                showMic = showMic,
            ),
        )
    } else {
        emptyList()
    }
    // Mirrors WidgetContent: the bar and its side buttons (the mic, or with the mic off each custom
    // button) sit inside a pill that carries the theme and border, every corner concentric with it.
    val isSearchBar = widgetVariant == WidgetVariant.STANDARD
    val innerBarHeight =
        if (isSearchBar) WidgetLayoutUtils.searchBarHeightInGroup(previewBarHeight) else previewBarHeight
    val groupShape =
        RoundedCornerShape(WidgetLayoutUtils.searchGroupCornerRadius(previewState.borderRadiusDp.dp, previewBarHeight))
    val innerShape =
        RoundedCornerShape(WidgetLayoutUtils.searchInnerCornerRadius(previewState.borderRadiusDp.dp, previewBarHeight))
    val barShape = if (isSearchBar) innerShape else borderShape
    val actionLayout = WidgetLayoutUtils.searchActionLayout(innerBarHeight)
    val insideShortcuts = if (showMic) searchShortcuts else emptyList()
    val sideShortcuts = if (isSearchBar && !showMic) searchShortcuts else emptyList()
    val showMicCircle = isSearchBar && showMic
    val actionsReserve = actionLayout.buttonsReserve(insideShortcuts.size)
    val labelEndPadding = maxOf(innerHorizontalPadding, actionsReserve + DesignTokens.SpacingSmall)

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(previewBarHeight + (PREVIEW_WALLPAPER_VERTICAL_PADDING * 2))
                .clip(AppShapes.large)
                .then(
                    wallpaperBitmap?.let { bitmap ->
                        Modifier.paint(
                            painter = BitmapPainter(bitmap),
                            sizeToIntrinsics = false,
                            contentScale = ContentScale.Crop,
                        )
                    } ?: Modifier,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = outerHorizontalPadding + PREVIEW_WALLPAPER_HORIZONTAL_PADDING,
                        end = outerHorizontalPadding + PREVIEW_WALLPAPER_HORIZONTAL_PADDING,
                    )
                    .height(previewBarHeight)
                    .then(
                        if (isSearchBar) {
                            Modifier
                                .background(
                                    colors.outerLayer.copy(alpha = colors.background.alpha * PREVIEW_GROUP_CONTAINER_ALPHA),
                                    groupShape,
                                )
                                .then(
                                    if (shouldShowBorder) {
                                        Modifier.border(
                                            width = previewState.borderWidthDp.dp,
                                            color = colors.border,
                                            shape = groupShape,
                                        )
                                    } else {
                                        Modifier
                                    },
                                ).padding(WidgetLayoutUtils.searchGroupPadding)
                        } else {
                            Modifier
                        },
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(innerBarHeight)
                        .background(colors.background, shape = barShape)
                        .then(
                            if (shouldShowBorder && !isSearchBar) {
                                Modifier.border(
                                    width = previewState.borderWidthDp.dp,
                                    color = colors.border,
                                    shape = borderShape,
                                )
                            } else {
                                Modifier
                            },
                        ),
            ) {
                if (widgetVariant == WidgetVariant.STANDARD && previewState.iconAlignLeft) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewState.showLabel) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(
                                    start =
                                        if (actionsReserve > 0.dp && previewState.showSearchIcon) {
                                            actionLayout.searchIconReserve
                                        } else {
                                            innerHorizontalPadding
                                        },
                                    end = if (actionsReserve > 0.dp) labelEndPadding else innerHorizontalPadding,
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    color = colors.searchIcon,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                )
                            }
                        }

                        if (previewState.showSearchIcon) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(start = actionLayout.slotEdgeInset),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    modifier = Modifier.size(actionLayout.slotWidth),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    PreviewSearchIcon(iconSize = iconSize, tint = colors.searchIcon)
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(
                                    start = innerHorizontalPadding,
                                    end = labelEndPadding,
                                ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (widgetVariant == WidgetVariant.STANDARD && previewState.showSearchIcon) {
                            PreviewSearchIcon(iconSize = iconSize, tint = colors.searchIcon)
                        }
                        if (widgetVariant == WidgetVariant.STANDARD && previewState.showLabel) {
                            Text(
                                text = stringResource(R.string.app_name),
                                modifier =
                                    Modifier.padding(
                                        start =
                                            if (previewState.showSearchIcon) {
                                                WidgetConfigConstants.PREVIEW_ICON_TEXT_SPACING
                                            } else {
                                                0.dp
                                            },
                                    ),
                                color = colors.searchIcon,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }

                when (widgetVariant) {
                    WidgetVariant.STANDARD -> {
                        if (insideShortcuts.isNotEmpty()) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(end = actionLayout.slotEdgeInset),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(actionLayout.slotGap),
                                ) {
                                    insideShortcuts.forEach { action ->
                                        Box(
                                            modifier = Modifier.size(actionLayout.slotWidth),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CustomWidgetButtonIcon(
                                                action = action,
                                                iconSize = iconSize,
                                                iconPackPackage = iconPackPackage,
                                                tintColor = colors.textIcon,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    WidgetVariant.CUSTOM_BUTTONS_ONLY -> {
                        val placeholderIcons =
                            listOf(
                                R.drawable.ic_widget_contact,
                                R.drawable.ic_widget_apps,
                                R.drawable.ic_widget_folder,
                                R.drawable.ic_widget_file,
                                R.drawable.ic_widget_shortcut,
                                R.drawable.ic_widget_settings,
                            )
                        val grid = customButtonsGrid ?: WidgetLayoutUtils.CustomButtonsGrid(columns = 0, rows = 1)
                        val touchSpace = grid.cellSize
                        val visibleButtons = customButtons.take(grid.capacity)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = WidgetLayoutUtils.customButtonsInset),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (visibleButtons.isNotEmpty()) {
                                    // Each row keeps a full row's spacing, so columns line up and a short last row centers.
                                    val columns = minOf(grid.columns, visibleButtons.size).coerceAtLeast(1)
                                    val contentWidth = measuredWidth - (outerHorizontalPadding + WidgetLayoutUtils.customButtonsInset) * 2
                                    val gap = ((contentWidth - touchSpace * columns) / (columns + 1)).coerceAtLeast(0.dp)
                                    visibleButtons.chunked(columns).forEach { rowButtons ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            rowButtons.forEach { action ->
                                                Box(
                                                    modifier =
                                                        Modifier
                                                            .padding(horizontal = gap / 2)
                                                            .size(touchSpace),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    CustomWidgetButtonIcon(
                                                        action = action,
                                                        iconSize = iconSize,
                                                        iconPackPackage = iconPackPackage,
                                                        tintColor = colors.textIcon,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                    ) {
                                        placeholderIcons.take(grid.columns).forEach { iconRes ->
                                            Box(
                                                modifier = Modifier.size(touchSpace),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = iconRes),
                                                    contentDescription = null,
                                                    tint = colors.textIcon,
                                                    modifier = Modifier.size(iconSize),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    WidgetVariant.MEDIA_CONTROLS,
                    WidgetVariant.NOTE,
                    WidgetVariant.AT_A_GLANCE,
                    -> Unit
                }
            }
            if (showMicCircle) {
                PreviewSideButton(actionLayout, colors.background, innerShape) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_widget_mic),
                        contentDescription = stringResource(R.string.desc_voice_search_icon),
                        tint = colors.searchIcon,
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
            sideShortcuts.forEach { action ->
                PreviewSideButton(actionLayout, colors.background, innerShape) {
                    CustomWidgetButtonIcon(
                        action = action,
                        iconSize = iconSize,
                        iconPackPackage = iconPackPackage,
                        tintColor = colors.textIcon,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewSearchIcon(
    iconSize: Dp,
    tint: Color,
) {
    Icon(
        painter = painterResource(id = R.drawable.ic_widget_search),
        contentDescription = stringResource(R.string.common_search),
        tint = tint,
        modifier = Modifier.size(iconSize),
    )
}

/** Preview twin of a container beside the search bar, matching the bar's background and corners. */
@Composable
private fun PreviewSideButton(
    layout: WidgetLayoutUtils.SearchActionLayout,
    background: Color,
    shape: androidx.compose.ui.graphics.Shape,
    content: @Composable () -> Unit,
) {
    Spacer(modifier = Modifier.width(layout.sideButtonGap))
    Box(
        modifier = Modifier.size(layout.sideButtonSize).background(background, shape),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Matches the widget's outer pill, which is the theme background at half its opacity. */
private const val PREVIEW_GROUP_CONTAINER_ALPHA = 0.5f

private fun computeSafePreviewOuterPadding(
    previewWidth: androidx.compose.ui.unit.Dp,
    requestedPaddingDp: Float,
): androidx.compose.ui.unit.Dp {
    val safeWidth = previewWidth.value.finiteOr(WidgetLayoutUtils.DEFAULT_WIDTH_DP).coerceAtLeast(1f)
    val requested = requestedPaddingDp.finiteOr(0f).coerceAtLeast(0f)
    val maxPadding = ((safeWidth - PREVIEW_MIN_RENDERABLE_WIDTH_DP) / 2f).coerceAtLeast(0f)
    return requested.coerceAtMost(maxPadding).dp
}

private fun Float.finiteOr(default: Float): Float = if (isFinite()) this else default

private const val PREVIEW_MIN_RENDERABLE_WIDTH_DP = 48f
private val PREVIEW_WALLPAPER_HORIZONTAL_PADDING = 8.dp
private val PREVIEW_WALLPAPER_VERTICAL_PADDING = 16.dp

private data class PreviewColors(
    val background: Color,
    val border: Color,
    val textIcon: Color,
    val searchIcon: Color,
    /** The outer layer's color; drawn at the background's opacity. */
    val outerLayer: Color,
)

@Composable
private fun calculatePreviewColors(state: WidgetPreferences): PreviewColors {
    val isSystemInDarkTheme = isSystemInDarkTheme()
    val context = LocalContext.current

    // Determine effective theme based on user selection
    val effectiveTheme =
        when (state.theme) {
            WidgetTheme.SYSTEM -> if (isSystemInDarkTheme) WidgetTheme.DARK else WidgetTheme.LIGHT
            else -> state.theme
        }

    val customBackgroundColor = state.backgroundColor?.let(::Color)
    val deviceThemeBackgroundColor =
        if (state.useDeviceThemeBackground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Matches res/color*-v31/quick_search_widget_device_primary: Material surface tones.
            Color(
                context.getColor(
                    if (isSystemInDarkTheme) {
                        android.R.color.system_neutral2_800
                    } else {
                        android.R.color.system_neutral2_100
                    },
                ),
            )
        } else {
            null
        }
    val resolvedCustomBackgroundColor = deviceThemeBackgroundColor ?: customBackgroundColor
    val background =
        resolvedCustomBackgroundColor?.copy(alpha = state.backgroundAlpha)
            ?: WidgetColorUtils.getBackgroundColor(
                effectiveTheme,
                state.backgroundAlpha,
            )
    val accent = LocalWidgetAccent.current ?: WidgetAccent.System
    val isDarkBackground =
        resolvedCustomBackgroundColor?.let { it.luminance() < 0.5f } ?: (effectiveTheme == WidgetTheme.DARK)
    val border =
        if (state.borderColorOption == BorderColorOption.DEVICE_THEME && deviceThemeBackgroundColor != null) {
            deviceThemeBackgroundColor.copy(alpha = state.borderAlpha.coerceAtMost(0.4f))
        } else {
            WidgetColorUtils.getBorderColor(
                state.borderColor,
                state.borderAlpha,
                effectiveTheme,
                state.borderColorOption,
                accentColor = accent.color(context, isDarkBackground),
            )
        }
    val themeTextIcon =
        WidgetColorUtils.getTextIconColor(
            state.theme,
            state.backgroundAlpha,
            state.textIconColorOverride,
            customBackgroundColor = resolvedCustomBackgroundColor,
            isSystemInDarkTheme,
        )
    // themeTextIcon already follows the current light or dark mode, so its tone picks the accent shade.
    val searchIcon = accent.color(context, onDarkBackground = themeTextIcon.luminance() > 0.5f)
    val textIcon = if (state.textIconColorOverride == TextIconColorOverride.ACCENT) searchIcon else themeTextIcon
    return PreviewColors(
        background = background,
        border = border,
        textIcon = textIcon,
        searchIcon = searchIcon,
        outerLayer =
            if (state.outerLayerColor == OuterLayerColor.ACCENT) accent.color(context, isDarkBackground) else background,
    )
}
