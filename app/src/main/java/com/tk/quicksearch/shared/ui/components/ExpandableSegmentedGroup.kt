package com.tk.quicksearch.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.animatePressedCorner
import com.tk.quicksearch.shared.util.hapticToggle

/**
 * A [SegmentedGroup] that collapses to its title, the Material 3 expandable list pattern: the
 * first tile holds a [title] header row with a trailing chevron that turns on the default spatial
 * spring; tapping the header toggles [expanded]. Expanded, [firstTileContent] shows in its own
 * tile under the header and [remainingTiles] (each a [SegmentedTile], indexed from 1 of
 * [tileCount]) follow. The first tile's bottom corners morph between the inner and outer radius.
 * Pass a null [firstTileContent] for a header-only first tile. [icon] shows a leading
 * [TonalIconBadge] before the title and [description] (summarizing what the card holds, cut at
 * [descriptionMaxLines]) under it, both only while collapsed.
 *
 * Inside an [ExpandableCardStack], a collapsed card joins its collapsed neighbours as one
 * connected list (small corners and gap between them); expanding it detaches it with large
 * corners and the section spacing, both on the default spatial spring.
 *
 * With [enabled] off the header shows at the disabled content alpha and tapping it calls
 * [onDisabledClick] (to say why) instead of expanding; the caller keeps [expanded] false.
 */
@Composable
fun ExpandableSegmentedGroup(
    title: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    tileCount: Int,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    description: String? = null,
    descriptionMaxLines: Int = 2,
    enabled: Boolean = true,
    onDisabledClick: () -> Unit = {},
    firstTileContent: (@Composable ColumnScope.() -> Unit)?,
    remainingTiles: @Composable ColumnScope.() -> Unit = {},
) {
    val view = LocalView.current
    val stackSlot = LocalExpandableStackSlot.current
    val interactionSource = remember { MutableInteractionSource() }
    // 1 = the large outer radius; 0 = the small inner radius shared with a collapsed neighbour.
    val topOuterFraction by animateFloatAsState(
        targetValue = if (stackSlot == null || expanded || !stackSlot.joinsPrevious) 1f else 0f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "expandableGroupTopCorner",
    )
    val bottomOuterFraction by animateFloatAsState(
        targetValue = if (stackSlot == null || expanded || !stackSlot.joinsNext) 1f else 0f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "expandableGroupBottomCorner",
    )
    val expandFraction by animateFloatAsState(
        targetValue = if (expanded && (tileCount > 1 || firstTileContent != null)) 1f else 0f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "expandableGroupCorner",
    )
    val pressedInner =
        animatePressedCorner(
            interactionSource,
            rest = DesignTokens.SegmentedListInnerCorner,
            pressed = DesignTokens.SegmentPressedInnerCorner,
        )
    val collapsedBottom = lerp(pressedInner, DesignTokens.SegmentedListOuterCorner, bottomOuterFraction.coerceIn(0f, 1f))
    val firstTileShape =
        AppShapes.stacked(
            top = lerp(pressedInner, DesignTokens.SegmentedListOuterCorner, topOuterFraction.coerceIn(0f, 1f)),
            bottom = lerp(collapsedBottom, pressedInner, expandFraction.coerceIn(0f, 1f)),
        )

    SegmentedGroup(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SegmentedTile(
                index = 0,
                count = tileCount,
                interactionSource = interactionSource,
                shape = firstTileShape,
            ) {
                ExpandableGroupHeader(
                    title = title,
                    icon = icon,
                    description = description,
                    descriptionMaxLines = descriptionMaxLines,
                    expanded = expanded,
                    enabled = enabled,
                    interactionSource = interactionSource,
                    onClick = {
                        if (enabled) {
                            hapticToggle(view)()
                            onExpandedChange(!expanded)
                        } else {
                            onDisabledClick()
                        }
                    },
                )
            }
            if (tileCount > 1 || firstTileContent != null) {
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SegmentedListGap),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.SegmentedListGap),
                    ) {
                        if (firstTileContent != null) {
                            // Its own tile under the header; the caller's tiles 1+ already sit below it.
                            SegmentedTile(index = 1, count = if (tileCount > 1) tileCount + 1 else 2) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(SegmentedTileContentPadding),
                                    verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                                    content = firstTileContent,
                                )
                            }
                        }
                        remainingTiles()
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableGroupHeader(
    title: String,
    icon: ImageVector?,
    description: String?,
    descriptionMaxLines: Int,
    expanded: Boolean,
    enabled: Boolean,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "expandableGroupChevron",
    )
    val actionLabel =
        if (enabled) stringResource(if (expanded) R.string.desc_collapse else R.string.desc_expand) else null
    val startPadding by animateDpAsState(
        targetValue =
            if (icon != null && !expanded) DesignTokens.SpacingLarge else SegmentedTileToggleHorizontalPadding,
        animationSpec = AppMotion.defaultSpatial(),
        label = "expandableGroupHeaderStart",
    )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = ExpandableHeaderMinHeight)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClickLabel = actionLabel,
                    onClick = onClick,
                ).padding(start = startPadding, end = DesignTokens.SpacingLarge)
                .padding(vertical = DesignTokens.SpacingMedium)
                .graphicsLayer { alpha = if (enabled) 1f else AppColors.DisabledContentAlpha },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            // The badge marks a collapsed card; expanded, the title leads like a section heading.
            AnimatedVisibility(
                visible = !expanded,
                enter = expandHorizontally(AppMotion.defaultSpatial()) + fadeIn(),
                exit = shrinkHorizontally(AppMotion.defaultSpatial()) + fadeOut(),
            ) {
                Box(modifier = Modifier.padding(end = DesignTokens.SpacingLarge)) {
                    TonalIconBadge(icon = icon)
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (description != null) {
                AnimatedVisibility(
                    visible = !expanded,
                    enter = expandVertically(AppMotion.defaultSpatial()) + fadeIn(),
                    exit = shrinkVertically(AppMotion.defaultSpatial()) + fadeOut(),
                ) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = descriptionMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(DesignTokens.SpacingMedium))
        TonalIconBadgeContainer(size = ExpandableChevronContainerSize) {
            Icon(
                imageVector = MaterialSymbols.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ExpandableChevronIconSize).graphicsLayer { rotationZ = rotation },
            )
        }
    }
}

