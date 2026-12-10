package com.tk.quicksearch.widgetsPanel

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * The page last viewed in each widget stack, so a stack stays on it when it is composed again
 * (panel reopened, Home re-entered, another surface, a restart). A widget id is on at most one
 * stack per surface, so each surface keeps the set of page ids last viewed, one per stack; that
 * survives the stack's first page (its owner id) changing on reorder. Loaded with the widget list
 * by [WidgetsPanelPreferences.getWidgets], off the main thread, before any stack is shown.
 */
internal object WidgetStackPageMemory {
    private val viewed = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var loaded = false

    private fun entry(onHome: Boolean, pageId: Int): String = (if (onHome) "h" else "p") + pageId

    /**
     * Called with the stored value while [widgets] are read; drops pages no stack shows anymore.
     * Returns the value to store when that changed it.
     */
    fun loadIfNeeded(
        stored: () -> String?,
        widgets: List<PanelWidgetInfo>,
    ): String? {
        if (loaded) return null
        synchronized(this) {
            if (loaded) return null
            val entries = stored()?.split(SEPARATOR)?.filter { it.isNotBlank() }.orEmpty()
            val shown =
                widgets
                    .filter { it.pageIds.size > 1 }
                    .flatMap { widget -> widget.pageIds.map { entry(widget.isOnHome, it) } }
                    .toSet()
            val kept = entries.filter { it in shown }
            viewed.addAll(kept)
            loaded = true
            return if (kept.size != entries.size) kept.joinToString(SEPARATOR) else null
        }
    }

    fun invalidate() {
        synchronized(this) {
            viewed.clear()
            loaded = false
        }
    }

    /** The page of [pageIds] last viewed, if any. */
    fun viewedPage(onHome: Boolean, pageIds: List<Int>): Int? = pageIds.firstOrNull { entry(onHome, it) in viewed }

    fun setViewedPage(
        context: Context,
        onHome: Boolean,
        pageIds: List<Int>,
        pageId: Int,
    ) {
        if (viewedPage(onHome, pageIds) == pageId) return
        pageIds.forEach { viewed.remove(entry(onHome, it)) }
        viewed.add(entry(onHome, pageId))
        WidgetsPanelStore.saveViewedStackPages(context, viewed.joinToString(SEPARATOR))
    }

    private const val SEPARATOR = ","
}
