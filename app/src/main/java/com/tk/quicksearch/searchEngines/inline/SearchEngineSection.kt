package com.tk.quicksearch.searchEngines.inline

import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tk.quicksearch.app.navigation.excludeFromPageSwipe
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.overlay.LocalOverlayCards
import com.tk.quicksearch.overlay.overlayCard
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.core.SearchBarStyle
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.shared.searchTargetLongPress
import com.tk.quicksearch.searchEngines.shared.searchTargetLongPressLabel
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.searchEngines.compact.SearchEngineCard
import com.tk.quicksearch.searchEngines.extendToScreenEdges
import com.tk.quicksearch.searchEngines.shared.SearchTargetConstants
import com.tk.quicksearch.search.searchScreen.PredictedSubmitTarget
import com.tk.quicksearch.search.searchScreen.insetCardBackdrop
import com.tk.quicksearch.search.searchScreen.insetCardBackground
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.util.isLandscape
import com.tk.quicksearch.shared.util.isTablet
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm

/**
 * Hairline along the top of the full-bleed engine strip and the bands that match it. Kept faint so
 * it separates the strip from the results without reading as a glow over a dark background.
 */
@Composable
internal fun compactTopDividerColor(showWallpaperBackground: Boolean): Color =
    if (showWallpaperBackground) {
        AppColors.WallpaperDivider.copy(alpha = AppColors.WallpaperDivider.alpha * 0.5f)
    } else {
        AppColors.AccentTintLight
    }

internal object SearchEngineSectionConstants {
    val ICON_SIZE = SearchTargetConstants.DEFAULT_ICON_SIZE
    val SPACING = 20.dp
    val ROW_SPACING = DesignTokens.SpacingMedium
    val PREDICTION_HIGHLIGHT_HEIGHT_EXTRA = 12.dp
    val PREDICTION_HIGHLIGHT_WIDTH_EXTRA = 8.dp
    val PREDICTION_HIGHLIGHT_CONTENT_PADDING =
        (PREDICTION_HIGHLIGHT_WIDTH_EXTRA / 2) + DesignTokens.BorderWidth
    val COMPACT_TOP_DIVIDER_THICKNESS = DesignTokens.BorderWidth
    val SEARCH_ICON_SIZE = SearchTargetConstants.SEARCH_ICON_SIZE
    val HORIZONTAL_PADDING = SearchTargetConstants.HORIZONTAL_PADDING
    val VERTICAL_PADDING = SearchTargetConstants.VERTICAL_PADDING
    val SEARCH_ICON_SPACING = SearchTargetConstants.SEARCH_ICON_SPACING
    val TOOL_ICON_TEXT_SPACING = DesignTokens.SpacingSmall
    val TOOL_BUTTON_HORIZONTAL_PADDING = DesignTokens.SpacingLarge
    val TOOL_BUTTON_VERTICAL_PADDING = DesignTokens.SpacingMedium

    /** How far the card reaches up behind the bar it is attached to. */
    val INSET_CONTAINER_OVERLAP = InsetSearchBarGeometry.ContainerOverlap

    /** Trimmed row padding so the full engine row still fits inside the narrower inset strip. */
    val INSET_HORIZONTAL_PADDING = DesignTokens.SpacingSmall
}

