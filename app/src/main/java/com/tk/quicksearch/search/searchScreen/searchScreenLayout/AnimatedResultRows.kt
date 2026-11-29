package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True inside a Home section (see [HomeSectionExit]): rows removed there, such as an unpinned
 * item, collapse away like dismissed At a Glance rows. Search results leave as they always did.
 */
internal val LocalAnimateResultRowRemoval = staticCompositionLocalOf { false }

/**
 * Where one row of [AnimatedResultRows] sits. Pass [index]/[count] (plus any trailing segments,
 * such as a More button) and [cornerIndex]/[cornerCount] to ResultSegment, and draw the divider
 * below the row only when [dividerBelow] is set.
 */
internal class ResultRowSlot(
    val index: Int,
    val count: Int,
    val cornerIndex: Int?,
    val cornerCount: Int?,
    val dividerBelow: Boolean,
)

/**
 * A section's result rows, keyed by [keyOf]. With [LocalAnimateResultRowRemoval] on, a row that
 * leaves the list shrinks and fades away in place; one whose key [isStillListed] (still in the
 * section, only folded away by its row limit) goes at once, so expand and collapse are unchanged.
 */
@Composable
internal fun <T> AnimatedResultRows(
    items: List<T>,
    keyOf: (T) -> String,
    isStillListed: (String) -> Boolean = { false },
    row: @Composable (item: T, slot: ResultRowSlot) -> Unit,
) {
    if (!LocalAnimateResultRowRemoval.current) {
        items.forEachIndexed { index, item ->
            key(keyOf(item)) {
                row(item, ResultRowSlot(index, items.size, null, null, index < items.lastIndex))
            }
        }
        return
    }
    val rows = rememberAnimatedKeyedRows(items, RESULT_ROW_APPEARED_KEY_PREFIX, isStillListed, keyOf)
    // Corners count only the rows that are staying, so a leaving row's neighbors round their
    // outer corners while it collapses instead of snapping once it is gone.
    val staying = rows.map { it.visibility.targetState }
    val stayingCount = staying.count { it }
    val lastStayingIndex = staying.lastIndexOf(true)
    rows.forEachIndexed { index, animatedRow ->
        key(animatedRow.key) {
            AnimatedVisibility(
                visibleState = animatedRow.visibility,
                enter = EnterTransition.None,
                exit = HomeRowExitTransition,
            ) {
                Column {
                    row(
                        animatedRow.item,
                        ResultRowSlot(
                            index = index,
                            count = rows.size,
                            cornerIndex = staying.subList(0, index).count { it },
                            cornerCount = stayingCount + (if (staying[index]) 0 else 1),
                            dividerBelow = index < rows.lastIndex && (index < lastStayingIndex || !staying[index]),
                        ),
                    )
                }
            }
        }
    }
}

private const val RESULT_ROW_APPEARED_KEY_PREFIX = "result-row-"
