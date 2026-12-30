package com.tk.quicksearch.app.navigation

import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Root page switcher for Home / Widgets panel / Settings.
 *
 * One [progress] value (0 = [settled] page fully shown, 1 = [target] fully shown) drives every
 * visual: page offsets and the shared backdrop read it in the draw phase, so a drag or settle
 * never recomposes the pages per frame. A finger drag writes [progress] directly; on release a
 * spring continues from the finger's velocity, so a flick back to the origin is one continuous
 * motion. Programmatic navigation (taps, back) runs the same machinery with a tween.
 */
@Stable
class PageSwipeController internal constructor(
    initial: RootDestination,
    private val scope: CoroutineScope,
) {
    var settled by mutableStateOf(initial)
        private set
    var target by mutableStateOf<RootDestination?>(null)
        private set

    /** +1 when [target] enters from the right, -1 from the left. */
    private var direction by mutableStateOf(1)
    private val progressState = mutableFloatStateOf(0f)
    val progress: Float get() = progressState.floatValue

    private var animationJob: Job? = null
    private var headingToTarget = false

    internal var onPrepare: (RootDestination) -> Unit = {}
    internal var onSettled: (RootDestination) -> Unit = {}

    /**
     * Pages kept composed off screen after they were shown, so switching back to them is not a
     * cold start. Building the Widgets panel on every swipe from Home froze the slide's first frames.
     */
    private var retained by mutableStateOf(emptySet<RootDestination>())

    /** Pages that must be composed: the settled one, any page sliding in, and retained pages. */
    internal val composedPages: List<RootDestination>
        get() = (listOfNotNull(settled, target) + retained).distinct().sortedBy { it.ordinal }

    /** Whether [page] is on screen or sliding in, rather than only kept composed off screen. */
    internal fun isActive(page: RootDestination): Boolean = page == settled || page == target

    /** Horizontal offset of [page] as a fraction of the width. Read only in draw/layout lambdas. */
    internal fun offsetFraction(page: RootDestination): Float =
        when (page) {
            target -> direction * (1f - progress)
            settled -> -direction * progress
            else -> 1f
        }

    /** Keeps the Widgets panel warm while Home and the panel are in use; Settings releases it. */
    private fun updateRetained() {
        retained =
            when (settled) {
                RootDestination.Settings -> emptySet()
                RootDestination.WidgetsPanel -> retained + RootDestination.WidgetsPanel
                RootDestination.Search,
                RootDestination.AllAppsLeft,
                RootDestination.AllAppsRight,
                -> retained
            }
    }

    /** How much of [page] is on screen (0..1). Read only in draw/layout lambdas. */
    internal fun visibilityOf(page: RootDestination): Float {
        val t = target
        return when {
            t == null -> if (page == settled) 1f else 0f
            page == t -> progress
            page == settled -> 1f - progress
            else -> 0f
        }
    }

    /** Whether an opaque page fully hides the shared wallpaper. Read only in draw/layout lambdas. */
    internal fun isWallpaperHidden(): Boolean =
        RootDestination.entries.any { it.coversWallpaper && visibilityOf(it) >= 1f }

    /** Animates to [destination] unless a gesture already brought or is bringing it there. */
    internal fun navigateTo(
        destination: RootDestination,
        directionOverride: Int? = null,
    ) {
        val inFlight = target
        when {
            inFlight == null && destination == settled -> return
            inFlight == destination && headingToTarget -> return
            inFlight == destination -> {
                settle(toTarget = true, velocity = 0f, spec = navigationTween)
                return
            }
            inFlight != null && destination == settled -> {
                settle(toTarget = false, velocity = 0f, spec = navigationTween)
                return
            }
        }
        // A different page: restart from whichever page is mostly on screen.
        animationJob?.cancel()
        if (inFlight != null) {
            if (progress >= 0.5f) settled = inFlight
            target = null
            progressState.floatValue = 0f
            updateRetained()
        }
        if (destination == settled) return
        direction = directionOverride ?: if (destination.ordinal > settled.ordinal) 1 else -1
        target = destination
        // The new page is composed on the next frame. Its first composition can be slow (cold start),
        // and a clock started now would skip most of the slide, so start it after that frame.
        settle(toTarget = true, velocity = 0f, spec = navigationTween, afterTargetComposed = true)
    }

    /** Starts a finger-tracked reveal of [page]; [fingerDirection] is +1 for a drag to the right. */
    internal fun beginDrag(
        page: RootDestination,
        fingerDirection: Int,
    ): Boolean {
        if (target != null || page == settled) return false
        animationJob?.cancel()
        direction = -fingerDirection
        target = page
        progressState.floatValue = 0f
        onPrepare(page)
        return true
    }

    internal fun dragTo(fraction: Float) {
        if (target == null) return
        progressState.floatValue = fraction.coerceIn(0f, 1f)
    }

    /**
     * Ends a drag. [velocity] is in progress units per second, positive toward the target. When
     * committing, [onCommitted] runs first so the source page can tidy up while still composed.
     */
    internal fun release(
        commit: Boolean,
        velocity: Float,
        onCommitted: () -> Unit = {},
    ) {
        if (target == null) return
        headingToTarget = commit
        if (commit) onCommitted()
        settle(toTarget = commit, velocity = velocity, spec = releaseSpring)
    }

    private fun settle(
        toTarget: Boolean,
        velocity: Float,
        spec: AnimationSpec<Float>,
        afterTargetComposed: Boolean = false,
    ) {
        animationJob?.cancel()
        headingToTarget = toTarget
        animationJob =
            scope.launch {
                if (afterTargetComposed) withFrameNanos { }
                animate(
                    initialValue = progress,
                    targetValue = if (toTarget) 1f else 0f,
                    initialVelocity = velocity,
                    animationSpec = spec,
                ) { value, _ -> progressState.floatValue = value.coerceIn(0f, 1f) }
                val page = target ?: return@launch
                if (toTarget) settled = page
                target = null
                progressState.floatValue = 0f
                updateRetained()
                onSettled(settled)
            }
    }

    private companion object {
        val navigationTween: AnimationSpec<Float> =
            tween(NAVIGATION_ANIMATION_DURATION_MS, easing = AppMotion.EmphasizedEasing)
        // progress is a 0..1 fraction of the page width. The default Float threshold (0.01) ends
        // the spring ~1% of the width early and jumps the rest, a visible snap on the last frame.
        val releaseSpring: AnimationSpec<Float> =
            AppMotion.settle(visibilityThreshold = RELEASE_SPRING_THRESHOLD)
        const val RELEASE_SPRING_THRESHOLD = 0.0005f
    }
}

