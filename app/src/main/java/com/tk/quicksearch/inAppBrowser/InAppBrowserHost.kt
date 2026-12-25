package com.tk.quicksearch.inAppBrowser

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.ContextThemeWrapper
import android.webkit.CookieManager
import androidx.compose.ui.draw.clip
import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import com.tk.quicksearch.BuildConfig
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fraction of the screen height the browser drawer takes up. */
private const val BrowserDrawerHeightFraction = 0.95f

/** How long after a screen opens before WebView may start in the background. */
private const val WarmUpDelayMs = 3_000L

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

    // Start WebView in the background once the screen has settled, for people who use the drawer.
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        delay(WarmUpDelayMs)
        Looper.myQueue().addIdleHandler {
            InAppBrowserWarmUp.warmUpIfUsed(context)
            false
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
    // Until the first page draws, a blank WebView shows its own (dark-mode black) background.
    var pageVisible by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    val defaultDesktopMode = LocalContext.current.isLargeScreen()
    var desktopMode by remember { mutableStateOf(defaultDesktopMode) }
    val openingContext = LocalContext.current
    LaunchedEffect(Unit) { InAppBrowserWarmUp.onDrawerOpening(openingContext, url, desktopMode) }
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
    // Null in builds without the location permission.
    val locationRequests = remember { if (BuildConfig.DEVICE_LOCATION) SiteLocationRequests() else null }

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

        // The address bar sits below the page, in thumb reach, so it never covers the page. It steps
        // aside for the keyboard unless its menu is open.
        val density = LocalDensity.current
        val imeInsets = WindowInsets.ime
        val isImeVisible by remember(imeInsets, density) {
            derivedStateOf { imeInsets.getBottom(density) > 0 }
        }
        val toolbarShown = showMenu || !isImeVisible

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(BrowserDrawerHeightFraction)
                    .padding(horizontal = DesignTokens.SpacingMedium),
        ) {
            // Rounded like a card so the page reads as set inside the drawer.
            Box(modifier = Modifier.fillMaxWidth().weight(1f).clip(AppShapes.large)) {
                // Until the sheet settles, the empty box holds the page's place.
                if (sheetSettled && networkReady) {
                    AndroidView(
                        modifier =
                            Modifier
                                .fillMaxSize()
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
                                    pageUrl = newUrl
                                    canGoBack = back
                                },
                                onPageVisible = { pageVisible = true },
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
                                locationRequests = locationRequests,
                            ).also { view -> webView = view }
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
                // Covers the empty page area, and the blank WebView, until the first page draws.
                androidx.compose.animation.AnimatedVisibility(
                    visible = !pageVisible,
                    enter = fadeIn(tween(0)),
                    exit = fadeOut(tween(AppMotion.DurationMedium)),
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(AppColors.DialogBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        AppLoadingIndicator()
                    }
                }
            }

            BrowserToolbar(visible = toolbarShown, progress = progress) {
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
    // After the sheet, so its dialogs open on top.
    locationRequests?.let { SiteLocationPrompt(it) }
}

/**
 * The address toolbar: an [AppFloatingToolbar] pill docked below the page, outside the WebView. It
 * collapses out of the drawer's layout when hidden, so the page takes the freed space.
 */
@Composable
private fun BrowserToolbar(
    visible: Boolean,
    progress: Int,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val loading = progress in 0 until 100
    val fill = rememberLoadFill(progress = progress, loading = loading)
    val fillColor = AppColors.AccentTintSubtle
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            expandVertically(tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing)) +
                fadeIn(tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)),
        exit =
            shrinkVertically(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) +
                fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)),
    ) {
        AppFloatingToolbar(
            // Docked below the page rather than over it, so it casts no shadow.
            shadowElevation = DesignTokens.ElevationLevel0,
            // While the page loads, the pill fills with accent tint from the start edge, like a
            // browser's address bar, then fades once the page is done.
            drawBehindContent = {
                val fraction = fill.fraction.value
                val alpha = fill.alpha.value
                if (fraction > 0f && alpha > 0f) {
                    val width = size.width * fraction
                    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                    drawRect(
                        color = fillColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                        alpha = alpha,
                    )
                }
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = DesignTokens.SpacingMedium)
                    .blockSheetDrag()
                    .then(
                        if (loading) {
                            Modifier.semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(progress / 100f, 0f..1f)
                            }
                        } else {
                            Modifier
                        },
                    ),
            content = content,
        )
    }
}

/** How far the address pill's loading fill reaches, and how visible it is. */
private class LoadFill(
    val fraction: Animatable<Float, AnimationVector1D>,
    val alpha: Animatable<Float, AnimationVector1D>,
)

/**
 * Animates the pill's fill toward [progress]: it eases forward as the page loads, starts over from
 * the start edge on a new page, and runs to the end then fades out when loading finishes.
 */
@Composable
private fun rememberLoadFill(
    progress: Int,
    loading: Boolean,
): LoadFill {
    val fill = remember { LoadFill(Animatable(0f), Animatable(0f)) }
    LaunchedEffect(progress, loading) {
        if (loading) {
            val target = progress / 100f
            if (fill.alpha.value < 1f || target < fill.fraction.value) {
                // A new load: restart from the start edge, where the fill is too narrow to need a fade in.
                fill.alpha.snapTo(1f)
                fill.fraction.snapTo(target)
            } else {
                fill.fraction.animateTo(target, tween(AppMotion.DurationMedium, easing = AppMotion.EmphasizedDecelerateEasing))
            }
        } else if (fill.alpha.value > 0f) {
            fill.fraction.animateTo(1f, tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing))
            fill.alpha.animateTo(0f, tween(AppMotion.DurationMedium))
            fill.fraction.snapTo(0f)
        }
    }
    return fill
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
