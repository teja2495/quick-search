package com.tk.quicksearch.searchEngines

import android.content.Context
import com.tk.quicksearch.search.core.CustomSearchEngine
import java.util.Locale

private val TEMPLATE_SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://")

/** Whether a custom engine's template opens a web page. A template without a scheme is one. */
internal fun isWebSearchTemplate(urlTemplate: String): Boolean {
    val scheme = TEMPLATE_SCHEME.find(urlTemplate.trim())?.groupValues?.get(1)?.lowercase(Locale.ROOT)
    return scheme == null || scheme == "http" || scheme == "https"
}

/**
 * The browser a custom engine really opens in; null is "Default Browser". Falls back to the In-App
 * Browser when the picked browser is uninstalled or the device has no default browser, so a web link
 * never ends up in an app. App links (`someapp://`) keep their selection.
 */
internal fun resolveCustomEngineBrowser(
    urlTemplate: String,
    browserPackage: String?,
    hasDefaultBrowser: () -> Boolean,
    isInstalled: (String) -> Boolean,
): String? {
    val selected = browserPackage?.ifBlank { null }
    if (selected == IN_APP_BROWSER_PACKAGE || !isWebSearchTemplate(urlTemplate)) return selected
    val available = if (selected == null) hasDefaultBrowser() else isInstalled(selected)
    return if (available) selected else IN_APP_BROWSER_PACKAGE
}

fun resolveCustomEngineBrowser(
    context: Context,
    urlTemplate: String,
    browserPackage: String?,
): String? =
    resolveCustomEngineBrowser(
        urlTemplate = urlTemplate,
        browserPackage = browserPackage,
        hasDefaultBrowser = { hasDefaultBrowser(context) },
        isInstalled = { packageName ->
            runCatching { context.packageManager.getApplicationInfo(packageName, 0).enabled }.getOrDefault(false)
        },
    )

/** "android" is the system chooser: no default browser is set. */
private fun hasDefaultBrowser(context: Context): Boolean =
    resolveDefaultBrowserPackage(context).let { it != null && it != "android" }

/** How a custom engine opens: in a browser (null is "Default Browser"), or not at all. */
internal sealed interface CustomEngineOpen {
    data class InBrowser(val browser: String?) : CustomEngineOpen

    data object Nothing : CustomEngineOpen
}

/**
 * What a long press on a custom engine does: opens the default browser when a tap opens the In-App
 * Browser, and the In-App Browser when a tap opens any other. Does nothing when that would repeat the
 * tap (app links, no default browser), or when the In-App Browser only replaced a browser that is gone.
 */
internal fun customEngineLongPress(
    engine: CustomSearchEngine,
    resolvedBrowser: String?,
    hasDefaultBrowser: () -> Boolean,
): CustomEngineOpen {
    val wasReset = engine.browserReset || resolvedBrowser != engine.browserPackage?.ifBlank { null }
    return when {
        wasReset || !isWebSearchTemplate(engine.urlTemplate) -> CustomEngineOpen.Nothing
        resolvedBrowser != IN_APP_BROWSER_PACKAGE -> CustomEngineOpen.InBrowser(IN_APP_BROWSER_PACKAGE)
        hasDefaultBrowser() -> CustomEngineOpen.InBrowser(null)
        else -> CustomEngineOpen.Nothing
    }
}

/** How a tap, or a long press when [longPress], opens [engine]. */
internal fun customEngineOpen(
    context: Context,
    engine: CustomSearchEngine,
    longPress: Boolean,
): CustomEngineOpen {
    val tapBrowser = resolveCustomEngineBrowser(context, engine.urlTemplate, engine.browserPackage)
    return if (longPress) {
        customEngineLongPress(engine, tapBrowser) { hasDefaultBrowser(context) }
    } else {
        CustomEngineOpen.InBrowser(tapBrowser)
    }
}