@Composable
internal fun rememberPageSwipeController(
    destination: RootDestination,
    settingsDetailType: SettingsDetailType?,
    onSettingsDetailTypeChange: (SettingsDetailType?) -> Unit,
): PageSwipeController {
    val scope = rememberCoroutineScope()
    val controller = remember(scope) { PageSwipeController(destination, scope) }
    val latestDestination by rememberUpdatedState(destination)
    val latestSettingsDetailType by rememberUpdatedState(settingsDetailType)
    val latestOnSettingsDetailTypeChange by rememberUpdatedState(onSettingsDetailTypeChange)
    controller.onPrepare = { target ->
        // Show the page Settings would open on, so the commit does not switch it mid-slide.
        if (target == RootDestination.Settings && latestSettingsDetailType == null) {
            SettingsNavigationMemory.getLastOpenedSettingsDetail()?.let(latestOnSettingsDetailTypeChange)
        }
    }
    // The navigation state stays the source of truth: if a committed swipe did not navigate there,
    // return to the page the state says is current.
    controller.onSettled = { page -> if (page != latestDestination) controller.navigateTo(latestDestination) }
    return controller
}

/** False while a root page is sliding or only being previewed by a gesture. */
internal val LocalRootPageSettled = compositionLocalOf { true }

/** False while a root page is only kept composed off screen (see [PageSwipeController.composedPages]). */
internal val LocalRootPageActive = compositionLocalOf { true }

/** [value] while this root page is active; the last active value while it is kept off screen. */
@Composable
internal fun <T> rememberLatestWhileActive(value: T): T {
    val holder = remember { arrayOfNulls<Any?>(1).also { it[0] = value } }
    if (LocalRootPageActive.current) holder[0] = value
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T
}

