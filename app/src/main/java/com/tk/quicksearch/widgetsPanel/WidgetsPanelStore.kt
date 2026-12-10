package com.tk.quicksearch.widgetsPanel

import android.appwidget.AppWidgetHost
import android.content.ComponentName
import android.content.Context
import android.os.Process
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Process-wide in-memory store for widgets panel and Home widget placements.
 *
 * Keeps the full widget list, lock state, and provider validation warm in RAM so entering the
 * widgets panel (or returning from Settings) renders on frame 1 with zero disk/JSON waterfall,
 * while coalescing and serializing all preference writes off the main thread.
 */
internal object WidgetsPanelStore {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val persistDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val persistScope = CoroutineScope(SupervisorJob() + persistDispatcher)

    private val loadMutex = Mutex()
    private val mutationVersion = AtomicLong(0L)
    private val pendingWidgetsWrite = AtomicReference<List<PanelWidgetInfo>?>(null)

    private val _allWidgets = MutableStateFlow<List<PanelWidgetInfo>>(emptyList())
    val allWidgets: StateFlow<List<PanelWidgetInfo>> = _allWidgets.asStateFlow()

    private val _homeWidgets = MutableStateFlow<List<PanelWidgetInfo>>(emptyList())
    val homeWidgets: StateFlow<List<PanelWidgetInfo>> = _homeWidgets.asStateFlow()

    private val _layoutLocked = MutableStateFlow<Boolean?>(null)
    val layoutLocked: StateFlow<Boolean?> = _layoutLocked.asStateFlow()

    @Volatile
    private var isLoaded: Boolean = false

    @Volatile
    var isValidated: Boolean = false
        private set

    fun invalidate() {
        isLoaded = false
        isValidated = false
        _layoutLocked.value = null
        WidgetPanelHost.clearProviderInfoCache()
        WidgetStackPageMemory.invalidate()
    }

    /**
     * Loads widget placements and lock state once off the main thread, preloads provider info for
     * both Home and panel widgets, and drops any restored widget ids that are no longer bound.
     */
    suspend fun loadAndValidate(context: Context) {
        if (isValidated) return
        val appContext = context.applicationContext
        loadMutex.withLock {
            if (isValidated) return
            val versionAtStart = mutationVersion.get()
            val (locked, stored) =
                withContext(Dispatchers.IO) {
                    val prefs = WidgetsPanelPreferences(appContext)
                    prefs.isLayoutLocked() to prefs.getWidgets()
                }
            if (_layoutLocked.value == null) _layoutLocked.value = locked
            val storedIds =
                stored.flatMapTo(HashSet()) { it.pageIds }.filterNotTo(HashSet(), ::isBuiltInPanelPage)
            val boundIds = WidgetPanelHost.preloadProviderInfo(appContext, storedIds)
            val invalidIds = storedIds - boundIds
            if (invalidIds.isNotEmpty()) {
                invalidIds.forEach { WidgetPanelSnapshots.remove(appContext, it) }
            }
            val cleaned = if (invalidIds.isEmpty()) stored else stored.dropUnboundPages(invalidIds)
            if (mutationVersion.get() == versionAtStart) {
                isLoaded = true
                publishInMemory(cleaned)
                if (invalidIds.isNotEmpty()) enqueueWidgetsWrite(appContext, cleaned)
            } else if (invalidIds.isNotEmpty()) {
                val updated = _allWidgets.value.dropUnboundPages(invalidIds)
                if (updated != _allWidgets.value) setWidgets(appContext, updated)
            }
            isLoaded = true
            isValidated = true
        }
    }

