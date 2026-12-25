package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.folders.ResolvedAppFolder
import com.tk.quicksearch.search.folders.appFolderMemberKey
import com.tk.quicksearch.search.models.AppInfo

internal fun <T> appsInVisualGridOrder(
        apps: List<T>,
        columns: Int,
        oneHandedMode: Boolean,
): List<T> {
    if (!oneHandedMode || apps.isEmpty()) return apps
    return apps.chunked(columns.coerceAtLeast(1)).asReversed().flatten()
}

/**
 * [appsInVisualGridOrder] with the last row, which one-handed mode puts on top, padded to a full
 * row. Grids place items by count alone, so a short row above others would otherwise pull the best
 * results up from the row below. [filler] creates the empty cell numbered by its index.
 */
internal fun <T> appsInPaddedVisualGridOrder(
        apps: List<T>,
        columns: Int,
        oneHandedMode: Boolean,
        filler: (Int) -> T,
): List<T> {
    val rowSize = columns.coerceAtLeast(1)
    val lastRowSize = apps.size % rowSize
    if (!oneHandedMode || apps.size <= rowSize || lastRowSize == 0) {
        return appsInVisualGridOrder(apps, columns, oneHandedMode)
    }
    return appsInVisualGridOrder(apps + List(rowSize - lastRowSize, filler), columns, oneHandedMode)
}

internal fun <T> appsInPersistedGridOrder(
        visualApps: List<T>,
        columns: Int,
        oneHandedMode: Boolean,
): List<T> {
    if (!oneHandedMode || visualApps.isEmpty()) return visualApps

    val rowSizes =
            visualApps
                    .indices
                    .chunked(columns.coerceAtLeast(1))
                    .map { it.size }
                    .asReversed()
    var visualIndex = 0
    val rowsInVisualOrder =
            rowSizes.map { rowSize ->
                visualApps.subList(visualIndex, visualIndex + rowSize).also {
                    visualIndex += rowSize
                }
            }
    return rowsInVisualOrder.asReversed().flatten()
}

private const val PinnedGridGapKeyPrefix = "grid_gap:"

/** Key of an empty cell in the Pinned tab's grid order; unique by [index]. */
internal fun pinnedGridGapKey(index: Int): String = "$PinnedGridGapKeyPrefix$index"

internal fun isPinnedGridGapKey(key: String): Boolean = key.startsWith(PinnedGridGapKeyPrefix)

/**
 * Fits [items] into as few rows as needed by moving tiles from excess rows into earlier gaps.
 * Pads the last row so every empty cell can be dropped on. [gap] creates the gap numbered by its
 * index among the gaps.
 */
internal fun <T> itemsFilledToGridRows(
        items: List<T>,
        columns: Int,
        isGap: (T) -> Boolean,
        gap: (Int) -> T,
): List<T> {
    val trimmed = items.dropLastWhile(isGap)
    val rowSize = columns.coerceAtLeast(1)
    val itemCount = trimmed.count { !isGap(it) }
    val rowCapacity = itemCount + (rowSize - itemCount % rowSize) % rowSize
    val fitted =
            if (trimmed.size <= rowCapacity) {
                trimmed
            } else {
                itemsFillingGaps(
                        ordered = trimmed.take(rowCapacity),
                        added = trimmed.drop(rowCapacity).filterNot(isGap),
                        isGap = isGap,
                )
            }
    var gapIndex = 0
    return fitted.map { if (isGap(it)) gap(gapIndex++) else it } +
            List(rowCapacity - fitted.size) { gap(gapIndex + it) }
}

/**
 * The gap keys in [order] that come before its last key in [presentKeys]. Gaps after every present
 * item are dropped: they would push newly added items, which have no place in [order], after them.
 */
internal fun gapKeysBeforeLastItem(
        order: List<String>,
        presentKeys: Set<String>,
): List<String> {
    val lastItemIndex = order.indexOfLast { it in presentKeys }
    return order.take(lastItemIndex.coerceAtLeast(0)).filter(::isPinnedGridGapKey)
}

/** [ordered] with each of [added] taking the first remaining gap, or appended once none is left. */
internal fun <T> itemsFillingGaps(
        ordered: List<T>,
        added: List<T>,
        isGap: (T) -> Boolean,
): List<T> {
    val result = ordered.toMutableList()
    var searchFrom = 0
    added.forEach { item ->
        val gapIndex = (searchFrom until result.size).firstOrNull { isGap(result[it]) }
        if (gapIndex == null) {
            result.add(item)
        } else {
            result[gapIndex] = item
            searchFrom = gapIndex + 1
        }
    }
    return result
}

/**
 * Interleaves pinned apps, shortcuts and (in the Pinned tab) [folders] by the saved [gridOrder]
 * while keeping the apps' and shortcuts' own pinned orders authoritative, so reorders made elsewhere
 * still apply. Folders have no order of their own, so the grid order places them. With [folders],
 * which is null outside the Pinned tab, it also keeps the empty cells left by drags into empty space
 * and leaves out items that are already in a folder.
 */
internal fun orderedPinnedGridEntries(
    pinnedApps: List<AppInfo>,
    pinnedShortcuts: List<StaticShortcut>,
    folders: List<ResolvedAppFolder>?,
    gridOrder: List<String>,
): List<AppGridEntry> {
    val folderMemberKeys = folders.orEmpty().flatMapTo(HashSet()) { folder -> folder.members.map { it.memberKey } }
    val appEntries =
        pinnedApps.filterNot { appFolderMemberKey(it) in folderMemberKeys }.map { AppGridEntry.App(it) }
    val shortcutEntries =
        pinnedShortcuts.filterNot { appFolderMemberKey(it) in folderMemberKeys }.map { AppGridEntry.Shortcut(it) }
    val rank = gridOrder.withIndex().associate { (index, key) -> key to index }
    val folderEntries =
        folders.orEmpty().map { AppGridEntry.Folder(it) }.sortedBy { rank[it.key] ?: Int.MAX_VALUE }
    val gapEntries =
        if (folders != null) {
            gapKeysBeforeLastItem(
                gridOrder,
                (appEntries + shortcutEntries + folderEntries).mapTo(HashSet()) { it.key },
            ).map { AppGridEntry.Gap(it) }
        } else {
            emptyList()
        }
    if (shortcutEntries.isEmpty() && folderEntries.isEmpty() && gapEntries.isEmpty()) return appEntries
    // Items not in the grid order yet, such as new pins, fill empty cells before new rows.
    val (placedEntries, newEntries) =
        (appEntries + shortcutEntries + folderEntries + gapEntries).partition { it.key in rank }
    val appIterator = placedEntries.filterIsInstance<AppGridEntry.App>().iterator()
    val shortcutIterator = placedEntries.filterIsInstance<AppGridEntry.Shortcut>().iterator()
    val folderIterator = placedEntries.filterIsInstance<AppGridEntry.Folder>().iterator()
    val placedInGridOrder =
        placedEntries
            .sortedBy { rank.getValue(it.key) }
            .map { entry ->
                when (entry) {
                    is AppGridEntry.App -> appIterator.next()
                    is AppGridEntry.Shortcut -> shortcutIterator.next()
                    is AppGridEntry.Folder -> folderIterator.next()
                    is AppGridEntry.Gap -> entry
                }
            }
    return itemsFillingGaps(
        ordered = placedInGridOrder,
        added = newEntries,
        isGap = { it is AppGridEntry.Gap },
    )
}