/** Lays out the composed root pages side by side, offset by the controller's progress. */
@Composable
internal fun PageSwipeHost(
    controller: PageSwipeController,
    destination: RootDestination,
    modifier: Modifier = Modifier,
    content: @Composable (RootDestination) -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        for (page in controller.composedPages) {
            key(page) {
                // Settings and All Apps have a translucent theme gradient. Its opaque base must travel with it
                // above the shared wallpaper so the gradient looks the same throughout the slide.
                val background =
                    if (page.coversWallpaper) {
                        Modifier.background(MaterialTheme.colorScheme.background)
                    } else {
                        Modifier
                    }
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                // A retained page sits off screen, undrawn, so it takes no touches.
                                val active = controller.isActive(page)
                                translationX = (if (active) controller.offsetFraction(page) else 1f) * size.width
                                alpha = if (active) 1f else 0f
                            }.then(background),
                ) {
                    CompositionLocalProvider(
                        LocalRootPageSettled provides
                            (page == destination && page == controller.settled && controller.target == null),
                        LocalRootPageActive provides controller.isActive(page),
                    ) {
                        content(page)
                    }
                }
            }
        }
    }
}

/**
 * Back from a root page to [target], driven by the predictive back gesture: [target] peeks in as
 * the gesture progresses (the same slide a page swipe uses), then a commit finishes the slide and
 * runs [onBack]. Without a live [LocalPageSwipeController] (e.g. overlay) it is a plain handler.
 */
@Composable
internal fun PageBackHandler(
    target: RootDestination = RootDestination.Search,
    enabled: Boolean = true,
    onBack: () -> Unit,
) {
    val controller = LocalPageSwipeController.current
    val latestOnBack by rememberUpdatedState(onBack)
    val pageActive = LocalRootPageActive.current
    if (controller == null) {
        BackHandler(enabled = enabled && pageActive) { latestOnBack() }
        return
    }
    PredictiveBackHandler(enabled = enabled && pageActive) { events ->
        val fingerDirection = if (target.ordinal > controller.settled.ordinal) -1 else 1
        val live = controller.beginDrag(target, fingerDirection)
        try {
            events.collect { event -> if (live) controller.dragTo(event.progress * BACK_PEEK_FRACTION) }
            if (live) controller.release(commit = true, velocity = 0f) { latestOnBack() } else latestOnBack()
        } catch (cancelled: CancellationException) {
            if (live) controller.release(commit = false, velocity = 0f)
            throw cancelled
        }
    }
}

/** How much of the previous page a full back gesture reveals before the user commits. */
private const val BACK_PEEK_FRACTION = 0.3f

/** Null when the host cannot reveal pages live (e.g. overlay), so gestures navigate on release. */
val LocalPageSwipeController = staticCompositionLocalOf<PageSwipeController?> { null }

private val FLING_VELOCITY = 400.dp

/** A fling forward still needs this share of the threshold, so a stray flick does not navigate. */
private const val MIN_FLING_DISTANCE_FRACTION = 0.25f

/**
 * Horizontal swipe detection shared by the root pages. [direction] is +1 for a swipe to the right
 * and -1 for a swipe to the left. When [targetFor] returns a page and a [controller] exists, that
 * page tracks the finger and release settles by velocity: a flick forward commits, a flick back
 * returns, a slow release commits past [thresholdPx]. [onSwipe] runs once a navigation commits.
 * Otherwise [onSwipe] runs on release once the drag passes [thresholdPx].
 * [onThresholdCrossed] fires each time a live drag moves past [thresholdPx] or back short of it.
 */