private val ExpandableHeaderMinHeight = 64.dp
private val ExpandableChevronContainerSize = 32.dp
private val ExpandableChevronIconSize = 20.dp

/** Where an [ExpandableSegmentedGroup] sits in an [ExpandableCardStack]. */
private class ExpandableStackSlot(
    /** The card above is collapsed, so the two read as one connected list. */
    val joinsPrevious: Boolean,
    /** The card below is collapsed. */
    val joinsNext: Boolean,
)

private val LocalExpandableStackSlot = staticCompositionLocalOf<ExpandableStackSlot?> { null }

/** Collects the cards of an [ExpandableCardStack]. */
class ExpandableCardStackScope internal constructor() {
    internal val cards = mutableListOf<Pair<Boolean, @Composable () -> Unit>>()

    /**
     * Adds one card holding a single [ExpandableSegmentedGroup]; [expanded] is that group's
     * state, so neighbours shape themselves on the first frame.
     */
    fun card(expanded: Boolean, content: @Composable () -> Unit) {
        cards += expanded to content
    }
}

/**
 * A run of [ExpandableSegmentedGroup] cards that, while collapsed, read as one Material 3
 * Expressive connected list: [DesignTokens.SegmentedListGap] apart with small inner corners.
 * An expanded card detaches from its neighbours with large corners and
 * [DesignTokens.SpacingLarge] around it, animated on the default spatial spring. Cards that
 * aren't [ExpandableSegmentedGroup]s keep their own shape but still get the spacing; pass false.
 *
 * On pages that keep one card open at a time, pass the page's scroll state as [holdOpenedCardIn]:
 * when opening a card closes one above it, the page scrolls by the height lost, so the tapped
 * title stays under the finger (as far as the top of the page allows).
 */
@Composable
fun ExpandableCardStack(
    modifier: Modifier = Modifier,
    holdOpenedCardIn: ScrollState? = null,
    content: ExpandableCardStackScope.() -> Unit,
) {
    val cards = ExpandableCardStackScope().apply(content).cards
    val anchor = remember(holdOpenedCardIn) { holdOpenedCardIn?.let(::OpenedCardAnchor) }
    if (anchor != null) {
        // Runs before this composition's layout, so the first animated frame is already held.
        SideEffect { anchor.onExpandedChanged(cards.map { it.first }) }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        cards.forEachIndexed { index, (selfExpanded, card) ->
            if (index > 0) {
                val previousExpanded = cards[index - 1].first
                val gap by animateDpAsState(
                    targetValue =
                        if (selfExpanded || previousExpanded) DesignTokens.SpacingLarge else DesignTokens.SegmentedListGap,
                    animationSpec = AppMotion.defaultSpatial(),
                    label = "expandableStackGap",
                )
                Spacer(modifier = Modifier.holdBelow(anchor, index).height(gap))
            }
            val slot =
                ExpandableStackSlot(
                    joinsPrevious = index > 0 && !cards[index - 1].first,
                    joinsNext = index < cards.lastIndex && !cards[index + 1].first,
                )
            CompositionLocalProvider(LocalExpandableStackSlot provides slot) {
                // The card itself sits above only the cards after it.
                Column(modifier = Modifier.fillMaxWidth().holdBelow(anchor, index + 1)) { card() }
            }
        }
    }
}

/** Keeps the card that was just opened in place on screen while a card above it closes. */
private class OpenedCardAnchor(private val scrollState: ScrollState) {
    private var expanded: List<Boolean> = emptyList()
    private var heldCard = NO_CARD

    fun onExpandedChanged(current: List<Boolean>) {
        if (current == expanded) return
        val opened = current.indices.firstOrNull { current[it] && expanded.getOrNull(it) == false }
        val closedAbove = opened != null && (0 until opened).any { expanded[it] && !current[it] }
        heldCard = if (opened != null && closedAbove) opened else NO_CARD
        expanded = current
    }

    /** [firstCardBelow] is the first card pushed by the content whose height changed by [delta]. */
    fun onHeightChanged(firstCardBelow: Int, delta: Int) {
        if (heldCard == NO_CARD || firstCardBelow > heldCard) return
        // Unobserved, so scrolling doesn't re-measure the cards.
        Snapshot.withoutReadObservation { scrollState.dispatchRawDelta(delta.toFloat()) }
    }

    private companion object {
        const val NO_CARD = -1
    }
}

/**
 * Reports height changes to [anchor] while measuring, which is before the page places its
 * scrolled content, so the scroll and the new height land in the same frame.
 */
private fun Modifier.holdBelow(anchor: OpenedCardAnchor?, firstCardBelow: Int): Modifier =
    if (anchor == null) {
        this
    } else {
        composed {
            val lastHeight = remember(anchor) { intArrayOf(-1) }
            layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val delta = placeable.height - lastHeight[0]
                if (lastHeight[0] >= 0 && delta != 0) anchor.onHeightChanged(firstCardBelow, delta)
                lastHeight[0] = placeable.height
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
        }
    }
