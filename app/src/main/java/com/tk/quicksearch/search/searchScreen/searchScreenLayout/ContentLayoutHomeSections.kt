package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ripple
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.search.core.*
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.searchEngines.*
import com.tk.quicksearch.settings.settingsDetailScreen.PriorityReorderDialog
import com.tk.quicksearch.settings.appearanceSettings.withHiddenPinnedSectionsRestored
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.homeTextColor
import com.tk.quicksearch.search.searchScreen.shared.LocalHomeSectionTitlesVisible
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.search.searchScreen.shared.BottomAnchoredList
import com.tk.quicksearch.search.searchScreen.shared.LocalBottomAnchoredList
import com.tk.quicksearch.search.searchScreen.shared.LocalCardlessStackSpacing
import com.tk.quicksearch.search.searchScreen.shared.EdgeDistances
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardDefaults
import com.tk.quicksearch.search.searchScreen.shared.leftOr
import com.tk.quicksearch.search.searchScreen.shared.rightOr
import com.tk.quicksearch.search.searchScreen.shared.trackEdgeDistances
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.theme.AppMotion
import kotlin.math.roundToInt

/**
 * The divider above a flat header sits [HomeSectionContentSpacing] minus half the stack spacing
 * (8dp) above it, its own divider half the stack spacing (6dp) below. Shifting 1dp of padding from
 * top to bottom centers the title between the two.
 */
private val CompactHeaderCentering = 1.dp

/**
 * Draws a divider across the full screen width (the results column bleeds to the edges, see
 * [compactEdgeBleed]), half the stack spacing below this node like flat card dividers. Used under
 * flat header rows and the app grid.
 */
@Composable
internal fun Modifier.compactBottomDivider(showWallpaperBackground: Boolean): Modifier {
    val dividerColor = SearchResultCardDefaults.dividerColor(showWallpaperBackground)
    val below = LocalCardlessStackSpacing.current / 2
    val edges = remember { EdgeDistances() }
    return trackEdgeDistances(edges, LocalBottomAnchoredList.current).drawWithContent {
        drawContent()
        if (edges.endsList) return@drawWithContent
        val left = edges.leftOr(0).toFloat()
        val right = edges.rightOr(0).toFloat()
        val stroke = DesignTokens.BorderWidth.toPx()
        val y = size.height + below.toPx()
        drawLine(dividerColor, Offset(-left, y), Offset(size.width + right, y), strokeWidth = stroke)
    }
}

/** Records this node as the app grid of the enclosing [BottomAnchoredList], see [reversedListEdgeDividers]. */
@Composable
internal fun Modifier.trackAppGridInList(): Modifier {
    val list = LocalBottomAnchoredList.current ?: return this
    DisposableEffect(list) {
        onDispose { list.appGridTop = null }
    }
    return onGloballyPositioned { grid ->
        list.appGridTop =
            list.coordinates?.takeIf { it.isAttached }?.localPositionOf(grid, Offset.Zero)?.y
    }
}

/**
 * Edge dividers of a bottom-anchored ([isReversed]) flat list. Pads this node down by half the stack
 * spacing and draws a full-width divider above its first item, below any Home widgets on top, so that
 * item is closed off like the last one in a top-down list. Records this node as [list], so the bottom
 * item skips its divider. There is no top divider in the overlay, whose card already has an outline,
 * or on Home ([isHome]) when the app grid comes first, as it has no rows to close off.
 */
@Composable
internal fun Modifier.reversedListEdgeDividers(
    isReversed: Boolean,
    showWallpaperBackground: Boolean,
    list: BottomAnchoredList,
    isHome: Boolean,
    isOverlayPresentation: Boolean,
): Modifier {
    if (!isReversed || !LocalCompactLayoutEnabled.current) return this
    if (isOverlayPresentation) return onPlaced { list.coordinates = it }
    val dividerColor = SearchResultCardDefaults.dividerColor(showWallpaperBackground)
    val above = LocalCardlessStackSpacing.current / 2
    val edges = remember { EdgeDistances() }
    return trackEdgeDistances(edges)
        .onPlaced { list.coordinates = it }
        .drawWithContent {
            drawContent()
            val contentTop = list.contentTop?.toFloat() ?: return@drawWithContent
            // Sections still loading can leave an empty slot's spacing above the grid; any real item
            // above it is taller than this.
            val gridComesFirst = list.appGridTop?.let { it <= contentTop + (above * 4).toPx() } == true
            if (isHome && gridComesFirst) return@drawWithContent
            val left = edges.leftOr(0).toFloat()
            val right = edges.rightOr(0).toFloat()
            val stroke = DesignTokens.BorderWidth.toPx()
            // Kept inside this node, whose top can sit right at the scrolling viewport's clip.
            val y = contentTop + stroke / 2
            drawLine(dividerColor, Offset(-left, y), Offset(size.width + right, y), strokeWidth = stroke)
        }.padding(top = above + DesignTokens.BorderWidth / 2)
}

