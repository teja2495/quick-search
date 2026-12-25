package com.tk.quicksearch.inAppBrowser

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.tk.quicksearch.shared.localNetwork.LocalNetworkAddresses
import kotlinx.coroutines.launch
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
internal fun createBrowserWebView(
    context: Context,
    url: String,
    sheetScrollDispatcher: NestedScrollDispatcher,
    desktopMode: Boolean,
    onProgress: (Int) -> Unit,
    onPageChanged: (url: String, canGoBack: Boolean) -> Unit,
    onPageVisible: () -> Unit,
    onLocalNetworkBlocked: (url: String) -> Unit,
    locationRequests: SiteLocationRequests?,
): WebView =
    WebView(context).apply {
        // AndroidView defaults to WRAP_CONTENT, and a wrap-content WebView reports 100vh as 0, so
        // pages sized to the screen (X's sign-in sheet, Grok's dialogs) collapse and draw nothing.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setOnTouchListener(
            PullDownToCloseTouchListener(
                dispatcher = sheetScrollDispatcher,
                touchSlop = ViewConfiguration.get(context).scaledTouchSlop,
                minFlickPullPx = MinFlickPullDp * context.resources.displayMetrics.density,
            ),
        )
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            if (desktopMode) userAgentString = desktopUserAgent(userAgentString)
        }
        val appContext = context.applicationContext
        webViewClient =
            object : WebViewClient() {
                // Host of the page in the main frame. Written on the main thread and on WebView's
                // network thread, read on the network thread.
                @Volatile
                private var pageHost: String? = InAppBrowserAdBlocker.hostOf(url)

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest,
                ): WebResourceResponse? {
                    val requestHost = request.url.host?.lowercase(Locale.ROOT) ?: return null
                    if (request.isForMainFrame) {
                        // Pages the user opens are never blocked; they set the site for the rest.
                        pageHost = requestHost
                        return null
                    }
                    return if (InAppBrowserAdBlocker.shouldBlock(appContext, requestHost, pageHost)) {
                        InAppBrowserAdBlocker.emptyResponse()
                    } else {
                        null
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    val target = request.url
                    if (target.isWebUrl()) return false
                    // Pages like Google Maps send themselves to their app with a script, without a
                    // tap. Like Chrome, stay on the page then; leaving needs the user's tap.
                    if (!request.hasGesture()) return true
                    // tel:, mailto:, market:, intent: and app links go to the app that handles them.
                    openNonWebLink(view, target)
                    return true
                }

                override fun onPageStarted(
                    view: WebView,
                    url: String,
                    favicon: Bitmap?,
                ) {
                    InAppBrowserAdBlocker.hostOf(url)?.let { pageHost = it }
                    onPageChanged(url, view.canGoBack())
                }

                // The new page is about to draw, so whatever covers the blank WebView can go.
                override fun onPageCommitVisible(
                    view: WebView,
                    url: String,
                ) {
                    onPageVisible()
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError,
                ) {
                    if (request.isForMainFrame) onPageVisible()
                    // A submitted form can't be replayed as a link, so leave its error on screen.
                    if (request.isForMainFrame &&
                        request.method.equals("GET", ignoreCase = true) &&
                        LocalNetworkAddresses.isBlockedError(error.description)
                    ) {
                        onLocalNetworkBlocked(request.url.toString())
                    }
                }

                override fun doUpdateVisitedHistory(
                    view: WebView,
                    url: String,
                    isReload: Boolean,
                ) {
                    onPageChanged(url, view.canGoBack())
                }
            }
        webChromeClient =
            object : WebChromeClient() {
                override fun onProgressChanged(
                    view: WebView,
                    newProgress: Int,
                ) {
                    onProgress(newProgress)
                    if (newProgress >= 100) onPageVisible()
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String,
                    callback: GeolocationPermissions.Callback,
                ) {
                    locationRequests?.onRequest(origin, callback)
                }

                override fun onGeolocationPermissionsHidePrompt() {
                    locationRequests?.onCanceled()
                }
            }
        // The drawer can't save files; let a browser handle downloads.
        setDownloadListener { downloadUrl, _, _, _, _ -> openExternally(context, downloadUrl) }
        locationRequests?.forgetSitesIfPermissionMissing(appContext)
        loadUrl(url)
    }

/**
 * How far the drawer must already have been pulled before a flick can close it. A quick swipe down
 * at the top of a page (often meant as a scroll) moves the drawer less than this and springs back.
 * Past it, a flick closes the drawer, and a slow pull closes it past the sheet's own 56dp threshold.
 */
private const val MinFlickPullDp = 24f

/**
 * Keeps the page's touches away from the drawer so the page scrolls, except for one gesture: a
 * pull down that starts while the page is at its top. That pull moves the drawer instead, through
 * the sheet's nested scrolling, so the drawer follows the finger and on release either closes or
 * springs back, exactly as when dragged by its handle.
 */