@Composable
private fun InlineCardEnterAnimation(
    content: @Composable () -> Unit,
) {
    val enterState = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = enterState,
        enter =
            fadeIn(animationSpec = tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedEasing)),
    ) {
        content()
    }
}
/**
 * Composable section displaying search engine icons in a scrollable row.
 *
 * The section extends to screen edges by compensating for parent padding. Displays a fixed search
 * icon followed by scrollable engine icons.
 *
 * @param modifier Modifier for the section
 * @param query The current search query
 * @param enabledEngines List of enabled search engines to display
 * @param onSearchEngineClick Callback when a search engine is clicked
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchEngineIconsSection(
    modifier: Modifier = Modifier,
    query: String,
    enabledEngines: List<SearchTarget>,
    onSearchEngineClick: (String, SearchTarget) -> Unit,
    onSearchEngineLongPress: () -> Unit,
    externalScrollState: androidx.compose.foundation.lazy.LazyListState? = null,
    detectedShortcutTarget: SearchTarget? = null,
    onClearDetectedShortcut: () -> Unit = {},
    showWallpaperBackground: Boolean = false,
    showOverlayExpandChevron: Boolean = false,
    onOverlayExpandClick: (() -> Unit)? = null,
    isOverlayExpanded: Boolean = false,
    compactRowCount: Int = 1,
    predictedTarget: PredictedSubmitTarget? = null,
    appIconShape: AppIconShape = AppIconShape.DEFAULT,
    iconPackPackage: String? = null,
    toolActionLabel: String? = null,
    toolActionIcon: ImageVector? = null,
    toolActionAppIconPackage: String? = null,
    onToolActionClick: (() -> Unit)? = null,
    showOnlyToolAction: Boolean = false,
    useInsetContainer: Boolean = false,
    insetOverlap: Dp = SearchEngineSectionConstants.INSET_CONTAINER_OVERLAP,
    insetFullBleedFraction: () -> Float = { 0f },
    insetCardStyle: InsetCardStyle? = null,
) {
    val hasToolAction = toolActionLabel != null && onToolActionClick != null
    if (enabledEngines.isEmpty() && detectedShortcutTarget == null && !hasToolAction) return

    val scrollState = externalScrollState ?: rememberLazyListState()

    // Match compact section background with the persistent search bar for visual consistency.
    val backgroundColor =
        insetCardBackground(true, AppColors.getSearchEngineSectionBackground(showWallpaperBackground))
    if (detectedShortcutTarget != null) {
        // Check if query starts with the shortcut and remove it
        // The shortcut corresponds to the detected engine
        InlineCardEnterAnimation {
            Box(
                modifier =
                    modifier.extendToScreenEdges().padding(
                        horizontal = DesignTokens.SpacingXLarge,
                        vertical = DesignTokens.SpacingSmall,
                    ),
            ) {
                SearchEngineCard(
                    target = detectedShortcutTarget,
                    query = query,
                    onClick = { onSearchEngineClick(query, detectedShortcutTarget) },
                    onLongClick = onSearchEngineLongPress,
                    onClear = onClearDetectedShortcut,
                    showWallpaperBackground = showWallpaperBackground,
                    isPredicted =
                        (predictedTarget as? PredictedSubmitTarget.SearchTarget)?.targetId ==
                            detectedShortcutTarget.getId(),
                    appIconShape = appIconShape,
                    iconPackPackage = iconPackPackage,
                )
            }
        }
    } else {
        val compactTopDividerColor = compactTopDividerColor(showWallpaperBackground)
        // When the engines scroll sideways, the whole strip (padding included) belongs to that
        // scroll: a drag starting anywhere on it never becomes a Home page swipe.
        val engineRowScrolls = enabledEngines.size > EVENLY_SPACED_ENGINE_MAX_COUNT
        val sectionModifier = if (engineRowScrolls) modifier.excludeFromPageSwipe() else modifier
        val sectionContent: @Composable ColumnScope.() -> Unit = {
            if ((showOnlyToolAction || enabledEngines.isEmpty()) && hasToolAction) {
                AnimatedVisibility(
                    visible = true,
                    enter =
                        fadeIn(animationSpec = tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)),
                    exit =
                        fadeOut(animationSpec = tween(durationMillis = AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)),
                ) {
                    CompactToolActionContent(
                        label = toolActionLabel,
                        icon = toolActionIcon,
                        appIconPackage = toolActionAppIconPackage,
                        onClick = onToolActionClick,
                        addTopPadding = true,
                    )
                }
            } else {
                SearchEngineContent(
                    query = query,
                    useInsetContainer = useInsetContainer,
                    enabledEngines = enabledEngines,
                    scrollState = scrollState,
                    onSearchEngineClick = onSearchEngineClick,
                    onSearchEngineLongPress = onSearchEngineLongPress,
                    showOverlayExpandChevron = showOverlayExpandChevron,
                    onOverlayExpandClick = onOverlayExpandClick,
                    isOverlayExpanded = isOverlayExpanded,
                    compactRowCount = compactRowCount,
                    predictedTarget = predictedTarget,
                    appIconShape = appIconShape,
                    iconPackPackage = iconPackPackage,
                )
                AnimatedVisibility(
                    visible = hasToolAction,
                    enter =
                        fadeIn(animationSpec = tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)),
                    exit =
                        fadeOut(animationSpec = tween(durationMillis = AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)),
                ) {
                    CompactToolActionContent(
                        label = toolActionLabel ?: return@AnimatedVisibility,
                        icon = toolActionIcon,
                        appIconPackage = toolActionAppIconPackage,
                        onClick = onToolActionClick ?: return@AnimatedVisibility,
                        addTopPadding = false,
                    )
                }
            }
        }
        if (useInsetContainer) {
            InsetSearchCard(
                style = insetCardStyle ?: rememberInsetCardStyle(SearchBarStyle(), showWallpaperBackground),
                overlap = insetOverlap,
                fullBleedFraction = insetFullBleedFraction,
                modifier = sectionModifier,
                content = sectionContent,
            )
        } else if (LocalOverlayCards.current) {
            // The overlay floats the strip as a pill, as wide as its cards, with the cards' gap below
            // it (to the bottom search bar or the keyboard). Its edge stands in for the top hairline.
            // Once the hosted quick-action row (Number Keyboard, Call, …) shows below the engines,
            // the corners ease to the compact engine + bottom search bar card's radius. The tool action
            // row (Ask follow up, …) below the engines does the same, so the taller strip doesn't
            // round into a huge pill.
            var footerShown by remember { mutableStateOf(false) }
            val showsEngineRows = !((showOnlyToolAction || enabledEngines.isEmpty()) && hasToolAction)
            val toolRowBelowEngines = showsEngineRows && hasToolAction
            val cardFraction by
                animateFloatAsState(
                    targetValue = if (footerShown || toolRowBelowEngines) 1f else 0f,
                    animationSpec = tween(durationMillis = AppMotion.DurationStandard, easing = AppMotion.EmphasizedEasing),
                    label = "overlayEngineStripCorners",
                )
            // A second engine row must not make the pill rounder: keep the one-row pill's corners.
            val itemsPerRow = calculateItemsPerRow()
            val extraRowHeight =
                if (showsEngineRows && compactRowCount >= 2 &&
                    enabledEngines.size > EVENLY_SPACED_ENGINE_MAX_COUNT &&
                    enabledEngines.size > itemsPerRow
                ) {
                    SearchEngineSectionConstants.ICON_SIZE + SearchEngineSectionConstants.ROW_SPACING
                } else {
                    0.dp
                }
            val pillShape =
                remember(cardFraction, extraRowHeight) {
                    PillToCardShape(cardFraction, OverlayEngineCardCornerRadius, extraRowHeight)
                }
            Surface(
                modifier =
                    sectionModifier
                        .padding(bottom = DesignTokens.SpacingSmall)
                        .overlayCard(pillShape),
                // The pill takes the overlay cards' tone from overlayCard, as the search bar does.
                color = Color.Transparent,
                shape = pillShape,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    sectionContent()
                    LocalSearchEngineAreaFooter.current?.let { footer ->
                        Column(
                            modifier = Modifier.fillMaxWidth().onSizeChanged { footerShown = it.height > 0 },
                            content = footer,
                        )
                    }
                }
            }
        } else {
            Surface(
                modifier = sectionModifier.extendToScreenEdges().insetCardBackdrop(true, RectangleShape),
                color = backgroundColor,
                shape = RectangleShape,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        color = compactTopDividerColor,
                        thickness = SearchEngineSectionConstants.COMPACT_TOP_DIVIDER_THICKNESS,
                    )
                    sectionContent()
                    LocalSearchEngineAreaFooter.current?.invoke(this)
                }
            }
        }
    }
}

/** Internal composable for the search engine section content. */
@Composable
private fun SearchEngineContent(
    query: String,
    useInsetContainer: Boolean,
    enabledEngines: List<SearchTarget>,
    scrollState: androidx.compose.foundation.lazy.LazyListState,
    onSearchEngineClick: (String, SearchTarget) -> Unit,
    onSearchEngineLongPress: () -> Unit,
    showOverlayExpandChevron: Boolean,
    onOverlayExpandClick: (() -> Unit)?,
    isOverlayExpanded: Boolean,
    compactRowCount: Int,
    predictedTarget: PredictedSubmitTarget?,
    appIconShape: AppIconShape,
    iconPackPackage: String?,
) {
    val view = LocalView.current
    val singleEngine = enabledEngines.singleOrNull()
    val singleEngineLongPress = searchTargetLongPress(singleEngine, { query }, onSearchEngineLongPress)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (singleEngine != null) {
                        Modifier.combinedClickable(
                            role = Role.Button,
                            onClick = {
                                hapticConfirm(view)()
                                onSearchEngineClick(query, singleEngine)
                            },
                            onLongClickLabel = searchTargetLongPressLabel(singleEngine),
                            onLongClick = singleEngineLongPress,
                        )
                    } else {
                        Modifier
                    },
                ).padding(
                    horizontal =
                        if (useInsetContainer) {
                            SearchEngineSectionConstants.INSET_HORIZONTAL_PADDING
                        } else {
                            SearchEngineSectionConstants.HORIZONTAL_PADDING
                        },
                    vertical = SearchEngineSectionConstants.VERTICAL_PADDING,
                ),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showOverlayExpandChevron) {
            OverlayExpandChevron(
                onOverlayExpandClick = onOverlayExpandClick,
                isOverlayExpanded = isOverlayExpanded,
            )
            // The 48dp icon button already pads the chevron; only the bare icon needs a gap.
            if (onOverlayExpandClick == null) {
                Spacer(modifier = Modifier.width(SearchEngineSectionConstants.SEARCH_ICON_SPACING))
            }
        }

        ScrollableEngineIcons(
            query = query,
            enabledEngines = enabledEngines,
            scrollState = scrollState,
            onSearchEngineClick = onSearchEngineClick,
            onSearchEngineLongPress = onSearchEngineLongPress,
            compactRowCount = compactRowCount,
            predictedTarget = predictedTarget,
            appIconShape = appIconShape,
            iconPackPackage = iconPackPackage,
        )
    }
}

