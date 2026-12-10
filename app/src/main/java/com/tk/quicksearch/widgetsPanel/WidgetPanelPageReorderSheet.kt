package com.tk.quicksearch.widgetsPanel

import android.content.ComponentName
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.segmentedTileContainerColor
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.performHapticFeedbackSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.coroutines.coroutineContext

private val PageThumbnailWidth = 56.dp
private val PageThumbnailMaxHeight = 120.dp
private val PageThumbnailTileGap = 1.dp

/** How one panel item is drawn in a page thumbnail, and named under it. */
private class PageItemPreview(
    val label: String,
    val image: ImageBitmap?,
    /** Drawn when there is no snapshot, such as for the Quick Note or a folder. */
    val icon: ImageVector,
)

/**
 * Drawer listing the widgets panel's pages in order, each with a miniature of its layout built
 * from the widgets' cached snapshots and the names of what is on it. Rows are dragged by their
 * handle, or anywhere after a long press; the new order is saved when a drag ends.
 *
 * [onReorder] receives, for each new position, the page index that moves there.
 */
@Composable
internal fun WidgetPanelPageReorderSheet(
    panelWidgets: List<PanelWidgetInfo>,
    pageRows: Int,
    appWidgetHost: WidgetPanelHost,
    folderNames: Map<String, String>,
    onReorder: (List<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val currentOnReorder by rememberUpdatedState(onReorder)
    val moveUp = stringResource(R.string.action_move_up)
    val moveDown = stringResource(R.string.action_move_down)
    val quickNoteLabel = stringResource(R.string.notes_quick_note_title)

    val placed = remember(panelWidgets) { panelWidgets.filter { it.isInPanel && it.column != null && it.row != null } }
    val byPage = remember(placed) { placed.groupBy { it.pageOrZero() } }
    val pageCount = (byPage.keys.maxOrNull() ?: 0) + 1
    // A page is keyed by a widget on it, so a row keeps its identity while pages are renumbered.
    val pageKeys =
        remember(byPage, pageCount) {
            List(pageCount) { page -> byPage[page]?.minOf { it.appWidgetId } ?: (Int.MIN_VALUE + page) }
        }
    val orderedKeys = remember(pageKeys) { pageKeys.toMutableStateList() }

    // The page's shape on screen, so the thumbnail lays widgets out as the panel does.
    val pageWidth = LocalConfiguration.current.screenWidthDp.dp - DesignTokens.ContentHorizontalPadding * 2
    val pageHeight = (WidgetPanelGridRowHeight + WidgetPanelGridGap) * pageRows.coerceAtLeast(1) - WidgetPanelGridGap
    val thumbnailHeight =
        (PageThumbnailWidth * (pageHeight / pageWidth)).coerceIn(PageThumbnailWidth, PageThumbnailMaxHeight)
    val maxTilePx = with(density) { maxOf(PageThumbnailWidth, thumbnailHeight).roundToPx() }

    // Keyed by the items, not their pages, so reordering doesn't reload the previews.
    val itemKey = remember(placed) { placed.map { it.appWidgetId to it.pageIds }.toSet() }
    val previews by produceState(emptyMap<Int, PageItemPreview>(), itemKey, folderNames, quickNoteLabel) {
        value = withContext(Dispatchers.IO) {
            val packageManager = context.packageManager
            coroutineScope {
                placed.map { widget ->
                    async {
                        coroutineContext.ensureActive()
                        widget.appWidgetId to
                            loadPreview(widget, folderNames, quickNoteLabel) { id ->
                                val info = appWidgetHost.providerInfo(id)
                                val label =
                                    info?.let { runCatching { it.loadLabel(packageManager) }.getOrNull() }.orEmpty()
                                val provider = info?.provider ?: widget.providerOf(id)
                                label to
                                    provider?.let {
                                        WidgetPanelSnapshots.readThumbnail(context, id, it, maxTilePx, maxTilePx)
                                    }
                            }
                    }
                }.awaitAll().toMap()
            }
        }
    }

    fun commit() {
        val order = orderedKeys.toList()
        if (order != pageKeys) currentOnReorder(order.map(pageKeys::indexOf))
    }

    val listState = rememberLazyListState()
    val reorderState =
        rememberReorderableLazyListState(listState) { from, to ->
            if (from.index != to.index) {
                orderedKeys.add(to.index, orderedKeys.removeAt(from.index))
                performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK)
            }
        }
    val dragStarted: (Offset) -> Unit = {
        performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.GESTURE_START)
    }
    val dragStopped: () -> Unit = {
        commit()
        performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.GESTURE_END)
    }

    AppPickerDrawer(
        title = stringResource(R.string.widgets_panel_reorder_pages),
        onDismiss = onDismiss,
        header = {
            Text(
                text = stringResource(R.string.widgets_panel_reorder_pages_info),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().clip(AppShapes.extraLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SegmentedListGap),
        ) {
            itemsIndexed(orderedKeys, key = { _, key -> key }) { index, key ->
                ReorderableItem(state = reorderState, key = key) { isDragging ->
                    fun moveBy(delta: Int): Boolean {
                        val current = orderedKeys.indexOf(key)
                        val target = current + delta
                        if (current < 0 || target !in orderedKeys.indices) return false
                        orderedKeys.add(target, orderedKeys.removeAt(current))
                        commit()
                        return true
                    }
                    val items = byPage[pageKeys.indexOf(key)].orEmpty()
                    SegmentedTile(
                        index = if (isDragging) 0 else index,
                        count = if (isDragging) 1 else orderedKeys.size,
                        containerColor =
                            if (isDragging) {
                                AppColors.AccentTintStrong.compositeOver(segmentedTileContainerColor())
                            } else {
                                segmentedTileContainerColor()
                            },
                        modifier =
                            Modifier.longPressDraggableHandle(
                                onDragStarted = dragStarted,
                                onDragStopped = dragStopped,
                            ),
                    ) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth().padding(
                                    start = DesignTokens.SpacingXSmall,
                                    top = DesignTokens.SpacingMedium,
                                    end = DesignTokens.SpacingLarge,
                                    bottom = DesignTokens.SpacingMedium,
                                ).semantics {
                                    customActions =
                                        buildList {
                                            if (index > 0) add(CustomAccessibilityAction(moveUp) { moveBy(-1) })
                                            if (index < orderedKeys.lastIndex) {
                                                add(CustomAccessibilityAction(moveDown) { moveBy(1) })
                                            }
                                        }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.DragHandle,
                                contentDescription = stringResource(R.string.settings_action_reorder),
                                tint = if (isDragging) AppColors.Accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier =
                                    Modifier.size(DesignTokens.Spacing48)
                                        .draggableHandle(
                                            onDragStarted = dragStarted,
                                            onDragStopped = dragStopped,
                                        ).padding(DesignTokens.SpacingMedium),
                            )
                            PanelPageThumbnail(
                                items = items,
                                previews = previews,
                                pageRows = pageRows,
                                height = thumbnailHeight,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.widgets_panel_page_number, index + 1),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val names =
                                    remember(items, previews) {
                                        items
                                            .sortedWith(compareBy({ it.row }, { it.column }))
                                            .mapNotNull { previews[it.appWidgetId]?.label?.takeIf(String::isNotBlank) }
                                            .joinToString()
                                    }
                                if (names.isNotEmpty()) {
                                    Text(
                                        text = names,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A miniature of one page: each item as a tile at its grid cell, showing its last snapshot. */
@Composable
private fun PanelPageThumbnail(
    items: List<PanelWidgetInfo>,
    previews: Map<Int, PageItemPreview>,
    pageRows: Int,
    height: Dp,
) {
    val rows = pageRows.coerceAtLeast(1)
    val columnWidth = PageThumbnailWidth / WIDGET_PANEL_GRID_COLUMNS
    val rowHeight = height / rows
    Box(
        modifier =
            Modifier.size(PageThumbnailWidth, height)
                .clip(AppShapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        items.forEach { widget ->
            val column = widget.column ?: return@forEach
            val row = widget.row ?: return@forEach
            val columnSpan = (widget.columnSpan ?: WIDGET_PANEL_DEFAULT_COLUMN_SPAN).coerceAtMost(WIDGET_PANEL_GRID_COLUMNS - column)
            val rowSpan = (widget.rowSpan ?: WIDGET_PANEL_DEFAULT_ROW_SPAN).coerceAtMost((rows - row).coerceAtLeast(1))
            val preview = previews[widget.appWidgetId]
            Box(
                modifier =
                    Modifier
                        .offset(x = columnWidth * column, y = rowHeight * row)
                        .size(columnWidth * columnSpan, rowHeight * rowSpan)
                        .padding(PageThumbnailTileGap)
                        .clip(AppShapes.extraSmall)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val image = preview?.image
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else if (preview != null) {
                    Icon(
                        imageVector = preview.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(DesignTokens.IconSizeSmall),
                    )
                }
            }
        }
    }
}

/** The provider of [id], one of this widget's stack pages. */
private fun PanelWidgetInfo.providerOf(id: Int): ComponentName? =
    if (id == appWidgetId) {
        ComponentName(providerPackage, providerClassName)
    } else {
        stack.firstOrNull { it.appWidgetId == id }?.let { ComponentName(it.providerPackage, it.providerClassName) }
    }

/**
 * Loads how [widget] looks in a page thumbnail: a stack shows the page last viewed in it, the
 * Quick Note and folders show an icon. [loadWidget] returns a hosted widget's label and snapshot.
 */
private suspend fun loadPreview(
    widget: PanelWidgetInfo,
    folderNames: Map<String, String>,
    quickNoteLabel: String,
    loadWidget: suspend (id: Int) -> Pair<String, ImageBitmap?>,
): PageItemPreview {
    widget.panelFolderId?.let { folderId ->
        return PageItemPreview(folderNames[folderId].orEmpty(), image = null, icon = MaterialSymbols.Folder)
    }
    val shownId = WidgetStackPageMemory.viewedPage(onHome = false, widget.pageIds) ?: widget.appWidgetId
    if (isQuickNotePage(shownId)) return PageItemPreview(quickNoteLabel, image = null, icon = MaterialSymbols.EditNote)
    val (label, thumbnail) = loadWidget(shownId)
    return PageItemPreview(label, thumbnail, MaterialSymbols.Widgets)
}
