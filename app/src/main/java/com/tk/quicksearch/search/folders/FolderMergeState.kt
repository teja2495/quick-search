package com.tk.quicksearch.search.folders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.tk.quicksearch.search.apps.DragCellHit
import com.tk.quicksearch.search.apps.FolderMergeDwellMillis
import com.tk.quicksearch.search.apps.FolderMergeEnterZoneFraction
import com.tk.quicksearch.search.apps.FolderMergeStayZoneFraction
import com.tk.quicksearch.search.apps.MergeCandidate
import com.tk.quicksearch.search.apps.MergeableReorderRestSlop
import com.tk.quicksearch.shared.util.hapticToggle
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * Drag-to-merge shared by the Pinned tab and the All Apps drawer. Resting a dragged item on the
 * center of another arms a merge with it once it has stayed still there for the dwell, so sliding
 * across an item doesn't merge.
 */
@Stable
internal class FolderMergeState(
    private val restSlopPx: Float,
) {
    var candidate by mutableStateOf<MergeCandidate?>(null)
        private set
    var isArmed by mutableStateOf(false)
        private set

    /** The item a drop would merge with now. */
    val armedTargetKey: String?
        get() = candidate?.key?.takeIf { isArmed }

    /**
     * Reports the dragged item at [position] over [targetKey]. Returns whether it is close enough
     * to the target's center to merge; otherwise the merge is called off.
     */
    fun update(
        targetKey: String,
        hit: DragCellHit,
        position: Offset,
    ): Boolean {
        val current = candidate?.takeIf { it.key == targetKey }
        val zone = if (current != null) FolderMergeStayZoneFraction else FolderMergeEnterZoneFraction
        if (!hit.isInMergeZone(zone)) {
            clear()
            return false
        }
        val stillResting =
            current != null &&
                (
                    isArmed ||
                        (
                            abs(position.x - current.anchorX) <= restSlopPx &&
                                abs(position.y - current.anchorY) <= restSlopPx
                        )
                )
        if (!stillResting) {
            isArmed = false
            candidate = MergeCandidate(key = targetKey, anchorX = position.x, anchorY = position.y)
        }
        return true
    }

    fun clear() {
        candidate = null
        isArmed = false
    }

    internal fun arm() {
        if (candidate != null) isArmed = true
    }
}

@Composable
internal fun rememberFolderMergeState(): FolderMergeState {
    val restSlopPx = with(LocalDensity.current) { MergeableReorderRestSlop.toPx() }
    val view = LocalView.current
    val state = remember(restSlopPx) { FolderMergeState(restSlopPx) }
    LaunchedEffect(state, state.candidate) {
        if (state.candidate == null) return@LaunchedEffect
        delay(FolderMergeDwellMillis)
        state.arm()
        hapticToggle(view)()
    }
    return state
}