    /**
     * Post-first-draw warmup: loads & validates widget metadata, then pre-decodes page 0's panel
     * widget snapshots into RAM so the first swipe to the widgets panel shows previews on frame 1.
     */
    suspend fun warmInBackground(context: Context) {
        val appContext = context.applicationContext
        loadAndValidate(appContext)
        val firstPageWidgets =
            _allWidgets.value.filter { widget ->
                widget.isInPanel && widget.pageOrZero() == 0 && widget.panelFolderId == null
            }
        if (firstPageWidgets.isEmpty()) return
        val myProfile = Process.myUserHandle()
        val manager = android.appwidget.AppWidgetManager.getInstance(appContext)
        withContext(Dispatchers.IO) {
            coroutineScope {
                firstPageWidgets.mapNotNull { widget ->
                    val pageIds = widget.pageIds
                    val shownId = WidgetStackPageMemory.viewedPage(onHome = false, pageIds) ?: widget.appWidgetId
                    if (isBuiltInPanelPage(shownId)) return@mapNotNull null
                    val info = WidgetPanelHost.lookupProviderInfo(manager, shownId) ?: return@mapNotNull null
                    if (info.profile != myProfile) return@mapNotNull null
                    async { WidgetPanelSnapshots.read(appContext, shownId, info.provider) }
                }.awaitAll()
            }
        }
    }

    fun setLayoutLocked(context: Context, locked: Boolean) {
        _layoutLocked.value = locked
        val appContext = context.applicationContext
        persistScope.launch {
            WidgetsPanelPreferences(appContext).setLayoutLocked(locked)
        }
    }

    fun saveViewedStackPages(context: Context, value: String) {
        val appContext = context.applicationContext
        persistScope.launch {
            WidgetsPanelPreferences(appContext).setViewedStackPages(value)
        }
    }

    fun setWidgets(context: Context, next: List<PanelWidgetInfo>) {
        if (next == _allWidgets.value && isValidated) return
        mutationVersion.incrementAndGet()
        publishInMemory(next)
        enqueueWidgetsWrite(context.applicationContext, next)
    }

    private fun ensureLoadedSync(context: Context): List<PanelWidgetInfo> {
        if (isLoaded) return _allWidgets.value
        val appContext = context.applicationContext
        // Rare process-death ActivityResult arriving before initial load finishes.
        return WidgetsPanelPreferences(appContext).getWidgets().also {
            isLoaded = true
            publishInMemory(it)
        }
    }

    fun updateWidgets(
        context: Context,
        transform: (List<PanelWidgetInfo>) -> List<PanelWidgetInfo>,
    ): List<PanelWidgetInfo> {
        val appContext = context.applicationContext
        val current = ensureLoadedSync(appContext)
        val next = transform(current)
        if (next == current) return current
        mutationVersion.incrementAndGet()
        publishInMemory(next)
        enqueueWidgetsWrite(appContext, next)
        return next
    }

    fun addPanelWidget(
        context: Context,
        appWidgetId: Int,
        provider: ComponentName,
        columnSpan: Int,
        rowSpan: Int,
        targetPage: Int,
        pageRows: Int,
    ): List<PanelWidgetInfo> =
        updateWidgets(context) { current ->
            val added =
                current +
                    PanelWidgetInfo(
                        appWidgetId = appWidgetId,
                        providerPackage = provider.packageName,
                        providerClassName = provider.className,
                        columnSpan = columnSpan,
                        rowSpan = rowSpan,
                    )
            added.withNewPanelWidgetPlaced(appWidgetId, targetPage, pageRows)
        }

    fun addQuickNote(
        context: Context,
        targetPage: Int,
        pageRows: Int,
    ): List<PanelWidgetInfo> =
        updateWidgets(context) { current ->
            if (current.containsQuickNote()) {
                current
            } else {
                (current + newQuickNotePanelWidget())
                    .withNewPanelWidgetPlaced(QUICK_NOTE_PANEL_WIDGET_ID, targetPage, pageRows)
            }
        }

    fun addQuickNoteToStack(
        context: Context,
        ownerId: Int,
    ): List<PanelWidgetInfo> =
        updateWidgets(context) { current ->
            if (current.containsQuickNote()) {
                current
            } else {
                val page = StackedPanelWidget(QUICK_NOTE_PANEL_WIDGET_ID, QUICK_NOTE_PROVIDER, QUICK_NOTE_PROVIDER)
                current.map { widget ->
                    if (widget.isOwner(ownerId, onHome = false)) widget.copy(stack = widget.stack + page) else widget
                }
            }
        }