@Composable
private fun CompactToolActionContent(
    label: String,
    icon: ImageVector?,
    appIconPackage: String?,
    onClick: () -> Unit,
    addTopPadding: Boolean,
) {
    val view = LocalView.current
    val appIconResult = if (appIconPackage != null) rememberAppIcon(appIconPackage) else null
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    start = SearchEngineSectionConstants.HORIZONTAL_PADDING,
                    end = SearchEngineSectionConstants.HORIZONTAL_PADDING,
                    top =
                        if (addTopPadding) {
                            SearchEngineSectionConstants.VERTICAL_PADDING
                        } else {
                            0.dp
                        },
                    bottom = SearchEngineSectionConstants.VERTICAL_PADDING,
                ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = AppShapes.inlineInput,
            color = AppColors.InlineEngineHighlightBackground,
            border = BorderStroke(DesignTokens.BorderWidth, AppColors.InlineEngineHighlightBorder),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        role = Role.Button,
                        onClick = {
                            hapticConfirm(view)()
                            onClick()
                        },
                    ),
        ) {
            Row(
                modifier =
                    Modifier.padding(
                        horizontal = SearchEngineSectionConstants.TOOL_BUTTON_HORIZONTAL_PADDING,
                        vertical = SearchEngineSectionConstants.TOOL_BUTTON_VERTICAL_PADDING,
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (appIconResult?.bitmap != null) {
                    Image(
                        bitmap = appIconResult.bitmap,
                        contentDescription = null,
                        modifier = Modifier.size(SearchEngineSectionConstants.ICON_SIZE),
                    )
                    Spacer(modifier = Modifier.width(SearchEngineSectionConstants.TOOL_ICON_TEXT_SPACING))
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SearchEngineSectionConstants.ICON_SIZE),
                    )
                    Spacer(modifier = Modifier.width(SearchEngineSectionConstants.TOOL_ICON_TEXT_SPACING))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun OverlayExpandChevron(
    onOverlayExpandClick: (() -> Unit)?,
    isOverlayExpanded: Boolean,
) {
    val imageVector =
        if (isOverlayExpanded) {
            MaterialSymbols.ExpandLess
        } else {
            MaterialSymbols.ExpandMore
        }
    val contentDescription =
        if (isOverlayExpanded) {
            stringResource(R.string.desc_collapse)
        } else {
            stringResource(R.string.desc_expand)
        }
    val icon: @Composable () -> Unit = {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = Modifier.size(SearchEngineSectionConstants.SEARCH_ICON_SIZE),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (onOverlayExpandClick != null) {
        AppIconButton(onClick = onOverlayExpandClick, tooltip = contentDescription, content = icon)
    } else {
        icon()
    }
}

/** Scrollable row of search engine icons. Calculates item width to fit 7 items per visible row on phones. */
@Composable
private fun ScrollableEngineIcons(
    query: String,
    enabledEngines: List<SearchTarget>,
    scrollState: androidx.compose.foundation.lazy.LazyListState,
    onSearchEngineClick: (String, SearchTarget) -> Unit,
    onSearchEngineLongPress: () -> Unit,
    compactRowCount: Int,
    predictedTarget: PredictedSubmitTarget?,
    appIconShape: AppIconShape,
    iconPackPackage: String?,
) {
    val currentQuery = rememberUpdatedState(query)
    val queryProvider = remember { { currentQuery.value } }
    enabledEngines.singleOrNull()?.let { engine ->
        SingleEngineLabel(
            engine = engine,
            query = query,
            appIconShape = appIconShape,
            iconPackPackage = iconPackPackage,
        )
        return
    }
    if (enabledEngines.size <= EVENLY_SPACED_ENGINE_MAX_COUNT) {
        EvenlySpacedEngineRow(
            query = queryProvider,
            enabledEngines = enabledEngines,
            onSearchEngineClick = onSearchEngineClick,
            onSearchEngineLongPress = onSearchEngineLongPress,
            predictedTarget = predictedTarget,
            appIconShape = appIconShape,
            iconPackPackage = iconPackPackage,
        )
        return
    }
    val resolvedRowCount = compactRowCount.coerceIn(1, 2)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val itemsPerRow = calculateItemsPerRow()
        val itemWidthDp = calculateItemWidth(maxWidth, itemsPerRow)

        if (resolvedRowCount == 2) {
            val columns = buildTwoRowColumns(enabledEngines, itemsPerRow)
            val hasSecondRowItems = columns.any { it.bottom != null }
            val visibleRowCount = if (hasSecondRowItems) 2 else 1
            val predictedTargetId = (predictedTarget as? PredictedSubmitTarget.SearchTarget)?.targetId
            val hasPredictedItem = predictedTargetId != null && enabledEngines.any { it.getId() == predictedTargetId }
            val predictionHighlightExtraHeight =
                if (hasPredictedItem && visibleRowCount == 1) {
                    SearchEngineSectionConstants.PREDICTION_HIGHLIGHT_HEIGHT_EXTRA
                } else {
                    0.dp
                }
            LazyRow(
                state = scrollState,
                horizontalArrangement = Arrangement.spacedBy(SearchEngineSectionConstants.SPACING),
                contentPadding =
                    PaddingValues(
                        horizontal = SearchEngineSectionConstants.PREDICTION_HIGHLIGHT_CONTENT_PADDING,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(
                            (SearchEngineSectionConstants.ICON_SIZE * visibleRowCount) +
                                (if (visibleRowCount == 2) SearchEngineSectionConstants.ROW_SPACING else 0.dp) +
                                predictionHighlightExtraHeight,
                        ),
            ) {
                rowItems(
                    items = columns,
                    key = { column ->
                        "${column.top?.getId().orEmpty()}|${column.bottom?.getId().orEmpty()}"
                    },
                ) { column ->
                    Column(
                        verticalArrangement =
                            Arrangement.spacedBy(SearchEngineSectionConstants.ROW_SPACING),
                    ) {
                        column.top?.let { topEngine ->
                            SearchEngineIconItem(
                                engine = topEngine,
                                query = queryProvider,
                                iconSize = SearchEngineSectionConstants.ICON_SIZE,
                                itemWidth = itemWidthDp,
                                onSearchEngineClick = onSearchEngineClick,
                                onSearchEngineLongPress = onSearchEngineLongPress,
                                isPredicted =
                                    (predictedTarget as? PredictedSubmitTarget.SearchTarget)
                                        ?.targetId == topEngine.getId(),
                                appIconShape = appIconShape,
                                iconPackPackage = iconPackPackage,
                            )
                        }
                        column.bottom?.let { bottomEngine ->
                            SearchEngineIconItem(
                                engine = bottomEngine,
                                query = queryProvider,
                                iconSize = SearchEngineSectionConstants.ICON_SIZE,
                                itemWidth = itemWidthDp,
                                onSearchEngineClick = onSearchEngineClick,
                                onSearchEngineLongPress = onSearchEngineLongPress,
                                isPredicted =
                                    (predictedTarget as? PredictedSubmitTarget.SearchTarget)
                                        ?.targetId == bottomEngine.getId(),
                                appIconShape = appIconShape,
                                iconPackPackage = iconPackPackage,
                            )
                        }
                    }
                }
            }
        } else {
            LazyRow(
                state = scrollState,
                horizontalArrangement = Arrangement.spacedBy(SearchEngineSectionConstants.SPACING),
                contentPadding =
                    PaddingValues(
                        horizontal = SearchEngineSectionConstants.PREDICTION_HIGHLIGHT_CONTENT_PADDING,
                    ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowItems(
                    items = enabledEngines,
                    key = { engine -> engine.getId() },
                ) { engine ->
                    SearchEngineIconItem(
                        engine = engine,
                        query = queryProvider,
                        iconSize = SearchEngineSectionConstants.ICON_SIZE,
                        itemWidth = itemWidthDp,
                        onSearchEngineClick = onSearchEngineClick,
                        onSearchEngineLongPress = onSearchEngineLongPress,
                        isPredicted =
                            (predictedTarget as? PredictedSubmitTarget.SearchTarget)?.targetId ==
                                engine.getId(),
                        appIconShape = appIconShape,
                        iconPackPackage = iconPackPackage,
                    )
                }
            }
        }
    }
}

/**
 * Calculates the width for each search engine icon item. Formula: (available width - total spacing)
 * / number of items
 */
@Composable
private fun calculateItemWidth(maxWidth: androidx.compose.ui.unit.Dp, itemsPerRow: Int): androidx.compose.ui.unit.Dp {
    val totalSpacing = SearchEngineSectionConstants.SPACING * (itemsPerRow - 1)
    val totalHorizontalContentPadding = SearchEngineSectionConstants.PREDICTION_HIGHLIGHT_CONTENT_PADDING * 2
    return (maxWidth - totalSpacing - totalHorizontalContentPadding) / itemsPerRow
}

@Composable
private fun calculateItemsPerRow(): Int =
    when {
        isTablet() && isLandscape() -> 10
        isTablet() -> 8
        else -> 7
    }

private data class TwoRowColumn(
    val top: SearchTarget?,
    val bottom: SearchTarget?,
)

private fun buildTwoRowColumns(
    engines: List<SearchTarget>,
    itemsPerRow: Int,
): List<TwoRowColumn> {
    if (engines.isEmpty()) return emptyList()

    val pageSize = itemsPerRow * 2
    return buildList {
        engines.chunked(pageSize).forEach { page ->
            val topRow = page.take(itemsPerRow)
            val bottomRow = page.drop(itemsPerRow)
            val columnCount = maxOf(topRow.size, bottomRow.size)
            repeat(columnCount) { index ->
                add(
                    TwoRowColumn(
                        top = topRow.getOrNull(index),
                        bottom = bottomRow.getOrNull(index),
                    ),
                )
            }
        }
    }
}

/** The compact engine + bottom search bar card's fixed corner radius (InsetSearchCard). */
private val OverlayEngineCardCornerRadius = SearchBarStyle.DEFAULT_CORNER_RADIUS_DP.dp

/**
 * A full pill at [cardFraction] 0, easing to [cardCornerRadius] corners at 1, whatever its height.
 * [extraRowHeight] is height beyond the first engine row (a second row), left out of the pill
 * radius so two rows keep the one-row pill's corners.
 */
private class PillToCardShape(
    private val cardFraction: Float,
    private val cardCornerRadius: Dp,
    private val extraRowHeight: Dp = 0.dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val extraRowPx = with(density) { extraRowHeight.toPx() }
        val pillRadius = ((size.height - extraRowPx).coerceAtLeast(0f) / 2f).coerceAtMost(size.width / 2f)
        val cardRadius = with(density) { cardCornerRadius.toPx() }.coerceAtMost(pillRadius)
        val radius = pillRadius + (cardRadius - pillRadius) * cardFraction
        return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radius)))
    }

    override fun equals(other: Any?): Boolean =
        other is PillToCardShape &&
            other.cardFraction == cardFraction &&
            other.cardCornerRadius == cardCornerRadius &&
            other.extraRowHeight == extraRowHeight

    override fun hashCode(): Int =
        31 * (31 * cardFraction.hashCode() + cardCornerRadius.hashCode()) + extraRowHeight.hashCode()
}
