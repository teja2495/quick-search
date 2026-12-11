package com.tk.quicksearch.overlay

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs

private const val OVERLAY_SCRIM_SWIPE_THRESHOLD_PX = 24f

/**
 * The search screen's swipe up/down actions, registered by the overlay's search route so the scrim
 * can run them for drags that no card or scroller inside the overlay handles.
 */
class OverlaySwipeHandlers {
    var onSwipeUp: () -> Unit = {}
    var onSwipeDown: () -> Unit = {}
}

val LocalOverlaySwipeHandlers = staticCompositionLocalOf<OverlaySwipeHandlers?> { null }

/**
 * The overlay's scrim: a tap dismisses it, a vertical swipe runs the configured swipe up/down
 * action. A plain clickable can't be used here because it treats a drag that ends inside its
 * bounds as a click, so every unhandled swipe closed the overlay. Gestures a child consumes
 * (cards, scrollers, buttons, two-finger swipes) are left alone.
 */
internal fun Modifier.overlayScrimGestures(
    handlers: OverlaySwipeHandlers,
    onClickLabel: String,
    onTap: () -> Unit,
): Modifier =
    semantics {
        role = Role.Button
        onClick(label = onClickLabel) {
            onTap()
            true
        }
    }.pointerInput(handlers) {
        awaitEachGesture {
            val down = awaitFirstDown()
            var totalX = 0f
            var totalY = 0f
            var moved = false
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } > 1) return@awaitEachGesture
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (change.isConsumed) return@awaitEachGesture
                if (!change.pressed) {
                    if (!moved) {
                        change.consume()
                        onTap()
                    }
                    return@awaitEachGesture
                }
                val delta = change.positionChange()
                totalX += delta.x
                totalY += delta.y
                if (abs(totalX) > viewConfiguration.touchSlop || abs(totalY) > viewConfiguration.touchSlop) {
                    moved = true
                }
                if (abs(totalY) > OVERLAY_SCRIM_SWIPE_THRESHOLD_PX && abs(totalY) > abs(totalX)) {
                    change.consume()
                    if (totalY < 0f) handlers.onSwipeUp() else handlers.onSwipeDown()
                    // One action per swipe: swallow the rest of the drag.
                    while (true) {
                        val rest = awaitPointerEvent()
                        rest.changes.forEach { it.consume() }
                        if (rest.changes.none { it.pressed }) return@awaitEachGesture
                    }
                }
            }
        }
    }
