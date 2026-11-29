package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment

/** How a removed Home row leaves: it collapses upward while fading, as dismissed At a Glance rows do. */
internal val HomeRowExitTransition: ExitTransition = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()

/** One row from [rememberAnimatedKeyedRows]; [visibility] drives its AnimatedVisibility. */
internal class AnimatedKeyedRow<T>(
    val item: T,
    val key: String,
    val visibility: MutableTransitionState<Boolean>,
)

/** The rows last shown by [rememberAnimatedKeyedRows]; not snapshot state, only read while composing. */
private class AnimatedKeyedRowsHolder<T> {
    var rows: List<AnimatedKeyedRow<T>> = emptyList()
    var initialized = false
    val seenKeys = mutableSetOf<String>()
}

/**
 * [items] with the rows that just left kept in their old places until they finish collapsing, so
 * a removed row shrinks away and new rows fade in. Rows present the first time the group is shown
 * appear without animating, as do rows that already appeared on Home in this activity
 * ([appearedKeyPrefix] namespaces them in [rememberHomeAppearedContentKeys]). A row that leaves
 * while [removeInstantly] holds for its key (for example one only folded away under "Show more")
 * goes at once.
 */
@Composable
internal fun <T> rememberAnimatedKeyedRows(
    items: List<T>,
    appearedKeyPrefix: String,
    removeInstantly: (String) -> Boolean = { false },
    keyOf: (T) -> String,
): List<AnimatedKeyedRow<T>> {
    val holder = remember { AnimatedKeyedRowsHolder<T>() }
    val appearedKeys = rememberHomeAppearedContentKeys()
    val previous = holder.rows.associateBy { it.key }
    fun rowFor(item: T): AnimatedKeyedRow<T> {
        val key = keyOf(item)
        val visibility =
            previous[key]?.visibility ?: run {
                // A row that already appeared in this activity, now reloading after a page switch,
                // shows at once; one that arrives while this group is on screen still grows in.
                val firstInThisGroup = holder.seenKeys.add(key)
                val appearedBefore = !appearedKeys.add(appearedKeyPrefix + key)
                MutableTransitionState(!holder.initialized || (firstInThisGroup && appearedBefore))
                    .apply { targetState = true }
            }
        return AnimatedKeyedRow(item, key, visibility)
    }
    val currentIndex = items.withIndex().associate { (index, item) -> keyOf(item) to index }
    val merged = mutableListOf<AnimatedKeyedRow<T>>()
    val emitted = mutableSetOf<String>()
    var next = 0
    for (old in holder.rows) {
        val index = currentIndex[old.key]
        if (index != null) {
            while (next <= index) {
                val item = items[next++]
                if (emitted.add(keyOf(item))) merged += rowFor(item)
            }
        } else {
            // Reading the transition state here recomposes once the row has finished leaving.
            val gone = !old.visibility.targetState && old.visibility.isIdle
            if (!gone && !removeInstantly(old.key) && emitted.add(old.key)) merged += old
        }
    }
    while (next < items.size) {
        val item = items[next++]
        if (emitted.add(keyOf(item))) merged += rowFor(item)
    }
    holder.rows = merged
    holder.initialized = true
    SideEffect {
        merged.forEach { row -> row.visibility.targetState = row.key in currentIndex }
    }
    return merged
}
