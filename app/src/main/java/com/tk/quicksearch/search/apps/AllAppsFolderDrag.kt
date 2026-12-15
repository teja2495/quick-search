package com.tk.quicksearch.search.apps

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.tk.quicksearch.search.apps.notificationDots.NotificationBadges
import com.tk.quicksearch.search.folders.FolderMergeState
import com.tk.quicksearch.search.folders.rememberFolderMergeState
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.theme.AppMotion
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Dragging an app this close to the grid's top or bottom edge scrolls it, faster toward the edge.
private val AutoScrollEdge = 72.dp
private val AutoScrollMaxSpeedPerSecond = 900.dp

/**
 * An app dragged in the All Apps drawer to group it with another app or a folder. The drawer is
 * sorted, so dragging never reorders: dropped anywhere else, the app goes back to its place. The
 * dragged app is drawn over the grid ([AllAppsDraggedTile]) so it stays under the finger while the
 * grid scrolls below it.
 */
@Stable
internal class AllAppsFolderDragState(
    private val gridState: LazyGridState,
    val merge: FolderMergeState,
    private val scope: CoroutineScope,
    private val isMergeTarget: (String) -> Boolean,
    private val onMerge: (dragged: AppInfo, targetKey: String) -> Unit,
) {
    /** The app being dragged or settling back into place. */
    var app by mutableStateOf<AppInfo?>(null)
        private set
    var isDragging by mutableStateOf(false)
        private set
    var center by mutableStateOf(Offset.Zero)
        private set
    var tileSize by mutableStateOf(IntSize.Zero)
        private set
    private var startCenter = Offset.Zero
    private var settleJob: Job? = null
    private var autoScrollEdgePx = 0f

    fun start(draggedApp: AppInfo) {
        val tile = tileOf(draggedApp.launchCountKey()) ?: return
        settleJob?.cancel()
        merge.clear()
        tileSize = tile.size
        center = tile.center()
        startCenter = center
        app = draggedApp
        isDragging = true
    }

    fun dragBy(
        x: Float,
        y: Float,
    ) {
        if (!isDragging) return
        center += Offset(x, y)
        updateMergeTarget()
    }

    fun end(completed: Boolean) {
        val draggedApp = app
        if (!isDragging || draggedApp == null) return
        val targetKey = merge.armedTargetKey?.takeIf { completed }
        isDragging = false
        merge.clear()
        if (targetKey != null) {
            app = null
            onMerge(draggedApp, targetKey)
            return
        }
        settleJob =
            scope.launch {
                val from = center
                val to = tileOf(draggedApp.launchCountKey())?.center()
                if (to != null) {
                    animate(0f, 1f, animationSpec = AppMotion.placement()) { progress, _ ->
                        center = lerp(from, to, progress)
                    }
                }
                app = null
            }
    }

    /**
     * Scrolls the grid while the dragged app is held near an edge it was moved toward. Apps passing
     * under the finger meanwhile aren't merge targets, so the grid doesn't stop on them; once the
     * grid can't scroll further that way, whatever is under the finger can be merged with.
     */
    suspend fun autoScroll(
        edgePx: Float,
        maxSpeedPx: Float,
    ) {
        autoScrollEdgePx = edgePx
        var wasScrolling = false
        var lastFrame = withFrameNanos { it }
        while (isDragging) {
            val frame = withFrameNanos { it }
            val seconds = (frame - lastFrame) / 1_000_000_000f
            lastFrame = frame
            val depth = scrollDepth()
            if (depth == 0f) {
                // Reached the end, or moved out of the edge: pick up the app under the finger.
                if (wasScrolling) updateMergeTarget()
                wasScrolling = false
                continue
            }
            wasScrolling = true
            merge.clear()
            gridState.scrollBy((depth / edgePx).coerceIn(-1f, 1f) * maxSpeedPx * seconds)
        }
    }

    /**
     * How far the dragged app reaches into an edge it was moved toward and the grid can still scroll
     * toward: negative at the top, positive at the bottom, zero when it shouldn't scroll.
     */
    private fun scrollDepth(): Float {
        val edgePx = autoScrollEdgePx
        if (edgePx <= 0f) return 0f
        val viewportHeight = gridState.layoutInfo.viewportSize.height
        val intoTop = edgePx - center.y
        if (intoTop > 0f && center.y < startCenter.y && gridState.canScrollBackward) return -intoTop
        val intoBottom = center.y - (viewportHeight - edgePx)
        if (intoBottom > 0f && center.y > startCenter.y && gridState.canScrollForward) return intoBottom
        return 0f
    }

    private fun updateMergeTarget() {
        // The grid is scrolling under the finger: nothing is being aimed at yet.
        if (scrollDepth() != 0f) {
            merge.clear()
            return
        }
        val draggedKey = app?.launchCountKey()
        val target =
            gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                val key = item.key as? String
                key != null &&
                    key != draggedKey &&
                    isMergeTarget(key) &&
                    center.x >= item.offset.x &&
                    center.x < item.offset.x + item.size.width &&
                    center.y >= item.offset.y &&
                    center.y < item.offset.y + item.size.height
            }
        if (target == null) {
            merge.clear()
            return
        }
        val fromCenter = center - target.center()
        merge.update(
            targetKey = target.key as String,
            hit =
                DragCellHit(
                    index = target.index,
                    isOnItem = true,
                    offsetFractionX = abs(fromCenter.x) / target.size.width.coerceAtLeast(1),
                    offsetFractionY = abs(fromCenter.y) / target.size.height.coerceAtLeast(1),
                ),
            position = center,
        )
    }

    private fun tileOf(key: String): LazyGridItemInfo? =
        gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    private fun LazyGridItemInfo.center(): Offset =
        Offset(offset.x + size.width / 2f, offset.y + size.height / 2f)
}

