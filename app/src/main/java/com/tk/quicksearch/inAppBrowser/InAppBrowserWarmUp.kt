package com.tk.quicksearch.inAppBrowser

import android.content.Context
import android.os.CancellationSignal
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.webkit.PrefetchException
import androidx.webkit.ProcessGlobalConfig
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.localNetwork.LocalNetworkAccess
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Gets the In-App Browser's page on screen sooner without touching the drawer's slide-up:
 * - [warmUpIfUsed] starts WebView (loading Chromium) in the background once the app is idle, but
 *   only for people who have opened the In-App Browser before, so others pay nothing.
 * - [onDrawerOpening] runs as the drawer starts to slide up. It starts WebView in the background if
 *   that hasn't happened yet, and once WebView is up it fetches the page (or at least connects to
 *   its site) and starts a renderer process, so the page is mostly ready when the WebView is built.
 *
 * The WebView itself is still built after the drawer settles (see `InAppBrowserDrawer`).
 */
@OptIn(
    markerClass = [
        WebViewCompat.ExperimentalAsyncStartUp::class,
        Profile.ExperimentalUrlPrefetch::class,
        Profile.ExperimentalPreconnect::class,
        Profile.ExperimentalWarmUpRendererProcess::class,
    ],
)
internal object InAppBrowserWarmUp {
    private const val TAG = "InAppBrowserWarmUp"

    private val backgroundExecutor: Executor = Executors.newSingleThreadExecutor()
    private val mainExecutor = Executor { command -> android.os.Handler(Looper.getMainLooper()).post(command) }

    // Touched on the main thread only.
    private var startUpRequested = false
    private var startedUp = false
    private var pendingPrefetch: CancellationSignal? = null

    /** Starts WebView in the background if this install has used the drawer before and still opens pages in it. */
    fun warmUpIfUsed(context: Context) {
        if (startUpRequested) return
        val appContext = context.applicationContext
        backgroundExecutor.execute {
            // WebView keeps its data here once it has been used; the In-App Browser is its only user.
            val used = File(appContext.dataDir, "app_webview").exists()
            val fullScreen =
                UserAppPreferences(appContext).isBooleanSettingEnabled(BooleanSettings.IN_APP_BROWSER_FULL_SCREEN.setting)
            if (used && !fullScreen) mainExecutor.execute { startUp(appContext) }
        }
    }

    /** Called on the main thread as the drawer for [url] starts to slide up. */
    fun onDrawerOpening(
        context: Context,
        url: String,
        desktopMode: Boolean,
    ) {
        val appContext = context.applicationContext
        if (!startedUp) {
            // The first page in this process: get Chromium loading while the drawer slides up.
            startUp(appContext)
            return
        }
        try {
            val profile = ProfileStore.getInstance().getOrCreateProfile(Profile.DEFAULT_PROFILE_NAME)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WARM_UP_RENDERER_PROCESS)) {
                profile.warmUpRendererProcess()
            }
            if (!url.startsWith("https://") || LocalNetworkAccess.isNeededFor(appContext, url)) return
            // A prefetched page only serves a load with the same user agent, so desktop mode connects only.
            if (!desktopMode && WebViewFeature.isFeatureSupported(WebViewFeature.PROFILE_URL_PREFETCH)) {
                pendingPrefetch?.cancel()
                val cancel = CancellationSignal().also { pendingPrefetch = it }
                // Its replacement, PrefetchCache, is still restricted to AndroidX libraries in webkit 1.18.0.
                @Suppress("DEPRECATION")
                profile.prefetchUrlAsync(
                    url,
                    cancel,
                    mainExecutor,
                    object : WebViewOutcomeReceiver<Void?, PrefetchException> {
                        override fun onResult(result: Void?) = Unit

                        override fun onError(error: PrefetchException) {
                            Log.d(TAG, "Prefetch failed: ${error.message}")
                        }
                    },
                )
            } else if (WebViewFeature.isFeatureSupported(WebViewFeature.PRECONNECT)) {
                profile.preconnect(url)
            }
        } catch (e: Exception) {
            // Speeding up the load is optional; the drawer loads the page normally either way.
            Log.w(TAG, "Couldn't prepare the page", e)
        }
    }

    private fun startUp(appContext: Context) {
        if (startUpRequested) return
        startUpRequested = true
        backgroundExecutor.execute {
            applyStartUpConfig(appContext)
            try {
                val config =
                    WebViewStartUpConfig
                        .Builder(backgroundExecutor)
                        .setShouldRunUiThreadStartUpTasks(true)
                        .build()
                WebViewCompat.startUpWebView(
                    appContext,
                    config,
                    object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                        override fun onResult(result: WebViewStartUpResult) {
                            // Older WebViews only load Chromium in the background and leave the rest
                            // to the first WebView; touching profiles then would block the main thread.
                            if (result.totalTimeInUiThreadMillis == null) return
                            mainExecutor.execute { startedUp = true }
                        }

                        override fun onError(error: WebViewStartupException) {
                            Log.w(TAG, "WebView start-up failed", error)
                        }
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "WebView start-up failed", e)
            }
        }
    }

    /** Splits WebView's main-thread start-up into short tasks so it can't hold up a frame. */
    private fun applyStartUpConfig(appContext: Context) {
        try {
            if (!WebViewFeature.isStartupFeatureSupported(
                    appContext,
                    WebViewFeature.STARTUP_FEATURE_SET_UI_THREAD_STARTUP_MODE_V2,
                )
            ) {
                return
            }
            ProcessGlobalConfig.apply(
                ProcessGlobalConfig().setUiThreadStartupModeV2(
                    appContext,
                    ProcessGlobalConfig.UI_THREAD_STARTUP_MODE_ASYNC,
                ),
            )
        } catch (e: Exception) {
            // Thrown once WebView is already loaded in this process; start-up then runs as usual.
            Log.d(TAG, "Start-up mode not applied: ${e.message}")
        }
    }
}
