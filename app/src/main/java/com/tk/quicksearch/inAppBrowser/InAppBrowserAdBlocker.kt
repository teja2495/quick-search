package com.tk.quicksearch.inAppBrowser

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.tk.quicksearch.search.data.preferences.InAppBrowserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Blocks requests to known ad and tracker domains in the In-App Browser, except on sites where
 * the user turned it off. The domain list ships with the app (a few KB), so it's loaded once per
 * process and kept; it's too small to be worth freeing with the drawer.
 */
internal object InAppBrowserAdBlocker {
    private const val DomainListAsset = "in_app_browser_ad_domains.txt"

    private val loadLock = Any()

    @Volatile
    private var blockedDomains: Set<String>? = null

    private val _allowedSites = MutableStateFlow<Set<String>?>(null)

    /** Sites where ads are allowed; null until [ensureLoaded] has run. */
    val allowedSites: StateFlow<Set<String>?> = _allowedSites.asStateFlow()

    /** Reads the domain list and the allowed sites. Blocks on disk, so never on the main thread. */
    fun ensureLoaded(context: Context) {
        if (blockedDomains != null && _allowedSites.value != null) return
        synchronized(loadLock) {
            if (blockedDomains == null) blockedDomains = readDomainList(context)
            if (_allowedSites.value == null) {
                _allowedSites.value = InAppBrowserPreferences(context).getAdAllowedSites()
            }
        }
    }

    /**
     * Whether a subresource request from a page on [pageHost] should be dropped. Called on
     * WebView's network thread for every request, so it does only set lookups.
     */
    fun shouldBlock(
        context: Context,
        requestHost: String,
        pageHost: String?,
    ): Boolean {
        ensureLoaded(context)
        val domains = blockedDomains ?: return false
        if (matchedDomain(requestHost, domains) == null) return false
        if (pageHost != null) {
            if (isAllowed(pageHost, _allowedSites.value.orEmpty())) return false
            // A page on an ad domain itself keeps its own requests.
            if (matchedDomain(pageHost, domains) != null) return false
        }
        return true
    }

    /** True when ads are blocked on [pageHost], or when it isn't known yet. */
    fun isBlockingOn(
        pageHost: String,
        allowedSites: Set<String>?,
    ): Boolean = !isAllowed(pageHost, allowedSites.orEmpty())

    /** Turns ads on or off for [pageHost]'s site and saves the choice. */
    suspend fun setAdsAllowed(
        context: Context,
        pageHost: String,
        allowed: Boolean,
    ) {
        val site = siteKey(pageHost)
        if (site.isEmpty()) return
        withContext(Dispatchers.IO) {
            ensureLoaded(context)
            val updated =
                _allowedSites.updateAndGet { current ->
                    val sites = current.orEmpty()
                    if (allowed) {
                        sites + site
                    } else {
                        // Remove every saved entry that covers this page, not only its exact site.
                        sites.filterNot { site == it || site.endsWith(".$it") || it.endsWith(".$site") }.toSet()
                    }
                }.orEmpty()
            InAppBrowserPreferences(context).setAdAllowedSites(updated)
        }
    }

    /** The empty reply WebView gets for a blocked request. */
    fun emptyResponse(): WebResourceResponse = WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    /** The host of [url] in lowercase, or null for non-web URLs. */
    fun hostOf(url: String?): String? =
        url
            ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }

    private fun isAllowed(
        pageHost: String,
        allowedSites: Set<String>,
    ): Boolean {
        if (allowedSites.isEmpty()) return false
        val site = siteKey(pageHost)
        return allowedSites.any { site == it || site.endsWith(".$it") }
    }

    private fun siteKey(host: String): String = host.lowercase(Locale.ROOT).removePrefix("www.")

    /** The listed domain that [host] is, or is a subdomain of, if any. */
    private fun matchedDomain(
        host: String,
        domains: Set<String>,
    ): String? {
        var candidate = host
        while (true) {
            if (candidate in domains) return candidate
            val dot = candidate.indexOf('.')
            // Stop before checking a bare top-level domain.
            if (dot < 0 || candidate.indexOf('.', dot + 1) < 0) return null
            candidate = candidate.substring(dot + 1)
        }
    }

    private fun readDomainList(context: Context): Set<String> =
        runCatching {
            context.assets.open(DomainListAsset).bufferedReader().useLines { lines ->
                lines
                    .map { it.trim().lowercase(Locale.ROOT) }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .toHashSet()
            }
        }.getOrDefault(emptySet())
}
