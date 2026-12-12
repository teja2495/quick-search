package com.tk.quicksearch.inAppBrowser

import android.app.Application
import android.net.Uri
import android.view.ContextThemeWrapper
import android.webkit.CookieManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import com.tk.quicksearch.shared.ui.theme.AppShapes
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.shared.ui.components.AppFloatingToolbar
import com.tk.quicksearch.shared.ui.theme.AppMotion
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.intentHelpers.SearchIntents
import com.tk.quicksearch.shared.localNetwork.LocalNetworkAccess
import com.tk.quicksearch.shared.ui.components.AppBottomSheet
import com.tk.quicksearch.shared.ui.components.AppCheckboxDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fraction of the screen height the browser drawer takes up. */
private const val BrowserDrawerHeightFraction = 0.95f

/** How far the page must scroll one way before the address toolbar hides or comes back. */
private val ToolbarScrollThreshold = 24.dp

/**
 * Shows the In-App Browser drawer whenever [InAppBrowserRequests] opens a page on this screen.
 * Place it once inside the theme of each activity that hosts search.
 */
@Composable
fun InAppBrowserHost() {
    val lifecycleOwner = LocalLifecycleOwner.current
    val host = remember { InAppBrowserRequests.Host() }
    DisposableEffect(lifecycleOwner, host) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> InAppBrowserRequests.onHostResumed(host)
                    Lifecycle.Event.ON_PAUSE -> InAppBrowserRequests.onHostPaused(host)
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            InAppBrowserRequests.onHostDisposed(host)
        }
    }

    val request by InAppBrowserRequests.request.collectAsState()
    val current = request?.takeIf { it.host === host } ?: return
    key(current.id) {
        InAppBrowserDrawer(
            url = current.url,
            onDismiss = { InAppBrowserRequests.close(current) },
        )
    }
}

