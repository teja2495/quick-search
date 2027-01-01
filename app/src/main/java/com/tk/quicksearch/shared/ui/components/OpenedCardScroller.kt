package com.tk.quicksearch.shared.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import com.tk.quicksearch.shared.ui.theme.AppMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Glides the card just opened in an [ExpandableCardStack] to the top of the page.
 *
 * Cards resize while the page scrolls, so height changes above the opened card are cancelled out
 * during measurement, and the glide only has to cover the distance left to the top. A drag stops
 * the glide.
 */
internal class OpenedCardScroller(
    private val scrollState: ScrollState,
    private val scope: CoroutineScope,
    cardCount: Int,
) {
    val cardHeights = IntArray(cardCount)

    /** The gap above each card. */
    val gapHeights = IntArray(cardCount)

    private var expanded: List<Boolean> = emptyList()
    private var heldCard = NO_CARD
    private var glide: Job? = null

    /** The card the empty space at the end makes room for; kept while that space closes. */
    private var tailCard by mutableIntStateOf(NO_CARD)
    private val tailFraction = Animatable(0f)
    private var tailJob: Job? = null

    fun onExpandedChanged(current: List<Boolean>) {
        if (current == expanded) return
        val opened = current.indices.firstOrNull { current[it] && expanded.getOrNull(it) == false }
        val openCard = current.indexOf(true)
        expanded = current
        glide?.cancel()
        tailJob?.cancel()
        heldCard = opened ?: NO_CARD
        if (openCard != NO_CARD) {
            tailCard = openCard
            tailJob = scope.launch { tailFraction.snapTo(1f) }
        } else {
            tailJob = scope.launch { tailFraction.animateTo(0f, AppMotion.containerTransform()) }
        }
        if (opened != null) glide = scope.launch { glideToTop(opened) }
    }

    private suspend fun glideToTop(card: Int) {
        val startDistance = distanceToTop(card)
        scrollState.scroll {
            animate(initialValue = 1f, targetValue = 0f, animationSpec = AppMotion.containerTransform()) { left, _ ->
                scrollBy(distanceToTop(card) - startDistance * left)
            }
            // The page may still have been too short to scroll all the way; follow it as it grows.
            repeat(MAX_SETTLE_FRAMES) {
                val distance = distanceToTop(card)
                if (distance == 0f) return@scroll
                scrollBy(distance)
                withFrameNanos {}
            }
        }
    }

    private fun distanceToTop(card: Int): Float = (offsetOf(card) - scrollState.value).toFloat()

    private fun offsetOf(card: Int): Int = (0 until card).sumOf { cardHeights[it] + gapHeights[it] } + gapHeights[card]

    /** Called while measuring, before the page places its scrolled content, so both land in one frame. */
    fun onHeightChanged(heights: IntArray, index: Int, delta: Int) {
        val isAboveHeldCard = index < heldCard || (heights === gapHeights && index == heldCard)
        if (!isAboveHeldCard) return
        // Unobserved, so scrolling doesn't re-measure the cards.
        Snapshot.withoutReadObservation { scrollState.dispatchRawDelta(delta.toFloat()) }
    }

    /** The stack's height with enough empty space at the end for the open card to reach the top. */
    fun heightWithTail(contentHeight: Int): Int {
        val card = tailCard
        val fraction = tailFraction.value
        if (card == NO_CARD) return contentHeight
        val missing = (offsetOf(card) + scrollState.viewportSize - contentHeight).coerceAtLeast(0)
        return contentHeight + (missing * fraction).roundToInt()
    }

    private companion object {
        const val NO_CARD = -1
        const val MAX_SETTLE_FRAMES = 30
    }
}

/** Records this item's height in [heights] and lets [scroller] cancel out the change. */
internal fun Modifier.trackHeight(heights: IntArray?, index: Int, scroller: OpenedCardScroller?): Modifier =
    if (heights == null || scroller == null) {
        this
    } else {
        layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val previous = heights[index]
            heights[index] = placeable.height
            if (previous > 0 && previous != placeable.height) {
                scroller.onHeightChanged(heights, index, placeable.height - previous)
            }
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
    }

internal fun Modifier.openedCardTail(scroller: OpenedCardScroller?): Modifier =
    if (scroller == null) {
        this
    } else {
        layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, scroller.heightWithTail(placeable.height)) { placeable.place(0, 0) }
        }
    }
