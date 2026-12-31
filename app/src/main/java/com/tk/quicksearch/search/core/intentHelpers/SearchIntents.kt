package com.tk.quicksearch.search.core.intentHelpers

import android.app.Application
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import com.tk.quicksearch.R
import com.tk.quicksearch.inAppBrowser.InAppBrowserRequests
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.preferences.BasePreferences
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.searchEngines.IN_APP_BROWSER_PACKAGE
import com.tk.quicksearch.searchEngines.buildCustomSearchUrl
import com.tk.quicksearch.searchEngines.buildSearchUrl
import com.tk.quicksearch.searchEngines.getDisplayNameResId
import com.tk.quicksearch.searchEngines.resolveCustomEngineBrowser
import com.tk.quicksearch.searchEngines.resolveDefaultBrowserPackage
import com.tk.quicksearch.shared.localNetwork.LocalNetworkAccess
import java.util.Locale

/** Search and URL opening intents. */
internal object SearchIntents {
    /**
     * Opens a search with [searchEngine]: in the engine's app when "Use the engine's app" allows it and
     * the app is installed, otherwise in the selected browser (In-App or default). Install-only engines
     * (Spotify, Waze, …) and [SearchEngine.alwaysOpensApp] engines use their app either way.
     */
    fun openSearchUrl(
        context: Application,
        query: String,
        searchEngine: SearchEngine,
        amazonDomain: String? = null,
        onShowToast: ((Int, String?) -> Unit)? = null,
    ) {
        val allowApp = allowsApp(context, searchEngine)
        val nativeLaunch = searchEngine.nativeLaunch
        if (allowApp && nativeLaunch != null && isEngineAppInstalled(context, searchEngine)) {
            nativeLaunch(context, query)
            return
        }

        val searchUrl = buildSearchUrl(query, searchEngine, amazonDomain)

        if (isWebUrl(searchUrl)) {
            if (allowApp && tryOpenInEngineApp(context, query, searchEngine, searchUrl)) return
            openInSelectedBrowser(context, searchUrl, onShowToast, searchEngine.usesCustomTabs)
            return
        }

        val intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        if (!IntentUtils.canResolveIntent(context, intent) || !tryStartIntent(context, intent)) {
            onShowToast?.invoke(
                R.string.common_error_unable_to_open,
                context.getString(searchEngine.getDisplayNameResId()),
            )
        }
    }

    /** Whether the engine can open both in an app and in a browser, so a long press differs from a tap. */
    fun hasAlternateSearchUrl(
        context: Application,
        query: String,
        searchEngine: SearchEngine,
        amazonDomain: String? = null,
    ): Boolean {
        val searchUrl = buildSearchUrl(query, searchEngine, amazonDomain)
        if (!isWebUrl(searchUrl)) return false
        return (searchEngine.nativeLaunch != null && isEngineAppInstalled(context, searchEngine)) ||
            hasEngineAppForUrl(context, query, searchEngine, searchUrl)
    }

    /**
     * Long press on a search engine: the opposite of [openSearchUrl]. A tap that opens the engine's app
     * opens the selected browser instead, and a tap that opens a browser opens the engine's app instead.
     * Callers check [hasAlternateSearchUrl] first; with no app to open there is nothing to do.
     */
    fun openSearchUrlAlternate(
        context: Application,
        query: String,
        searchEngine: SearchEngine,
        amazonDomain: String? = null,
        onShowToast: ((Int, String?) -> Unit)? = null,
    ) {
        val searchUrl = buildSearchUrl(query, searchEngine, amazonDomain)
        if (!isWebUrl(searchUrl)) return
        val nativeLaunch = searchEngine.nativeLaunch?.takeIf { isEngineAppInstalled(context, searchEngine) }
        val tapOpensApp =
            allowsApp(context, searchEngine) &&
                (nativeLaunch != null || hasEngineAppForUrl(context, query, searchEngine, searchUrl))
        if (tapOpensApp) {
            openInSelectedBrowser(context, searchUrl, onShowToast, searchEngine.usesCustomTabs)
            return
        }
        if (nativeLaunch != null) {
            nativeLaunch(context, query)
            return
        }
        tryOpenInEngineApp(context, query, searchEngine, searchUrl)
    }