/**
 * Title row of a home section: optional leading icon, title, and an expand chevron when
 * [isExpanded] is set. [expandProgress] (0 collapsed, 1 expanded) ties the header to its section's own
 * animation: the chevron turns with it, and the icon fades out while the title slides into its place. With the card layout off it becomes a flat row with a
 * divider below it, sized like the rows it heads.
 */
@Composable
internal fun HomeSectionHeaderRow(
    title: String,
    leadingIcon: ImageVector?,
    isExpanded: Boolean?,
    showWallpaperBackground: Boolean,
    modifier: Modifier = Modifier,
    expandProgress: (() -> Float)? = null,
) {
    val compactHeader = LocalCompactLayoutEnabled.current
    Row(
        modifier = Modifier
            .then(
                if (compactHeader) {
                    // Include the full header height when the title reserves a larger touch target.
                    Modifier.compactBottomDivider(showWallpaperBackground)
                } else {
                    Modifier
                },
            )
            .then(modifier)
            .fillMaxWidth()
            .padding(
                start = DesignTokens.SpacingLarge,
                end = DesignTokens.SpacingLarge,
                top = if (compactHeader) DesignTokens.SpacingXSmall - CompactHeaderCentering else DesignTokens.SpacingXSmall,
                bottom = if (compactHeader) DesignTokens.SpacingXSmall + CompactHeaderCentering else DesignTokens.SpacingXSmall,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = homeTextColor(),
                    modifier =
                        Modifier
                            .graphicsLayer {
                                // Gone before the title slides over it.
                                alpha = (1f - HeaderIconFadeSpeed * (expandProgress?.invoke() ?: 0f)).coerceIn(0f, 1f)
                            }
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val slot = 1f - (expandProgress?.invoke() ?: 0f)
                                layout((placeable.width * slot).roundToInt(), placeable.height) {
                                    placeable.placeRelative(0, 0)
                                }
                            }
                            .padding(end = DesignTokens.SpacingSmall)
                            .size(DesignTokens.IconSizeSmall),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = homeTextColor(),
                modifier = Modifier.semantics { heading() },
            )
        }
        if (isExpanded != null) {
            HomeSectionExpandIndicator(isExpanded = isExpanded, expandProgress = expandProgress)
        }
    }
}

/** How much faster than the section the collapsed header's icon fades. */
private const val HeaderIconFadeSpeed = 3f

/**
 * Expand/collapse affordance of a home section header: one chevron that turns on the expressive default
 * spatial spring, or with [expandProgress] when the section drives it.
 */
@Composable
private fun HomeSectionExpandIndicator(
    isExpanded: Boolean,
    expandProgress: (() -> Float)?,
) {
    val springRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "homeSectionChevron",
    )
    Icon(
        imageVector = MaterialSymbols.ExpandMore,
        contentDescription = stringResource(if (isExpanded) R.string.desc_collapse else R.string.desc_expand),
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(DesignTokens.IconSizeSmall).graphicsLayer {
            rotationZ = expandProgress?.let { it() * 180f } ?: springRotation
        },
    )
}

/**
 * Plain home section title (At a Glance, Search History). With the card layout off it uses the flat
 * header row so it matches the collapsible section headers.
 */
@Composable
internal fun HomeSectionTitle(
    title: String,
    showWallpaperBackground: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!LocalHomeSectionTitlesVisible.current) return
    if (!LocalCompactLayoutEnabled.current) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = homeTextColor(),
            modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge).then(modifier).semantics { heading() },
        )
    } else {
        HomeSectionHeaderRow(
            title = title,
            leadingIcon = null,
            isExpanded = null,
            showWallpaperBackground = showWallpaperBackground,
            modifier = modifier,
        )
    }
}

/**
 * A home section that collapses to its header: tapping the header toggles [isExpanded]. In the card
 * layout a collapsed header sits in a card of its own that grows into the content, see
 * [HomeExpandingCardSection]. [leadingIcon] shows only on that collapsed card.
 */