    fun addHomeWidget(
        context: Context,
        appWidgetId: Int,
        provider: ComponentName,
        columnSpan: Int,
        rowSpan: Int,
    ): List<PanelWidgetInfo> =
        updateWidgets(context) { current ->
            val widget =
                PanelWidgetInfo(
                    appWidgetId = appWidgetId,
                    providerPackage = provider.packageName,
                    providerClassName = provider.className,
                    columnSpan = columnSpan,
                    rowSpan = rowSpan,
                    isInPanel = false,
                )
            current + widget.copy(home = defaultHomePlacement(widget, current))
        }

    fun hasOwner(
        context: Context,
        ownerId: Int,
        onHome: Boolean,
    ): Boolean = ensureLoadedSync(context).any { it.isOwner(ownerId, onHome = onHome) }

    fun addToStack(
        context: Context,
        ownerId: Int,
        appWidgetId: Int,
        provider: ComponentName,
        onHome: Boolean,
    ): List<PanelWidgetInfo> =
        updateWidgets(context) { current ->
            val page = StackedPanelWidget(appWidgetId, provider.packageName, provider.className)
            current.map { widget ->
                if (widget.isOwner(ownerId, onHome)) widget.copy(stack = widget.stack + page) else widget
            }
        }

    fun reorderStack(
        context: Context,
        ownerId: Int,
        orderedIds: List<Int>,
        onHome: Boolean,
    ): List<PanelWidgetInfo> =
        updateWidgets(context) { current ->
            current.withStackOrder(ownerId, orderedIds, onHome)
        }

    fun removeStackPage(
        context: Context,
        ownerId: Int,
        pageId: Int,
        onHome: Boolean,
    ): List<PanelWidgetInfo> =
        updateWidgets(context) { current ->
            current.withoutStackPage(ownerId, pageId, onHome)
        }

    fun updateHomePlacements(
        context: Context,
        placements: Map<Int, HomeWidgetPlacement?>,
    ) {
        if (placements.isEmpty()) return
        val appContext = context.applicationContext
        val previous = _allWidgets.value
        val updated =
            previous.map { widget ->
                if (widget.isOnHome && widget.appWidgetId in placements) {
                    widget.copy(home = placements[widget.appWidgetId])
                } else {
                    widget
                }
            }
        val (removed, next) = updated.partition { !it.isInPanel && it.home == null }
        val orphanedIds =
            removed.flatMap { it.pageIds }.filterNot { isBuiltInPanelPage(it) || next.referencesWidgetId(it) }
        mutationVersion.incrementAndGet()
        publishInMemory(next)
        enqueueWidgetsWrite(appContext, next)
        if (orphanedIds.isNotEmpty()) {
            persistScope.launch {
                val host = AppWidgetHost(appContext, QUICK_SEARCH_WIDGET_HOST_ID)
                orphanedIds.forEach { id ->
                    runCatching { host.deleteAppWidgetId(id) }
                    WidgetPanelSnapshots.remove(appContext, id)
                }
            }
        }
    }

    fun moveHomeWidgetToPanel(
        context: Context,
        ownerId: Int,
    ) {
        updateWidgets(context) { current -> current.withHomeWidgetMovedToPanel(ownerId) }
    }

    /** Publishes an externally updated list (keeps [HomePinnedWidgetsStore.publish] compatible). */
    fun publish(widgets: List<PanelWidgetInfo>) {
        mutationVersion.incrementAndGet()
        publishInMemory(widgets)
    }

    private fun publishInMemory(widgets: List<PanelWidgetInfo>) {
        _allWidgets.value = widgets
        _homeWidgets.value = widgets.homePinned()
    }

    private fun enqueueWidgetsWrite(appContext: Context, next: List<PanelWidgetInfo>) {
        pendingWidgetsWrite.set(next)
        persistScope.launch {
            val latest = pendingWidgetsWrite.getAndSet(null) ?: return@launch
            WidgetsPanelPreferences(appContext).setWidgets(latest)
        }
    }

    private fun List<PanelWidgetInfo>.homePinned(): List<PanelWidgetInfo> =
        filter { widget -> widget.isOnHome && widget.pageIds.any { !isQuickNotePage(it) } }
}