internal suspend fun PointerInputScope.detectPageSwipe(
    controller: PageSwipeController?,
    thresholdPx: Float,
    targetFor: (direction: Int) -> RootDestination?,
    onSwipe: (direction: Int) -> Unit,
    onThresholdCrossed: (pastThreshold: Boolean) -> Unit = {},
) {
    val velocityTracker = VelocityTracker()
    val flingVelocityPx = FLING_VELOCITY.toPx()
    var total = 0f
    var locked = 0
    var live = false
    var pastThreshold = false
    try {
        detectHorizontalDominantDrag(
            onDragStart = {
                velocityTracker.resetTracking()
                total = 0f
                locked = 0
                live = false
                pastThreshold = false
            },
            onHorizontalDrag = { change, amount ->
                velocityTracker.addPointerInputChange(change)
                total += amount
                if (locked == 0 && total != 0f) {
                    locked = if (total > 0f) 1 else -1
                    val target = controller?.let { targetFor(locked) }
                    live = target != null && controller.beginDrag(target, locked)
                }
                if (live && size.width > 0) {
                    controller?.dragTo(locked * total / size.width)
                }
                // Only a page that is tracking the finger can be pulled back short of the threshold.
                if (live && (locked * total >= thresholdPx) != pastThreshold) {
                    pastThreshold = !pastThreshold
                    onThresholdCrossed(pastThreshold)
                }
            },
            onDragEnd = {
                val distance = locked * total
                if (live && controller != null) {
                    val towardTarget = locked * velocityTracker.calculateVelocity().x
                    val commit =
                        when {
                            towardTarget >= flingVelocityPx ->
                                distance >= thresholdPx * MIN_FLING_DISTANCE_FRACTION
                            towardTarget <= -flingVelocityPx -> false
                            else -> distance >= thresholdPx
                        }
                    val committedDirection = locked
                    val width = size.width.coerceAtLeast(1)
                    controller.release(commit, towardTarget / width) { onSwipe(committedDirection) }
                } else if (locked != 0 && distance >= thresholdPx) {
                    onSwipe(locked)
                }
                total = 0f
                locked = 0
                live = false
            },
            onDragCancel = {
                if (live) controller?.release(commit = false, velocity = 0f)
                total = 0f
                locked = 0
                live = false
            },
        )
    } finally {
        // The pointer input can be cancelled mid-drag (restart/disposal); never leave a page half-revealed.
        if (live) controller?.release(commit = false, velocity = 0f)
    }
}

/**
 * Like `detectHorizontalDragGestures`, but a gesture whose touch-slop movement is mostly vertical
 * is ignored entirely. Otherwise a vertical swipe that drifts sideways would start revealing the
 * neighbouring page.
 *
 * [canStart] gets the signed movement past touch slop; returning false leaves the gesture
 * unconsumed for a detector further up.
 */
internal suspend fun PointerInputScope.detectHorizontalDominantDrag(
    canStart: (dragAmount: Float) -> Boolean = { true },
    onDragStart: () -> Unit,
    onHorizontalDrag: (change: PointerInputChange, dragAmount: Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    // A touch that went down on a horizontal scroller (see excludeFromPageSwipe) belongs to it.
    if (PageSwipeExclusion.isExcluded(down)) return@awaitEachGesture
    val touchSlop = viewConfiguration.touchSlop
    var moved = Offset.Zero
    val start: PointerInputChange
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        if (change.changedToUpIgnoreConsumed() || change.isConsumed) return@awaitEachGesture
        moved += change.positionChange()
        // Measure slop on each axis, not the combined distance: horizontal scrollers below (the
        // compact search engine row) count only x movement, and they must cross slop and consume
        // the drag before this does, or a slightly diagonal scroll turns into a page swipe.
        if (abs(moved.y) >= touchSlop && abs(moved.y) >= abs(moved.x)) return@awaitEachGesture
        if (abs(moved.x) >= touchSlop) {
            if (abs(moved.x) <= abs(moved.y) || !canStart(moved.x)) return@awaitEachGesture
            start = change
            break
        }
    }
    onDragStart()
    start.consume()
    onHorizontalDrag(start, moved.x)
    val completed =
        horizontalDrag(down.id) { change ->
            onHorizontalDrag(change, change.positionChange().x)
            change.consume()
        }
    if (completed) onDragEnd() else onDragCancel()
}

/**
 * Holds the touch that last went down inside an [excludeFromPageSwipe] area. Descendants see the
 * down event in the Main pass before the page swipe detector above them, so the mark is in place
 * by the time [detectHorizontalDominantDrag] checks it.
 */
private object PageSwipeExclusion {
    private var pointerId: PointerId? = null
    private var downUptimeMillis = -1L

    fun mark(down: PointerInputChange) {
        pointerId = down.id
        downUptimeMillis = down.uptimeMillis
    }

    fun isExcluded(down: PointerInputChange): Boolean =
        down.id == pointerId && down.uptimeMillis == downUptimeMillis
}

/**
 * Keeps root page swipes from starting on touches that begin anywhere in this element, so a
 * horizontal scroller (the compact search engine row) and its surrounding padding can be dragged
 * freely without the drag turning into a page swipe.
 */
internal fun Modifier.excludeFromPageSwipe(): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            PageSwipeExclusion.mark(awaitFirstDown(requireUnconsumed = false))
        }
    }