@Composable
private fun InAppBrowserDrawer(
    url: String,
    onDismiss: () -> Unit,
) {
    var pageUrl by remember { mutableStateOf(url) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    val defaultDesktopMode = LocalContext.current.isLargeScreen()
    var desktopMode by remember { mutableStateOf(defaultDesktopMode) }
    val isDarkTheme = LocalAppIsDarkTheme.current
    // Building a WebView (the first one in a process loads Chromium) and starting the page load
    // block the main thread, so wait until the sheet has finished sliding up.
    var sheetSettled by remember { mutableStateOf(false) }

    // Read the ad blocker's list and allowed sites while the sheet slides up.
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { InAppBrowserAdBlocker.ensureLoaded(appContext) }
    }
    // A local page waits for the user's answer to the local network prompt.
    var networkReady by remember { mutableStateOf(!LocalNetworkAccess.isNeededFor(appContext, url)) }
    val adAllowedSites by InAppBrowserAdBlocker.allowedSites.collectAsState()
    val pageHost = remember(pageUrl) { InAppBrowserAdBlocker.hostOf(pageUrl) }
    val adsBlocked = pageHost?.let { InAppBrowserAdBlocker.isBlockingOn(it, adAllowedSites) }
    val scope = rememberCoroutineScope()

    // Pause JavaScript and media while the screen behind is paused, as a browser does.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webView) {
        val view = webView
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> view?.onResume()
                    Lifecycle.Event.ON_PAUSE -> view?.onPause()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // The drawer closes from its handle, the close button, the back gesture, or a pull down while
    // the page is at its top. Back first steps through the page's history, and a tap outside does
    // nothing.
    AppBottomSheet(
        onDismissRequest = onDismiss,
        dismissOnClickOutside = false,
        onFullyExpanded = { sheetSettled = true },
    ) { dismiss ->
        val context = LocalContext.current
        BackHandler(enabled = canGoBack) { webView?.goBack() }
        LaunchedEffect(sheetSettled) {
            if (!sheetSettled || networkReady) return@LaunchedEffect
            if (LocalNetworkAccess.request(appContext)) {
                networkReady = true
            } else {
                SearchIntents.openInCustomTab(appContext as Application, url)
                dismiss()
            }
        }
        // Feeds a pull down at the top of the page into the sheet's own drag handling.
        val sheetScrollDispatcher = remember { NestedScrollDispatcher() }
        val noOpConnection = remember { object : NestedScrollConnection {} }

        // The address bar floats at the bottom, in thumb reach. It slides away while the page scrolls
        // down and comes back on a scroll up, at the top of the page, and on each new page. It stays
        // put while its menu is open and for TalkBack users, and steps aside for the keyboard.
        val density = LocalDensity.current
        val toolbarScroll = remember(density) {
            ToolbarScrollState(thresholdPx = with(density) { ToolbarScrollThreshold.roundToPx() })
        }
        val touchExploration = remember(context) {
            context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
        }
        val imeInsets = WindowInsets.ime
        val isImeVisible by remember(imeInsets, density) {
            derivedStateOf { imeInsets.getBottom(density) > 0 }
        }
        val toolbarShown =
            showMenu || (!isImeVisible && (touchExploration || !toolbarScroll.hiddenByScroll))

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(BrowserDrawerHeightFraction),
        ) {
            // Fixed-height slot so the page doesn't jump when loading starts or ends.
            Box(modifier = Modifier.fillMaxWidth().height(DesignTokens.SpacingXSmall)) {
                if (progress in 0 until 100) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = AppColors.Accent,
                        drawStopIndicator = {},
                    )
                }
            }

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // Until the sheet settles, the empty box holds the page's place.
                if (sheetSettled && networkReady) {
                    AndroidView(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                // Rounded like a card so the page reads as set inside the drawer.
                                .clip(AppShapes.large)
                                .nestedScroll(noOpConnection, sheetScrollDispatcher),
                        factory = { viewContext ->
                            createBrowserWebView(
                                // WebView reports prefers-color-scheme from its context's theme, and the
                                // activity theme is always dark, so match the app's light/dark choice.
                                context =
                                    ContextThemeWrapper(
                                        viewContext,
                                        if (isDarkTheme) {
                                            androidx.appcompat.R.style.Theme_AppCompat_NoActionBar
                                        } else {
                                            androidx.appcompat.R.style.Theme_AppCompat_Light_NoActionBar
                                        },
                                    ),
                                url = url,
                                sheetScrollDispatcher = sheetScrollDispatcher,
                                desktopMode = desktopMode,
                                onProgress = { progress = it },
                                onPageChanged = { newUrl, back ->
                                    if (newUrl != pageUrl) toolbarScroll.reset()
                                    pageUrl = newUrl
                                    canGoBack = back
                                },
                                onLocalNetworkBlocked = { blockedUrl ->
                                    // With access already granted, reloading would fail the same way.
                                    if (LocalNetworkAccess.isMissing(appContext)) {
                                        scope.launch {
                                            if (LocalNetworkAccess.request(appContext)) {
                                                webView?.loadUrl(blockedUrl)
                                            } else {
                                                SearchIntents.openInCustomTab(appContext as Application, blockedUrl)
                                                // Keep the drawer when there's an earlier page to return to.
                                                if (!canGoBack) dismiss()
                                            }
                                        }
                                    }
                                },
                            ).also { view ->
                                view.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                                    toolbarScroll.onScroll(scrollY, oldScrollY)
                                }
                                webView = view
                            }
                        },
                        onRelease = { view ->
                            webView = null
                            view.stopLoading()
                            view.destroy()
                            // Save sign-ins now rather than on WebView's own schedule, which a killed
                            // process can miss.
                            CookieManager.getInstance().flush()
                        },
                    )
                }

                FloatingBrowserToolbar(
                    visible = toolbarShown,
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    // Back appears once there's a page to go back to.
                    if (canGoBack) {
                        val backLabel = stringResource(R.string.desc_navigate_back)
                        AppIconButton(
                            onClick = { webView?.goBack() },
                            tooltip = backLabel,
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.ArrowBack,
                                contentDescription = backLabel,
                            )
                        }
                    }
                    AddressPill(
                        pageUrl = pageUrl,
                        modifier =
                            Modifier
                                .weight(1f)
                                .then(if (canGoBack) Modifier else Modifier.padding(start = DesignTokens.SpacingMedium)),
                    )
                    // Anchored dropdown, the same menu as long-pressing a calendar event.
                    Box {
                        val moreLabel = stringResource(R.string.settings_more_options_title)
                        AppIconButton(onClick = { showMenu = true }, tooltip = moreLabel) {
                            Icon(
                                imageVector = MaterialSymbols.MoreVert,
                                contentDescription = moreLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BrowserPageMenu(
                            expanded = showMenu,
                            pageUrl = pageUrl,
                            onDismiss = { showMenu = false },
                            onOpenInBrowser = { if (openExternally(context, pageUrl)) dismiss() },
                            adsBlocked = adsBlocked,
                            onToggleAds = {
                                val host = pageHost ?: return@BrowserPageMenu
                                val allow = adsBlocked == true
                                scope.launch {
                                    InAppBrowserAdBlocker.setAdsAllowed(appContext, host, allowed = allow)
                                    webView?.reload()
                                }
                            },
                            // Only tablets and laptops offer the toggle; phones always get mobile sites.
                            desktopMode = desktopMode.takeIf { defaultDesktopMode },
                            onToggleDesktopMode = {
                                desktopMode = !desktopMode
                                webView?.setDesktopMode(desktopMode)
                            },
                        )
                    }
                    // Close is the drawer's main way out, so it sits in a soft accent circle.
                    val closeLabel = stringResource(R.string.common_close)
                    AppIconButton(
                        onClick = dismiss,
                        style = AppIconButtonStyle.Tonal,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = AppColors.AccentTintTonal,
                                contentColor = AppColors.Accent,
                            ),
                        tooltip = closeLabel,
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Close,
                            contentDescription = closeLabel,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The floating address toolbar: an [AppFloatingToolbar] pill inset from the drawer's edges that
 * slides down out of view when hidden and back up when shown.
 */
@Composable
private fun FloatingBrowserToolbar(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            slideInVertically(tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing)) { it } +
                fadeIn(tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)),
        exit =
            slideOutVertically(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) { it } +
                fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)),
    ) {
        AppFloatingToolbar(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(DesignTokens.SpacingLarge)
                    .blockSheetDrag(),
            // The outline keeps the pill apart from pages whose colors match it.
            border = BorderStroke(DesignTokens.BorderWidth, MaterialTheme.colorScheme.outlineVariant),
            content = content,
        )
    }
}