private class PullDownToCloseTouchListener(
    private val dispatcher: NestedScrollDispatcher,
    private val touchSlop: Int,
    private val minFlickPullPx: Float,
) : View.OnTouchListener {
    private var pullStartY = 0f
    private var downY = 0f
    private var lastY = 0f
    private var canPullSheet = false
    private var pullingSheet = false
    private var velocityTracker: VelocityTracker? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(
        view: View,
        event: MotionEvent,
    ): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Without this the drawer takes vertical drags and the page can't scroll. The
                // Compose interop layer resets it when the gesture ends.
                view.parent?.requestDisallowInterceptTouchEvent(true)
                downY = event.rawY
                lastY = event.rawY
                canPullSheet = !view.canScrollVertically(-1)
                pullingSheet = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addScreenMovement(event) }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // A second finger means zooming, never pulling the drawer.
                if (!pullingSheet) canPullSheet = false
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addScreenMovement(event)
                if (!pullingSheet && canPullSheet) {
                    val distance = event.rawY - downY
                    if (distance > touchSlop) {
                        pullingSheet = true
                        lastY = downY + touchSlop
                        pullStartY = lastY
                        // The page has seen the start of this gesture; end it there.
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        view.onTouchEvent(cancel)
                        cancel.recycle()
                    } else if (distance < -touchSlop) {
                        canPullSheet = false
                    }
                }
                if (pullingSheet) {
                    val delta = Offset(0f, event.rawY - lastY)
                    lastY = event.rawY
                    val consumed = dispatcher.dispatchPreScroll(delta, NestedScrollSource.UserInput)
                    dispatcher.dispatchPostScroll(Offset.Zero, delta - consumed, NestedScrollSource.UserInput)
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tracker = velocityTracker
                velocityTracker = null
                if (pullingSheet) {
                    pullingSheet = false
                    val pulled = event.rawY - pullStartY
                    val velocityY =
                        if (event.actionMasked == MotionEvent.ACTION_UP && tracker != null && pulled >= minFlickPullPx) {
                            tracker.addScreenMovement(event)
                            tracker.computeCurrentVelocity(1000)
                            tracker.yVelocity
                        } else {
                            0f
                        }
                    tracker?.recycle()
                    val velocity = Velocity(0f, velocityY)
                    dispatcher.coroutineScope.launch {
                        val consumed = dispatcher.dispatchPreFling(velocity)
                        dispatcher.dispatchPostFling(consumed, velocity - consumed)
                    }
                    return true
                }
                tracker?.recycle()
            }
        }
        return false
    }
}

/**
 * Tracks the finger in screen coordinates. The page moves down with the drawer while it's pulled,
 * so in the page's own coordinates the finger barely moves and every flick would read as still.
 */
/**
 * Switches between desktop and mobile sites and reloads the page. A null user agent restores
 * WebView's default mobile one.
 */
internal fun WebView.setDesktopMode(enabled: Boolean) {
    settings.userAgentString = if (enabled) desktopUserAgent(WebSettings.getDefaultUserAgent(context)) else null
    reload()
}

/** Tablets, laptops and desktop-mode displays (smallest width >= 600dp) default to desktop sites. */
internal fun Context.isLargeScreen(): Boolean = resources.configuration.smallestScreenWidthDp >= 600

/**
 * WebView always sends a "Mobile" Android user agent, so sites serve their phone layout even on
 * large screens. Mirrors Chrome's "Desktop site" user agent, keeping WebView's Chrome version.
 */
private fun desktopUserAgent(defaultUserAgent: String): String {
    val chromeVersion = ChromeVersionRegex.find(defaultUserAgent)?.groupValues?.get(1) ?: return defaultUserAgent
    return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/$chromeVersion Safari/537.36"
}

private val ChromeVersionRegex = Regex("""Chrome/([\d.]+)""")

private fun VelocityTracker.addScreenMovement(event: MotionEvent) {
    val screenEvent = MotionEvent.obtain(event)
    screenEvent.setLocation(event.rawX, event.rawY)
    addMovement(screenEvent)
    screenEvent.recycle()
}

private fun Uri.isWebUrl(): Boolean {
    val scheme = scheme?.lowercase(Locale.ROOT)
    return scheme == "http" || scheme == "https"
}

private fun openNonWebLink(
    view: WebView,
    uri: Uri,
) {
    val context = view.context
    if (uri.scheme.equals("intent", ignoreCase = true)) {
        val intent = runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return
        // Never let a page target a specific component.
        intent.component = null
        intent.selector = null
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        if (startSafely(context, intent)) return
        intent.getStringExtra("browser_fallback_url")
            ?.let(Uri::parse)
            ?.takeIf { it.isWebUrl() }
            ?.let { view.loadUrl(it.toString()) }
        return
    }
    startSafely(context, Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
}

internal fun openExternally(
    context: Context,
    url: String,
): Boolean =
    startSafely(
        context,
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE),
    )

internal fun copyLink(
    context: Context,
    url: String,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newRawUri(null, Uri.parse(url)))
}

internal fun shareLink(
    context: Context,
    url: String,
) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, url)
    startSafely(context, Intent.createChooser(send, null))
}

private fun startSafely(
    context: Context,
    intent: Intent,
): Boolean =
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
