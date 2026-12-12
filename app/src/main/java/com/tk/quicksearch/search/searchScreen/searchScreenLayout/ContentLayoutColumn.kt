package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import com.tk.quicksearch.shared.ui.theme.DesignTokens
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.search.core.ItemPriorityConfig
import com.tk.quicksearch.widgetsPanel.HomeWidgetStack
import com.tk.quicksearch.widgetsPanel.LocalHomeWidgetHost
import com.tk.quicksearch.widgetsPanel.rememberHomePinnedWidgets
import com.tk.quicksearch.widgetsPanel.rememberHomeWidgetHost

private val ContentItemSpacing = DesignTokens.SpacingMedium

/**
 * Lays out the search content in [layoutOrder], with top matches first (or last when
 * [isReversed]) and the deferred search history after the items. When Home widgets are pinned the
 * items go through [HomeWidgetStack], which interleaves the widgets.
 *
 * [endsWithOverlayAppGrid] evens out the space around an app grid that ends the overlay's results;
 * a grid shown as a top match sits closer to the row above it than the Apps section does.
 */
@Composable
internal fun ContentLayoutColumn(
    layoutOrder: List<ItemPriorityConfig.ItemType>,
    isReversed: Boolean,
    showTopMatchesSection: Boolean,
    showHomeWidgets: Boolean,
    isOverlayPresentation: Boolean,
    endsWithOverlayAppGrid: Boolean,
    isScrollInProgress: () -> Boolean,
    modifier: Modifier,
    topMatches: @Composable () -> Unit,
    deferredSearchHistory: @Composable () -> Unit,
    item: @Composable (ItemPriorityConfig.ItemType) -> Unit,
) {
    val homeWidgets = rememberHomePinnedWidgets(enabled = !isOverlayPresentation)
    // The container only depends on whether any widget is pinned, so typing a query keeps the same
    // layout tree instead of rebuilding every section.
    val sharedHomeWidgetHost = LocalHomeWidgetHost.current
    val homeWidgetHost = if (homeWidgets.isNotEmpty()) sharedHomeWidgetHost ?: rememberHomeWidgetHost() else null

    if (homeWidgetHost != null) {
        HomeWidgetStack(
            layoutOrder = layoutOrder,
            isReversed = isReversed,
            widgets = homeWidgets,
            showWidgets = showHomeWidgets,
            host = homeWidgetHost,
            spacing = ContentItemSpacing,
            isScrollInProgress = isScrollInProgress,
            modifier = modifier,
            leadingContent = {
                if (showTopMatchesSection && !isReversed) topMatches()
            },
            trailingContent = {
                deferredSearchHistory()
                if (showTopMatchesSection && isReversed) topMatches()
            },
            itemContent = item,
        )
        return
    }

    val items: @Composable () -> Unit = {
        if (showTopMatchesSection && !isReversed) {
            topMatches()
        }
        layoutOrder.forEach { itemType -> item(itemType) }

        deferredSearchHistory()

        if (showTopMatchesSection && isReversed) {
            topMatches()
        }
    }
    // The overlay's results card wraps this content, so a section that lays out with no height
    // (several do while their data loads) must not add a gap: the card would visibly grow by it.
    if (isOverlayPresentation) {
        SpacedNonEmptyColumn(
            spacing = ContentItemSpacing,
            bottomTrim = { shownCount ->
                if (endsWithOverlayAppGrid) overlayAppGridBottomTrim(isTopMatch = showTopMatchesSection, hasResultsAbove = shownCount > 1) else 0.dp
            },
            modifier = modifier,
            content = items,
        )
    } else {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ContentItemSpacing)) { items() }
    }
}

/**
 * A top-aligned column that puts [spacing] only between children that have height. [bottomTrim] gets
 * the number of those children and returns how much of the last one's bottom padding not to count.
 */
@Composable
private fun SpacedNonEmptyColumn(
    spacing: Dp,
    bottomTrim: (shownCount: Int) -> Dp,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val placeables = measurables.map { it.measure(childConstraints) }
        val spacingPx = spacing.roundToPx()
        val shown = placeables.filter { it.height > 0 }
        val contentHeight =
            (
                shown.sumOf { it.height } + spacingPx * (shown.size - 1).coerceAtLeast(0) -
                    bottomTrim(shown.size).roundToPx()
            ).coerceAtLeast(0)
        val width = constraints.constrainWidth(placeables.maxOfOrNull { it.width } ?: 0)
        layout(width, constraints.constrainHeight(contentHeight)) {
            var y = 0
            placeables.forEach { placeable ->
                placeable.placeRelative(0, y)
                if (placeable.height > 0) y += placeable.height + spacingPx
            }
        }
    }
}