/** [targetKeys] are the grid keys of the apps and folders a dragged app can be dropped on. */
@Composable
internal fun rememberAllAppsFolderDragState(
    gridState: LazyGridState,
    targetKeys: Set<String>,
    onMerge: (dragged: AppInfo, targetKey: String) -> Unit,
): AllAppsFolderDragState {
    val merge = rememberFolderMergeState()
    val scope = rememberCoroutineScope()
    val currentTargetKeys by rememberUpdatedState(targetKeys)
    val currentOnMerge by rememberUpdatedState(onMerge)
    val state =
        remember(gridState, merge, scope) {
            AllAppsFolderDragState(
                gridState = gridState,
                merge = merge,
                scope = scope,
                isMergeTarget = { it in currentTargetKeys },
                onMerge = { app, targetKey -> currentOnMerge(app, targetKey) },
            )
        }
    val density = LocalDensity.current
    LaunchedEffect(state, state.isDragging) {
        if (!state.isDragging) return@LaunchedEffect
        with(density) { state.autoScroll(AutoScrollEdge.toPx(), AutoScrollMaxSpeedPerSecond.toPx()) }
    }
    return state
}

/**
 * The dragged app under the finger, with the Pinned tab's drag scale and fade. Align it to the
 * absolute top left of the box holding the grid.
 */
@Composable
internal fun AllAppsDraggedTile(
    state: AllAppsFolderDragState,
    isMergeTargetFull: Boolean,
    appIconSizeStep: Int,
    iconPackPackage: String?,
    appIconShape: AppIconShape,
    modifier: Modifier = Modifier,
) {
    val app = state.app ?: return
    val isMerging = state.merge.armedTargetKey != null
    val scale by animateFloatAsState(
        targetValue =
            when {
                isMerging -> MergeSourcePinnedAppScale
                state.isDragging -> DraggedPinnedAppScale
                else -> 1f
            },
        animationSpec = AppMotion.dragFeedback(),
        label = "allAppsDragScale",
    )
    val tileAlpha by animateFloatAsState(
        targetValue =
            when {
                isMerging && isMergeTargetFull -> FullFolderMergeSourceAlpha
                state.isDragging -> DraggedPinnedAppAlpha
                else -> 1f
            },
        animationSpec = AppMotion.dragFeedback(),
        label = "allAppsDragAlpha",
    )
    val tileWidth = with(LocalDensity.current) { state.tileSize.width.toDp() }
    AllAppsDialogGridItem(
        app = app,
        appIconSizeStep = appIconSizeStep,
        iconPackPackage = iconPackPackage,
        appIconShape = appIconShape,
        notificationBadges = NotificationBadges.None,
        onClick = {},
        modifier =
            modifier
                // Grid item offsets run from the left edge in every layout direction.
                .absoluteOffset { (state.center - Offset(state.tileSize.width / 2f, state.tileSize.height / 2f)).round() }
                .width(tileWidth)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = tileAlpha
                }
                .clearAndSetSemantics {},
    )
}