    /**
     * The app [openSearchUrl] (or [openSearchUrlAlternate] when [alternate]) will open, without opening
     * it. Null for the In-App Browser and when it can't be told, such as when Android would ask.
     */
    fun openedPackage(
        context: Application,
        query: String,
        searchEngine: SearchEngine,
        amazonDomain: String? = null,
        alternate: Boolean = false,
    ): String? {
        val searchUrl = buildSearchUrl(query, searchEngine, amazonDomain)
        val installedApp = searchEngine.appPackages.firstOrNull { isAppInstalled(context, it) }
        if (!isWebUrl(searchUrl)) return installedApp
        val engineApp =
            installedApp?.takeIf { searchEngine.nativeLaunch != null }
                ?: linkedAppPackage(context, searchUrl)
                ?: engineAppIntent(context, query, searchEngine, searchUrl)?.`package`
        val tapOpensApp = engineApp != null && allowsApp(context, searchEngine)
        return when {
            tapOpensApp != alternate -> engineApp
            prefersInAppBrowser(context) -> null
            else -> resolveDefaultBrowserPackage(context)?.takeUnless { it == "android" }
        }
    }

    /** The non-browser app Android opens [url] in without asking. */
    private fun linkedAppPackage(
        context: Application,
        url: String,
    ): String? {
        fun handler(link: String) =
            runCatching {
                context.packageManager.resolveActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE),
                    PackageManager.MATCH_DEFAULT_ONLY,
                )?.activityInfo?.packageName
            }.getOrNull()
        return handler(url)?.takeUnless { it == "android" || it == handler("https://example.com") }
    }

    fun openBrowserSearch(
        context: Application,
        query: String,
        browserPackageName: String,
        onShowToast: ((Int, String?) -> Unit)? = null,
    ) {
        if (browserPackageName == IN_APP_BROWSER_PACKAGE) {
            val trimmedQuery = query.trim()
            if (trimmedQuery.isBlank()) {
                openUrlInCustomTabsOrFallback(context, "https://www.google.com", onShowToast)
                return
            }
            val searchUrl = buildSearchUrl(trimmedQuery, SearchEngine.GOOGLE)
            openUrlInCustomTabsOrFallback(context, searchUrl, onShowToast)
            return
        }

        val browserLabel = resolveAppLabel(context, browserPackageName)
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(browserPackageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(launchIntent)
                    return
                } catch (_: ActivityNotFoundException) {
                } catch (_: SecurityException) {
                }
            }
            onShowToast?.invoke(R.string.common_error_unable_to_open, browserLabel)
            return
        }

        val intent =
            Intent(Intent.ACTION_WEB_SEARCH).apply {
                setPackage(browserPackageName)
                putExtra(SearchManager.QUERY, trimmedQuery)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        BrowserWebSearchTarget.pinSearchActivity(context, intent)

        try {
            if (IntentUtils.canResolveIntent(context, intent)) {
                context.startActivity(intent)
                return
            }
            if (tryOpenGoogleSearchInBrowser(context, trimmedQuery, browserPackageName)) return
        } catch (_: ActivityNotFoundException) {
            if (tryOpenGoogleSearchInBrowser(context, trimmedQuery, browserPackageName)) return
        } catch (_: SecurityException) {
            if (tryOpenGoogleSearchInBrowser(context, trimmedQuery, browserPackageName)) return
        }

        // Final fallback: open Google search in default browser
        openSearchUrl(context, trimmedQuery, SearchEngine.GOOGLE, onShowToast = onShowToast)
    }

    fun openBrowserUrl(
        context: Application,
        url: String,
        browserPackageName: String,
        onShowToast: ((Int, String?) -> Unit)? = null,
    ) {
        if (browserPackageName == IN_APP_BROWSER_PACKAGE) {
            val normalizedUrl = normalizeToBrowsableUrl(url)
            if (normalizedUrl == null) {
                onShowToast?.invoke(
                    R.string.common_error_unable_to_open,
                    context.getString(R.string.browser_in_app_name),
                )
                return
            }
            openUrlInCustomTabsOrFallback(context, normalizedUrl, onShowToast)
            return
        }

        val browserLabel = resolveAppLabel(context, browserPackageName)
        val normalizedUrl = normalizeToBrowsableUrl(url)
        if (normalizedUrl == null) {
            onShowToast?.invoke(R.string.common_error_unable_to_open, browserLabel)
            return
        }

        val browserIntent =
            Intent(Intent.ACTION_VIEW, Uri.parse(normalizedUrl)).apply {
                setPackage(browserPackageName)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        if (tryStartIntent(context, browserIntent)) return

        val fallbackIntent =
            Intent(Intent.ACTION_VIEW, Uri.parse(normalizedUrl)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        if (tryStartIntent(context, fallbackIntent)) return

        onShowToast?.invoke(R.string.common_error_unable_to_open, browserLabel ?: inferDisplayLabelFromUrl(normalizedUrl))
    }

    /**
     * Opens a custom search engine in the browser picked for that engine; a null [browserPackage] is
     * "Default Browser". A browser that is gone is replaced by the In-App Browser.
     * The global "Open results in" settings apply only to built-in engines.
     */
    fun openCustomSearchUrl(
        context: Application,
        query: String,
        urlTemplate: String,
        browserPackage: String? = null,
        onShowToast: ((Int, String?) -> Unit)? = null,
    ) {
        val rawUrl = buildCustomSearchUrl(query, urlTemplate)
        val browser = resolveCustomEngineBrowser(context, urlTemplate, browserPackage)
        if (browser != null) {
            openBrowserUrl(context, rawUrl, browser, onShowToast)
            return
        }
        val url = normalizeToBrowsableUrl(rawUrl) ?: rawUrl
        if (isWebUrl(url)) {
            openInDefaultBrowser(context, url, onShowToast)
            return
        }
        val intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        if (tryStartIntent(context, intent)) return

        onShowToast?.invoke(R.string.common_error_unable_to_open, inferDisplayLabelFromUrl(url))
    }

    private fun normalizeToBrowsableUrl(url: String): String? {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isBlank()) return null

        return when {
            trimmedUrl.contains("://") -> trimmedUrl
            trimmedUrl.matches(Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$")) -> "https://$trimmedUrl"
            else -> "https://www.google.com/search?q=${Uri.encode(trimmedUrl)}"
        }
    }

    /** "Use the engine's app": When installed (default) or Never. */
    private fun useApps(context: Application): Boolean =
        readBooleanSetting(context, BooleanSettings.SEARCH_RESULTS_USE_APP)

    private fun allowsApp(
        context: Application,
        searchEngine: SearchEngine,
    ): Boolean = searchEngine.installOnly || searchEngine.alwaysOpensApp || useApps(context)

    /** "Browser": In-App (default) or the default browser. */
    private fun prefersInAppBrowser(context: Application): Boolean =
        readBooleanSetting(context, BooleanSettings.SEARCH_RESULTS_IN_APP_BROWSER)

    private fun isEngineAppInstalled(
        context: Application,
        searchEngine: SearchEngine,
    ): Boolean = searchEngine.appPackages.any { isAppInstalled(context, it) }

    /**
     * Opens [url] in the browser picked under "Browser". [skipBrowserDrawer] makes the In-App choice
     * open Chrome Custom Tabs directly instead of the on-screen browser drawer.
     */
    fun openInSelectedBrowser(
        context: Application,
        url: String,
        onShowToast: ((Int, String?) -> Unit)?,
        skipBrowserDrawer: Boolean = false,
    ) {
        if (prefersInAppBrowser(context)) {
            openUrlInCustomTabsOrFallback(context, url, onShowToast, skipBrowserDrawer)
            return
        }
        openInDefaultBrowser(context, url, onShowToast)
    }

    /**
     * Opens [url] in the device's default browser, targeted directly so a link an app claims
     * (YouTube, Reddit) still opens in the browser.
     */
    private fun openInDefaultBrowser(
        context: Application,
        url: String,
        onShowToast: ((Int, String?) -> Unit)?,
    ) {
        // "android" is the system chooser: no default browser is set.
        val browserPackage = resolveDefaultBrowserPackage(context)?.takeUnless { it == "android" }
        if (browserPackage != null) {
            val browserIntent =
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(browserPackage)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            if (tryStartIntent(context, browserIntent)) return
        }
        val fallback =
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        if (tryStartIntent(context, fallback)) return
        onShowToast?.invoke(R.string.common_error_unable_to_open, inferDisplayLabelFromUrl(url))
    }

    private fun readBooleanSetting(
        context: Application,
        definition: BooleanSettings,
    ): Boolean {
        val setting = definition.setting
        return context
            .getSharedPreferences(BasePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(setting.preferenceKey, setting.defaultValue)
    }

    private fun isWebUrl(url: String): Boolean {
        val scheme = Uri.parse(url).scheme?.lowercase(Locale.ROOT)
        return scheme == "http" || scheme == "https"
    }

    private fun isAppInstalled(
        context: Application,
        packageName: String,
    ): Boolean = context.packageManager.getLaunchIntentForPackage(packageName) != null

    /** Whether [tryOpenInEngineApp] has an app to open, without opening it. */
    private fun hasEngineAppForUrl(
        context: Application,
        query: String,
        searchEngine: SearchEngine,
        url: String,
    ): Boolean = hasNativeAppForUrl(context, url) || engineAppIntent(context, query, searchEngine, url) != null

    /** Opens [url] in the app Android picks for the link, otherwise in the engine's own app. */
    private fun tryOpenInEngineApp(
        context: Application,
        query: String,
        searchEngine: SearchEngine,
        url: String,
    ): Boolean =
        tryOpenInNativeApp(context, url) ||
            engineAppIntent(context, query, searchEngine, url)?.let { tryStartIntent(context, it) } == true

    /**
     * Targets the engine's installed app directly, for when Android hasn't approved it for its links.
     * With no query, an app that doesn't handle the engine's home page is simply launched.
     */
    private fun engineAppIntent(
        context: Application,
        query: String,
        searchEngine: SearchEngine,
        url: String,
    ): Intent? =
        searchEngine.appPackages.firstNotNullOfOrNull { IntentUtils.createAppLinkIntent(context, url, it) }
            ?: searchEngine.appPackages
                .takeIf { query.isBlank() }
                ?.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Whether a non-browser app (an app deep link) handles [url], without opening it. */
    private fun hasNativeAppForUrl(
        context: Application,
        url: String,
    ): Boolean {
        val packageManager = context.packageManager
        return runCatching {
            val browserPackages =
                packageManager
                    .queryIntentActivities(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
                        0,
                    ).mapTo(HashSet()) { it.activityInfo.packageName }
            packageManager
                .queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE), 0)
                .any { it.activityInfo.packageName !in browserPackages }
        }.getOrDefault(false)
    }

    /**
     * Opens [url] only in a non-browser app that handles it (an app deep link).
     * Returns false when only browsers can handle it.
     */
    private fun tryOpenInNativeApp(
        context: Application,
        url: String,
    ): Boolean {
        val uri = Uri.parse(url)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent =
                Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
                }
            return tryStartIntent(context, intent)
        }

        val packageManager = context.packageManager
        val browserPackages =
            runCatching {
                packageManager
                    .queryIntentActivities(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
                        0,
                    ).mapTo(HashSet()) { it.activityInfo.packageName }
            }.getOrDefault(emptySet())
        val nativePackages =
            runCatching {
                packageManager
                    .queryIntentActivities(
                        Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE),
                        0,
                    ).map { it.activityInfo.packageName }
                    .filter { it !in browserPackages }
                    .distinct()
            }.getOrDefault(emptyList())
        if (nativePackages.isEmpty()) return false

        val intent =
            Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (nativePackages.size == 1) setPackage(nativePackages.single())
            }
        return tryStartIntent(context, intent)
    }

    /** Opens [url] in a Custom Tab, for pages the in-app browser drawer can't load itself. */
    fun openInCustomTab(
        context: Application,
        url: String,
    ) = openUrlInCustomTabsOrFallback(context, url, onShowToast = null, skipBrowserDrawer = true)

    /** Opens [url] in the In-App Browser, as the drawer or a full-screen Custom Tab per the user's setting. */
    fun openInAppBrowser(
        context: Application,
        url: String,
    ) = openUrlInCustomTabsOrFallback(context, url, onShowToast = null)

    private fun openUrlInCustomTabsOrFallback(
        context: Application,
        url: String,
        onShowToast: ((Int, String?) -> Unit)?,
        skipBrowserDrawer: Boolean = false,
    ) {
        // Open in the browser drawer on the visible screen; Custom Tabs only when none is on screen or
        // the page is on the local network and the user denied access to it (the browser has its own), or
        // In-App Browser is set to Full Screen.
        val skipDrawer =
            skipBrowserDrawer ||
                readBooleanSetting(context, BooleanSettings.IN_APP_BROWSER_FULL_SCREEN) ||
                LocalNetworkAccess.isDeniedFor(context, url)
        if (!skipDrawer && InAppBrowserRequests.open(url)) return

        // Skipping the drawer, pin the tab to a Custom Tabs browser so an app that verified the link
        // (Reddit) can't take it over.
        val customTabsPackage =
            if (skipDrawer) runCatching { CustomTabsClient.getPackageName(context, null) }.getOrNull() else null
        try {
            val customTabsIntent = CustomTabsIntent.Builder().build().apply {
                customTabsPackage?.let { intent.setPackage(it) }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            customTabsIntent.launchUrl(context, Uri.parse(url))
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }

        val fallback =
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        if (tryStartIntent(context, fallback)) return

        onShowToast?.invoke(
            R.string.common_error_unable_to_open,
            context.getString(R.string.browser_in_app_name),
        )
    }

    private fun tryStartIntent(
        context: Application,
        intent: Intent,
    ): Boolean =
        try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }

    private fun resolveAppLabel(
        context: Application,
        packageName: String,
    ): String? =
        runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() }
        }.getOrNull()

    private fun inferDisplayLabelFromUrl(url: String): String {
        val parsed = Uri.parse(url)
        val host = parsed.host?.takeIf { it.isNotBlank() }
        if (host != null) {
            return host.removePrefix("www.")
        }
        val scheme = parsed.scheme?.takeIf { it.isNotBlank() } ?: return url
        return scheme.replaceFirstChar { first ->
            if (first.isLowerCase()) first.titlecase(Locale.getDefault()) else first.toString()
        }
    }

    private fun tryOpenGoogleSearchInBrowser(
        context: Application,
        query: String,
        browserPackageName: String,
    ): Boolean {
        val googleSearchUrl = buildSearchUrl(query, SearchEngine.GOOGLE)
        val googleIntent =
            Intent(Intent.ACTION_VIEW, Uri.parse(googleSearchUrl)).apply {
                setPackage(browserPackageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        if (!IntentUtils.canResolveIntent(context, googleIntent)) return false
        return try {
            context.startActivity(googleIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
