package com.tk.quicksearch.widgetsPanel

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.RemoteViews
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.GraphicsContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.CrashLogManager
import com.tk.quicksearch.shared.util.MemoryDiagnostics
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

private const val WIDGET_EDIT_LONG_PRESS_CONFIRMATION_MS = 100L

/** Key describing the displayed widget bounds/config options synced to [AppWidgetManager]. */
internal data class DisplayedWidgetOptionsKey(
    val widthDp: Int,
    val heightDp: Int,
    val columnSpan: Int,
    val rowSpan: Int,
    val density: Float,
    val orientation: Int,
)

/**
 * Host that vends a host view capable of detecting long-press regardless of whether the widget's
 * own children consume touches, and forwarding the in-progress drag after long-press so the user
 * doesn't have to lift and re-press.
 */
internal class WidgetPanelHost(
    context: Context,
    hostId: Int,
    private val isPanelHost: Boolean = false,
) : AppWidgetHost(context, hostId) {
    init {
        MemoryDiagnostics.widgetHostCreated()
    }

    var onWidgetLongPress: ((appWidgetId: Int) -> Unit)? = null
    var onWidgetDragMove: ((appWidgetId: Int, totalDeltaX: Float, totalDeltaY: Float) -> Unit)? =
        null
    var onWidgetDragEnd: ((appWidgetId: Int) -> Unit)? = null
    var onWidgetTouch: ((appWidgetId: Int) -> Boolean)? = null

    /**
     * Per-widget readiness states, so one widget finishing inflation only recomposes its own slot
     * instead of invalidating every widget on the page.
     */
    private val contentAvailableStates = ConcurrentHashMap<Int, MutableState<Boolean>>()

    fun contentAvailableState(appWidgetId: Int): State<Boolean> =
        contentAvailableStates.getOrPut(appWidgetId) { mutableStateOf(false) }

    /**
     * Provider for whether the surrounding scroll container is currently scrolling/flinging.
     * When true, ACTION_DOWN on a widget should not arm the long-press timer (e.g. the user is
     * tapping the widget to halt a fling, not asking to enter edit mode).
     */
    var isScrollInProgressProvider: () -> Boolean = { false }

    private val liveViews = mutableSetOf<WidgetPanelHostView>()

    /** The latest view made for each widget, kept while detached so showing it again reuses it. */
    private val viewsById = mutableMapOf<Int, WidgetPanelHostView>()

    /** Last option configuration verified/applied to [AppWidgetManager] for each widget id. */
    private val appliedOptionKeys = ConcurrentHashMap<Int, DisplayedWidgetOptionsKey>()

    private val appContext = context.applicationContext
    private val appWidgetManager = AppWidgetManager.getInstance(appContext)

    private var isLifecycleStarted = false
    private var isSuspended = false

    /** [latestListenGeneration] when this host last became the listener. */
    private var listenGeneration = latestListenGeneration

    /** Whether kept views may lack updates that arrived while another host was the listener. */
    private var hasMissedUpdates = false

    /** Set while [refreshKeptViews] re-registers a view, so [onCreateView] returns it as is. */
    private var viewBeingRefreshed: WidgetPanelHostView? = null

    /**
     * The provider of [appWidgetId], or null when the id is no longer bound. Answers repeat lookups
     * from memory; the first one is a call into the system, so prefer [preloadProviderInfo] off the
     * main thread where a surface can wait for it.
     */
    fun providerInfo(appWidgetId: Int): AppWidgetProviderInfo? =
        lookupProviderInfo(appWidgetManager, appWidgetId)

    /** Looks up [appWidgetIds] on a background thread; returns the ids that are still bound. */
    suspend fun preloadProviderInfo(appWidgetIds: Collection<Int>): Set<Int> =
        preloadProviderInfo(appContext, appWidgetIds)

    fun isOptionsSynced(appWidgetId: Int, key: DisplayedWidgetOptionsKey): Boolean =
        appliedOptionKeys[appWidgetId] == key

    /**
     * Verifies and updates [AppWidgetManager] options off the main thread so [AndroidView.update]
     * never blocks composition/layout on Binder IPC.
     */
    suspend fun syncOptionsIfNeeded(
        appWidgetId: Int,
        key: DisplayedWidgetOptionsKey,
        desiredOptions: Bundle,
    ) {
        if (appliedOptionKeys[appWidgetId] == key) return
        withContext(Dispatchers.IO) {
            val currentOptions = appWidgetManager.getAppWidgetOptions(appWidgetId)
            if (!widgetOptionsMatch(currentOptions.asWidgetOptionValues(), desiredOptions.asWidgetOptionValues())) {
                // The bundle already contains exact bounds and responsive sizes. Calling the
                // legacy updateAppWidgetSize afterward clears SIZES and triggers another update.
                appWidgetManager.updateAppWidgetOptions(appWidgetId, desiredOptions)
            }
            appliedOptionKeys[appWidgetId] = key
        }
    }

    /**
     * Returns the host view for [appWidgetId]. A view this host made earlier that is no longer on
     * screen (Home hides its widgets while a query is typed) is reused as is, instead of fetching
     * and inflating the provider's views again.
     */
    fun obtainView(
        context: Context,
        appWidgetId: Int,
        info: AppWidgetProviderInfo,
        graphicsContext: GraphicsContext,
    ): AppWidgetHostView {
        val cached = viewsById[appWidgetId]
        if (
            cached != null &&
            !cached.isAttachedToWindow &&
            cached.context === context &&
            cached.appWidgetInfo?.provider == info.provider
        ) {
            (cached.parent as? ViewGroup)?.removeView(cached)
            if (liveViews.add(cached)) MemoryDiagnostics.widgetViewCreated()
            return cached
        }
        return createView(context, appWidgetId, info).also { view ->
            if (isPanelHost && info.profile == Process.myUserHandle()) {
                (view as WidgetPanelHostView).startSnapshotCapture(
                    appWidgetId = appWidgetId,
                    provider = info.provider,
                    graphicsContext = graphicsContext,
                    isScrollInProgress = { isScrollInProgressProvider() },
                )
            }
        }
    }

    /** Clips [view] to the user's card corner radius (see `widgetCardShape`). */
    fun setCornerRadius(view: AppWidgetHostView, radiusPx: Float) {
        (view as? WidgetPanelHostView)?.cornerRadiusPx = radiusPx
    }

    /** Ids of widgets whose kept view can be shown again without fetching and inflating it. */
    fun keptViewIds(): Set<Int> =
        viewsById.filterValues { !it.isAttachedToWindow }.keys.toSet()

    /** Drops kept views of widgets that are no longer shown by this surface. */
    fun retainViews(appWidgetIds: Set<Int>) {
        val iterator = viewsById.entries.iterator()
        while (iterator.hasNext()) {
            val (appWidgetId, view) = iterator.next()
            if (appWidgetId !in appWidgetIds && !view.isAttachedToWindow) {
                view.releaseCallbacks()
                iterator.remove()
            }
        }
    }

    override fun deleteAppWidgetId(appWidgetId: Int) {
        super.deleteAppWidgetId(appWidgetId)
        removeSnapshot(appWidgetId)
        sharedProviderInfoCache.remove(appWidgetId)
        appliedOptionKeys.remove(appWidgetId)
        contentAvailableStates.remove(appWidgetId)
        viewsById.remove(appWidgetId)?.let { view -> if (!view.isAttachedToWindow) view.releaseCallbacks() }
    }

    fun removeSnapshot(appWidgetId: Int) {
        viewsById[appWidgetId]?.stopSnapshotCapture()
        WidgetPanelSnapshots.remove(appContext, appWidgetId)
    }

    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView =
        viewBeingRefreshed ?: WidgetPanelHostView(context, isPanelHost).also { view ->
            appWidget?.provider?.packageName?.let(CrashLogManager::registerHostedWidgetPackage)
            view.onLongPress = { onWidgetLongPress?.invoke(appWidgetId) }
            view.isLongPressEnabled = { onWidgetLongPress != null }
            view.onDragMove = { dx, dy -> onWidgetDragMove?.invoke(appWidgetId, dx, dy) }
            view.onDragEnd = { onWidgetDragEnd?.invoke(appWidgetId) }
            view.onTouchStarted = { onWidgetTouch?.invoke(appWidgetId) ?: false }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                view.setExecutor(widgetInflationExecutor)
            }
            if (isPanelHost) {
                viewsById[appWidgetId]?.stopSnapshotCapture()
                contentAvailableStates[appWidgetId]?.value = false
            }
            view.onContentChanged = { hasContent ->
                if (viewsById[appWidgetId] === view) {
                    contentAvailableStates.getOrPut(appWidgetId) { mutableStateOf(hasContent) }.value = hasContent
                }
            }
            view.isScrollInProgressProvider = { isScrollInProgressProvider() }
            view.onDetached = {
                if (liveViews.remove(view)) MemoryDiagnostics.widgetViewsReleased(1)
            }
            liveViews.add(view)
            viewsById[appWidgetId] = view
            MemoryDiagnostics.widgetViewCreated()
        }

    override fun onProviderChanged(
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo,
    ) {
        sharedProviderInfoCache[appWidgetId] = CachedProviderInfo(appWidget)
        appliedOptionKeys.remove(appWidgetId)
        super.onProviderChanged(appWidgetId, appWidget)
    }

    override fun onProvidersChanged() {
        sharedProviderInfoCache.clear()
        appliedOptionKeys.clear()
        WidgetPickerCatalogCache.invalidate()
        super.onProvidersChanged()
    }

    /**
     * Cancel any pending long-press timers across every live widget host view. Called when the
     * surrounding scroll starts so a finger that landed on a widget right before a scroll began
     * doesn't accidentally promote to edit mode after the 500ms long-press timeout. Necessary
     * because once Compose's scroll consumes pointer events the host view may not see further
     * ACTION_MOVE events to trigger its own slop-based cancellation.
     */
    fun cancelAllPendingLongPresses() {
        liveViews.forEach { it.cancelPendingLongPress() }
    }

    /**
     * Starts listening for widget updates. Every surface that hosts panel widgets (the panel and
     * Home) uses the same host id, and the system keeps only the most recent listener per host id,
     * so the newest surface takes over updates and hands them back when it is released.
     */
    fun startListeningShared() {
        // Listening again would make the system resend, and this host re-apply, every widget's views.
        if (activeHosts.lastOrNull() === this) {
            catchUpIfShown()
            return
        }
        activeHosts.remove(this)
        val current = activeHosts.lastOrNull()
        if (!isPanelHost && current != null && current.isPanelHost && !current.isSuspended) {
            // The panel is on screen. Returning from a widget's bind or configure screen starts
            // every host again; taking updates from the panel here would send a just-added
            // widget's first views to this host, leaving the panel's view loading. Queue behind
            // the panel instead, taking over when it stops listening.
            activeHosts.add(activeHosts.size - 1, this)
            return
        }
        activeHosts.add(this)
        becomeListener()
    }

    /**
     * Makes this host the system's listener. The system tracks which updates were delivered per
     * host id, not per surface: whatever arrived while another host listened counts as delivered
     * and is never resent, so this host has to fetch it itself.
     */
    private fun becomeListener() {
        if (listenGeneration != latestListenGeneration && viewsById.isNotEmpty()) hasMissedUpdates = true
        listenGeneration = ++latestListenGeneration
        startListening()
        catchUpIfShown()
    }

    /** A hidden surface waits until it is shown, so it never re-applies views nobody sees. */
    private fun catchUpIfShown() {
        if (!hasMissedUpdates || isSuspended) return
        hasMissedUpdates = false
        refreshKeptViews()
    }

    /** Re-applies the system's current content onto the existing views, without rebuilding them. */
    private fun refreshKeptViews() {
        viewsById.toMap().forEach { (appWidgetId, view) ->
            val info = providerInfo(appWidgetId) ?: return@forEach
            if (view.appWidgetInfo?.provider != info.provider) return@forEach
            viewBeingRefreshed = view
            try {
                // The only public way to fetch a widget's current RemoteViews.
                createView(view.context, appWidgetId, info)
            } finally {
                viewBeingRefreshed = null
            }
            // List contents change separately from the RemoteViews that hold the list.
            view.refreshCollections()
        }
    }

    /**
     * Listens for widget updates only while [lifecycle] is started, so a hidden surface does not
     * apply other apps' widget updates in the background; the system sends the missed ones when
     * listening starts again. Returns how to stop following [lifecycle].
     */
    fun listenWhileStarted(lifecycle: Lifecycle): () -> Unit {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        isLifecycleStarted = true
                        applyListening()
                    }
                    Lifecycle.Event.ON_STOP -> {
                        isLifecycleStarted = false
                        applyListening()
                    }
                    else -> Unit
                }
            }
        lifecycle.addObserver(observer)
        return { lifecycle.removeObserver(observer) }
    }

    /**
     * Stops applying widget updates while [suspended], such as while Home hides its widgets for a
     * query. Like a stopped surface, the system sends the missed updates when listening resumes.
     */
    fun setSuspended(suspended: Boolean) {
        if (isSuspended == suspended) return
        isSuspended = suspended
        applyListening()
    }

    private fun applyListening() {
        when {
            isLifecycleStarted && !isSuspended -> startListeningShared()
            // While the app is in the foreground, the panel keeps listening after its page closes.
            // Listening again makes the system resend every widget's views, and re-applying them
            // on entry visibly reloads the widgets (lists blank, backgrounds flash). Applying the
            // occasional update to the kept views off screen is cheaper than that.
            isPanelHost && isLifecycleStarted && viewsById.isNotEmpty() -> listenInBackground()
            else -> pauseListening()
        }
    }

    /** Listens without taking updates from a surface that is showing its widgets now. */
    private fun listenInBackground() {
        if (this in activeHosts) {
            // The panel took updates while its page was open. If a surface showing widgets (Home)
            // queued behind it, hand updates back now; otherwise that surface's widgets (such as a
            // clock that updates every second) stay frozen until the app is restarted.
            if (activeHosts.lastOrNull() !== this) return
            val waiting = activeHosts.getOrNull(activeHosts.size - 2) ?: return
            if (waiting.viewsById.isEmpty()) return
            activeHosts.remove(this)
            activeHosts.add(0, this)
            waiting.becomeListener()
            return
        }
        activeHosts.add(0, this)
        if (activeHosts.size == 1) becomeListener()
    }

    /** Stops this host's updates, handing them back to the previous surface if it was the listener. */
    private fun pauseListening() {
        if (this !in activeHosts) return
        val wasActiveListener = activeHosts.lastOrNull() === this
        activeHosts.remove(this)
        if (!wasActiveListener) return
        // Hidden hosts don't take over: they would mark this host's updates as delivered, forcing
        // a refresh every time it returns (Home pauses on each query). They catch up when shown.
        activeHosts.removeAll { it.isSuspended }
        val nextListener = activeHosts.lastOrNull()
        if (nextListener == null) stopListening() else nextListener.becomeListener()
    }

    /**
     * Called when the surface showing this host is disposed but the host is kept for its next
     * showing: drops the surface's callbacks, keeping the widget views (and, for the panel, their
     * updates while the app is in the foreground).
     */
    fun detachSurface() {
        onWidgetLongPress = null
        onWidgetDragMove = null
        onWidgetDragEnd = null
        onWidgetTouch = null
        isScrollInProgressProvider = { false }
        setSuspended(true)
    }

    fun release() {
        val releasedViewCount = liveViews.size
        liveViews.toList().forEach { it.releaseCallbacks() }
        liveViews.clear()
        viewsById.values.forEach { it.releaseCallbacks() }
        viewsById.clear()
        appliedOptionKeys.clear()
        contentAvailableStates.clear()
        isLifecycleStarted = false
        onWidgetLongPress = null
        onWidgetDragMove = null
        onWidgetDragEnd = null
        onWidgetTouch = null
        isScrollInProgressProvider = { false }
        pauseListening()
        clearViews()
        MemoryDiagnostics.widgetViewsReleased(releasedViewCount)
        MemoryDiagnostics.widgetHostReleased()
    }

    companion object {
        private class CachedProviderInfo(val info: AppWidgetProviderInfo?)

        /** Process-wide cache shared by both Home and panel hosts so no id is queried twice. */
        private val sharedProviderInfoCache = ConcurrentHashMap<Int, CachedProviderInfo>()

        @OptIn(ExperimentalCoroutinesApi::class)
        internal val widgetInflationExecutor =
            Dispatchers.Default.limitedParallelism(
                Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
            ).asExecutor()

        // Main-thread only: hosts are created and released from composition effects.
        private val activeHosts = mutableListOf<WidgetPanelHost>()

        /** Main-thread only: counts every time any host became the listener. */
        private var latestListenGeneration = 0

        internal fun lookupProviderInfo(
            manager: AppWidgetManager,
            appWidgetId: Int,
        ): AppWidgetProviderInfo? {
            sharedProviderInfoCache[appWidgetId]?.let { return it.info }
            val resolved = manager.getAppWidgetInfo(appWidgetId)
            sharedProviderInfoCache[appWidgetId] = CachedProviderInfo(resolved)
            return resolved
        }

        internal suspend fun preloadProviderInfo(
            context: Context,
            appWidgetIds: Collection<Int>,
        ): Set<Int> {
            if (appWidgetIds.isEmpty()) return emptySet()
            val manager = AppWidgetManager.getInstance(context.applicationContext)
            val missing = appWidgetIds.filter { !sharedProviderInfoCache.containsKey(it) }
            if (missing.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    missing.map { id ->
                        async { sharedProviderInfoCache[id] = CachedProviderInfo(manager.getAppWidgetInfo(id)) }
                    }.awaitAll()
                }
            }
            return appWidgetIds.filterTo(HashSet()) { sharedProviderInfoCache[it]?.info != null }
        }

        internal fun clearProviderInfoCache() {
            sharedProviderInfoCache.clear()
        }
    }
}