@Composable
internal fun HomeCollapsibleSection(
    title: String,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    showWallpaperBackground: Boolean,
    leadingIcon: ImageVector? = null,
    onHeaderLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (!LocalHomeSectionTitlesVisible.current) {
        Box(modifier = Modifier.fillMaxWidth()) { content() }
        return
    }
    val cardLayoutEnabled = !LocalCompactLayoutEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val headerGestures =
        Modifier.combinedClickable(
            role = Role.Button,
            interactionSource = interactionSource,
            // The expanding card draws the ripple itself, so it stays with the card, not the title.
            indication = if (cardLayoutEnabled) null else ripple(),
            onClick = onToggle,
            onLongClick = onHeaderLongClick,
        )
    if (cardLayoutEnabled) {
        HomeExpandingCardSection(
            title = title,
            leadingIcon = leadingIcon,
            isExpanded = isExpanded,
            showWallpaperBackground = showWallpaperBackground,
            headerGestures = headerGestures,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        HomeSectionHeaderRow(
            title = title,
            leadingIcon = null,
            isExpanded = isExpanded,
            showWallpaperBackground = showWallpaperBackground,
            modifier = headerGestures,
        )
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            // The header draws its divider in this gap. It lives inside the animated content so it
            // shrinks with it, instead of snapping away when the collapse finishes.
            Box(modifier = Modifier.padding(top = HomeSectionContentSpacing)) { content() }
        }
    }
}

@Composable
internal fun HomePinnedSection(
    section: SearchSection,
    showSectionedPinnedHeaders: Boolean,
    userPreferences: UserAppPreferences,
    effectiveShowWallpaperBackground: Boolean,
    onShowOrderDialog: () -> Unit,
    content: @Composable () -> Unit,
) {
        if (
            !showSectionedPinnedHeaders ||
                !LocalHomeSectionTitlesVisible.current ||
                !section.supportsPinnedHomeCollapse()
        ) {
            content()
            return
        }

        var isExpanded by rememberSaveable(section.name) {
            mutableStateOf(userPreferences.isHomePinnedSectionExpanded(section))
        }
        val metadata = SearchSectionUiMetadataRegistry.metadataFor(section)
        HomeCollapsibleSection(
            title = stringResource(metadata.sectionLabelRes),
            isExpanded = isExpanded,
            onToggle = {
                val newExpanded = !isExpanded
                isExpanded = newExpanded
                userPreferences.setHomePinnedSectionExpanded(section, newExpanded)
            },
            showWallpaperBackground = effectiveShowWallpaperBackground,
            leadingIcon = metadata.settingsIcon,
            onHeaderLongClick = onShowOrderDialog,
            content = content,
        )
    }

@Composable
internal fun HomePinnedSectionOrderDialog(
    showPinnedSectionOrderDialog: Boolean,
    state: SearchUiState,
    onHomePinnedSectionOrderChange: (List<SearchSection>) -> Unit,
    onDismiss: () -> Unit,
) {
    if (showPinnedSectionOrderDialog) {
        val pinnedSectionOrderItems =
            state.homePinnedSectionOrder.filter { section ->
                    !(state.pinnedAppShortcutsInAppGrid && section == SearchSection.APP_SHORTCUTS)
            }
        PriorityReorderDialog(
            items = pinnedSectionOrderItems,
            onItemsChange = { order ->
                onHomePinnedSectionOrderChange(
                    withHiddenPinnedSectionsRestored(order, state.homePinnedSectionOrder),
                )
            },
            onDismiss = onDismiss,
            titleRes = R.string.settings_pinned_sections_order_title,
            infoRes = R.string.settings_pinned_sections_order_dialog_info,
        )
    }

}

internal fun homePinnedSectionHasItems(
        section: SearchSection,
        sectionContext: SectionRenderContext,
    ): Boolean =
        when (section) {
            SearchSection.APP_SHORTCUTS ->
                sectionContext.shouldRenderAppShortcuts && sectionContext.appShortcutsList.isNotEmpty()
            SearchSection.CONTACTS ->
                sectionContext.shouldRenderContacts && sectionContext.contactsList.isNotEmpty()
            SearchSection.FILES ->
                sectionContext.shouldRenderFiles && sectionContext.filesList.isNotEmpty()
            SearchSection.SETTINGS ->
                sectionContext.shouldRenderSettings &&
                    !sectionContext.isAppSettingsExpanded &&
                    sectionContext.settingsList.isNotEmpty()
            SearchSection.CALENDAR ->
                (sectionContext.shouldRenderCalendar && sectionContext.calendarEventsList.isNotEmpty()) ||
                    (sectionContext.isHomeScreenCalendarMode &&
                        sectionContext.todayCalendarEventsList.isNotEmpty())
            SearchSection.REMINDERS ->
                sectionContext.shouldRenderReminders && sectionContext.remindersList.isNotEmpty()
            SearchSection.NOTES ->
                sectionContext.shouldRenderNotes && sectionContext.notesList.isNotEmpty()
            SearchSection.BOOKMARKS ->
                sectionContext.shouldRenderBookmarks && sectionContext.bookmarksList.isNotEmpty()
            // Noted items appear only in Top matches.
            SearchSection.NOTED -> false
            SearchSection.APP_SETTINGS ->
                sectionContext.shouldRenderAppSettings &&
                    !sectionContext.isDeviceSettingsExpanded &&
                    sectionContext.appSettingsList.isNotEmpty()
            SearchSection.APPS -> true
        }