/**
 * The ⋮ menu: Open in browser, Copy link, Share, Unblock ads (Block ads once unblocked) for the
 * page's site, and a Desktop mode checkbox. [adsBlocked] is null when the page has no site, which
 * hides the ads item; [desktopMode] is null on phones, which hides the desktop mode item.
 */
@Composable
private fun BrowserPageMenu(
    expanded: Boolean,
    pageUrl: String,
    onDismiss: () -> Unit,
    onOpenInBrowser: () -> Unit,
    adsBlocked: Boolean?,
    onToggleAds: () -> Unit,
    desktopMode: Boolean?,
    onToggleDesktopMode: () -> Unit,
) {
    val context = LocalContext.current
    AppDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        AppDropdownMenuItem(
            text = stringResource(R.string.in_app_browser_open_in_browser),
            icon = MaterialSymbols.OpenInNew,
            onClick = {
                onDismiss()
                onOpenInBrowser()
            },
        )
        AppDropdownMenuItem(
            text = stringResource(R.string.in_app_browser_copy_link),
            icon = MaterialSymbols.ContentCopy,
            onClick = {
                onDismiss()
                copyLink(context, pageUrl)
            },
        )
        AppDropdownMenuItem(
            text = stringResource(R.string.action_share),
            icon = MaterialSymbols.Share,
            onClick = {
                onDismiss()
                shareLink(context, pageUrl)
            },
        )
        if (adsBlocked != null) {
            AppDropdownMenuItem(
                text =
                    stringResource(
                        if (adsBlocked) R.string.in_app_browser_unblock_ads else R.string.in_app_browser_block_ads,
                    ),
                icon = if (adsBlocked) MaterialSymbols.VerifiedUser else MaterialSymbols.Block,
                onClick = {
                    onDismiss()
                    onToggleAds()
                },
            )
        }
        if (desktopMode != null) {
            AppCheckboxDropdownMenuItem(
                text = stringResource(R.string.in_app_browser_desktop_mode),
                icon = MaterialSymbols.Computer,
                checked = desktopMode,
                onCheckedChange = {
                    onDismiss()
                    onToggleDesktopMode()
                },
            )
        }
    }
}

/** The page's site, like a browser's address bar: a lock for HTTPS, then its domain. The floating toolbar is its container. */
@Composable
private fun AddressPill(
    pageUrl: String,
    modifier: Modifier = Modifier,
) {
    val uri = remember(pageUrl) { Uri.parse(pageUrl) }
    val siteName = remember(uri) { uri.host.orEmpty().removePrefix("www.") }
    val isSecure = uri.scheme.equals("https", ignoreCase = true)
    Row(
        modifier = modifier.height(DesignTokens.Spacing40),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        Icon(
            imageVector = if (isSecure) MaterialSymbols.Lock else MaterialSymbols.Language,
            contentDescription = null,
            modifier = Modifier.size(DesignTokens.IconSizeSmall),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = siteName,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Takes vertical drags on this element so they don't drag the drawer. */
private fun Modifier.blockSheetDrag(): Modifier =
    pointerInput(Unit) {
        detectVerticalDragGestures { change, _ -> change.consume() }
    }

/**
 * Whether scrolling has hidden the address toolbar, as in mobile browsers: it hides once the page
 * has scrolled [thresholdPx] down in one go and comes back after the same distance up, or at the
 * page's top. Pages that scroll an inner element rather than the document never hide it.
 */
private class ToolbarScrollState(
    private val thresholdPx: Int,
) {
    var hiddenByScroll by mutableStateOf(false)
        private set

    /** Distance scrolled in the current direction: positive down, negative up. */
    private var travel = 0

    fun onScroll(
        scrollY: Int,
        oldScrollY: Int,
    ) {
        if (scrollY <= 0) {
            reset()
            return
        }
        val dy = scrollY - oldScrollY
        if (dy == 0) return
        if ((dy > 0) != (travel > 0)) travel = 0
        travel += dy
        if (travel > thresholdPx) {
            hiddenByScroll = true
        } else if (travel < -thresholdPx) {
            hiddenByScroll = false
        }
    }

    fun reset() {
        travel = 0
        hiddenByScroll = false
    }
}