@Suppress("DEPRECATION")
private fun Bundle.asWidgetOptionValues(): Map<String, Any?> = keySet().associateWith { get(it) }

/**
 * Detects long-press at the parent level via `onInterceptTouchEvent`, then takes over the gesture
 * and forwards drag deltas via callbacks so the user can long-press-and-drag in a single motion.
 *
 * Cancels the pending long-press on explicit ACTION_CANCEL or after movement passes Android's
 * standard touch slop. The surrounding Compose scroll also cancels pending presses as soon as it
 * starts scrolling.
 */
private class WidgetPanelHostView(
    context: Context,
    private val isPanelHost: Boolean,
) : AppWidgetHostView(context) {
    /** Set by the composable showing this view, before its first draw. */
    var cornerRadiusPx = DesignTokens.WidgetPanelCornerRadius.value * resources.displayMetrics.density
        set(value) {
            if (field == value) return
            field = value
            invalidateOutline()
        }
    var onLongPress: (() -> Unit)? = null
    var isLongPressEnabled: () -> Boolean = { false }
    var onDragMove: ((deltaX: Float, deltaY: Float) -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null
    var onTouchStarted: (() -> Boolean)? = null
    var onContentChanged: ((Boolean) -> Unit)? = null
    var onDetached: (() -> Unit)? = null
    var isScrollInProgressProvider: () -> Boolean = { false }
    private var snapshotCapture: WidgetPanelSnapshots.Capture? = null
    private var fallbackView: View? = null
    private var reportedContent = false
    private val reportDrawnContent = Runnable {
        val hasContent = renderedContent() != null
        if (reportedContent != hasContent) {
            reportedContent = hasContent
            onContentChanged?.invoke(hasContent)
        }
    }

    fun startSnapshotCapture(
        appWidgetId: Int,
        provider: ComponentName,
        graphicsContext: GraphicsContext,
        isScrollInProgress: () -> Boolean,
    ) {
        snapshotCapture =
            WidgetPanelSnapshots.Capture(
                host = this,
                hasContent = { renderedContent() != null },
                isScrollInProgress = isScrollInProgress,
                id = appWidgetId,
                provider = provider,
                graphicsContext = graphicsContext,
            )
    }

    fun stopSnapshotCapture() {
        snapshotCapture?.cancel()
        snapshotCapture = null
    }

    private fun renderedContent(): View? =
        getChildAt(0)?.takeIf { it !== fallbackView }

    // The panel covers its placeholder with a loading card, so a blank view is enough. The
    // provider's initial layout must not be used: when its first update uses that same layout,
    // Android applies the update onto the placeholder instead of adding a new view, and the
    // widget's content would never be told apart from the placeholder.
    override fun getDefaultView(): View =
        if (isPanelHost) View(context).also(::rememberFallbackView) else super.getDefaultView()

    override fun getErrorView(): View = super.getErrorView().also(::rememberFallbackView)

    private fun rememberFallbackView(view: View) {
        if (!isPanelHost) return
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        fallbackView = view
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (!isPanelHost) {
            super.dispatchDraw(canvas)
            return
        }
        // Android may still be inflating the widget or showing its default/error view.
        // Keep the preview until the provider's content is actually drawn.
        val hasContent = renderedContent() != null
        if (hasContent) {
            super.dispatchDraw(canvas)
            snapshotCapture?.onDraw()
        }
        if (hasContent != reportedContent) {
            removeCallbacks(reportDrawnContent)
            post(reportDrawnContent)
        }
    }

    /** Makes the widget's lists ask their provider for current items. */
    fun refreshCollections() = refreshCollections(this)

    private fun refreshCollections(group: ViewGroup) {
        for (index in 0 until group.childCount) {
            when (val child = group.getChildAt(index)) {
                is AdapterView<*> -> (child.adapter as? BaseAdapter)?.notifyDataSetChanged()
                is ViewGroup -> refreshCollections(child)
            }
        }
    }

    fun cancelPendingLongPress() {
        longPressArmed = false
        removeCallbacks(longPressRunnable)
    }

    fun releaseCallbacks() {
        removeCallbacks(longPressRunnable)
        removeCallbacks(reportDrawnContent)
        stopSnapshotCapture()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setExecutor(null)
        onLongPress = null
        isLongPressEnabled = { false }
        onDragMove = null
        onDragEnd = null
        onTouchStarted = null
        onContentChanged = null
        onDetached = null
        isScrollInProgressProvider = { false }
    }

    override fun setAppWidget(
        appWidgetId: Int,
        info: AppWidgetProviderInfo?,
    ) {
        super.setAppWidget(appWidgetId, info)
        // Drop the framework's default widget padding so the widget fills its grid cell and lines
        // up with the Quick Note card; the rounded outline below then clips the widget's own
        // background instead of an inset square.
        setPadding(0, 0, 0, 0)
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)
        if (!isPanelHost) onContentChanged?.invoke(remoteViews != null)
    }

    init {
        outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(
                    view: View,
                    outline: Outline,
                ) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                }
            }
        clipToOutline = true
    }

    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var longPressFired = false
    private var longPressArmed = false
    private var dragHandled = false
    private var focusClearTouch = false
    private var cancellingChildren = false
    private val longPressRunnable =
        Runnable {
            if (!longPressArmed || longPressFired) return@Runnable
            longPressArmed = false
            if (!isLongPressEnabled()) return@Runnable
            longPressFired = true
            dragHandled = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onLongPress?.invoke()
            cancelChildren()
            parent?.requestDisallowInterceptTouchEvent(true)
        }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                focusClearTouch = onTouchStarted?.invoke() == true
                if (focusClearTouch) {
                    longPressArmed = false
                    removeCallbacks(longPressRunnable)
                    return true
                }
                downRawX = ev.rawX
                downRawY = ev.rawY
                longPressFired = false
                dragHandled = false
                longPressArmed = false
                removeCallbacks(longPressRunnable)
                // Don't arm long-press if the surrounding scroll is mid-fling — the user is
                // tapping to stop momentum, not asking to edit. The short confirmation buffer
                // prevents a delayed RemoteViews touch-up from being mistaken for a long press.
                if (isLongPressEnabled() && !isScrollInProgressProvider()) {
                    longPressArmed = true
                    postDelayed(
                        longPressRunnable,
                        longPressTimeout + WIDGET_EDIT_LONG_PRESS_CONFIRMATION_MS,
                    )
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (!longPressFired) {
                    if (
                        abs(ev.rawX - downRawX) > touchSlop ||
                        abs(ev.rawY - downRawY) > touchSlop
                    ) {
                        longPressArmed = false
                        removeCallbacks(longPressRunnable)
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                longPressArmed = false
                removeCallbacks(longPressRunnable)
                if (focusClearTouch) {
                    focusClearTouch = false
                    return true
                }
            }
        }
        if (focusClearTouch) return true
        val handled = super.dispatchTouchEvent(ev)
        // Claim the gesture on down while a long-press can still fire. Otherwise a press on a
        // non-clickable part of the widget is declined, the host (e.g. Compose interop) stops
        // delivering the rest of the gesture, and the drag after the long-press never arrives.
        return handled || (ev.actionMasked == MotionEvent.ACTION_DOWN && longPressArmed)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        longPressFired || (isPanelHost && renderedContent() == null)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // The synthetic cancel sent to the widget's children must not end the drag that the
        // long-press just started.
        if (cancellingChildren) return true
        if (!dragHandled) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                onDragMove?.invoke(event.rawX - downRawX, event.rawY - downRawY)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                onDragEnd?.invoke()
                dragHandled = false
                longPressFired = false
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        removeCallbacks(reportDrawnContent)
        snapshotCapture?.cancel()
        onDetached?.invoke()
        super.onDetachedFromWindow()
    }

    private fun cancelChildren() {
        val now = SystemClock.uptimeMillis()
        val cancel =
            MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        // With no child touch target (the press landed on a non-clickable part of the widget),
        // ViewGroup delivers this cancel to our own onTouchEvent.
        cancellingChildren = true
        try {
            super.dispatchTouchEvent(cancel)
        } finally {
            cancellingChildren = false
            cancel.recycle()
        }
    }
}
