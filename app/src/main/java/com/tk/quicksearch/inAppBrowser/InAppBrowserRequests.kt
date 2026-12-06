package com.tk.quicksearch.inAppBrowser

import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Opens web pages in the In-App Browser drawer ([InAppBrowserHost]). Both the main and overlay
 * activities host the drawer; a page opens on the one that is resumed, and stays bound to it so
 * leaving the app briefly doesn't reload the page. With no host on screen (shortcut trampolines,
 * widgets) [open] returns false and the caller falls back to a Custom Tab.
 */
object InAppBrowserRequests {
    class Host internal constructor()

    data class Request(
        val host: Host,
        val url: String,
        val id: Long,
    )

    // Touched on the main thread only.
    private val resumedHosts = ArrayList<Host>()
    private var nextId = 0L

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request.asStateFlow()

    /** Shows [url] in the drawer of the resumed screen. Returns false when none can show it. */
    fun open(url: String): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        val host = resumedHosts.lastOrNull() ?: return false
        _request.value = Request(host = host, url = url, id = nextId++)
        return true
    }

    fun close(request: Request) {
        _request.compareAndSet(request, null)
    }

    internal fun onHostResumed(host: Host) {
        resumedHosts.remove(host)
        resumedHosts.add(host)
    }

    internal fun onHostPaused(host: Host) {
        resumedHosts.remove(host)
    }

    internal fun onHostDisposed(host: Host) {
        resumedHosts.remove(host)
        _request.value?.takeIf { it.host === host }?.let(::close)
    }
}
