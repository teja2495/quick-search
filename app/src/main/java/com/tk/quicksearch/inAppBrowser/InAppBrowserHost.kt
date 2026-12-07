package com.tk.quicksearch.inAppBrowser

import android.net.Uri
import android.view.ContextThemeWrapper
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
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
import com.tk.quicksearch.shared.ui.components.AppBottomSheet
import com.tk.quicksearch.shared.ui.components.AppCheckboxDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.AppDrawerHeader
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
        // Feeds a pull down at the top of the page into the sheet's own drag handling.
        val sheetScrollDispatcher = remember { NestedScrollDispatcher() }
        val noOpConnection = remember { object : NestedScrollConnection {} }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(BrowserDrawerHeightFraction),
        ) {
            AppDrawerHeader(
                onClose = null,
                modifier =
                    // Every button is a 40dp icon button in a 48dp touch target. These edges put the
                    // back arrow, the close circle, and (with no back) the pill 20dp from the sides.
                    Modifier.blockSheetDrag().padding(
                        start = if (canGoBack) DesignTokens.SpacingSmall else DesignTokens.SpacingXLarge,
                        end = DesignTokens.SpacingLarge,
                        bottom = DesignTokens.SpacingSmall,
                    ),
                // Back appears once there's a page to go back to.
                leadingContent =
                    if (canGoBack) {
                        {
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
                    } else {
                        null
                    },
                actions = {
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
                },
            ) {
                AddressPill(pageUrl = pageUrl)
            }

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

            // Until the sheet settles, an empty slot of the same size holds the page's place.
            if (!sheetSettled) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f))
                return@Column
            }
            AndroidView(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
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
                    ).also { webView = it }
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

/** The page's site in a tonal pill, like a browser's address bar: a lock for HTTPS, then its domain. */
@Composable
private fun AddressPill(pageUrl: String) {
    val uri = remember(pageUrl) { Uri.parse(pageUrl) }
    val siteName = remember(uri) { uri.host.orEmpty().removePrefix("www.") }
    val isSecure = uri.scheme.equals("https", ignoreCase = true)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(DesignTokens.Spacing40)
                .clip(AppShapes.full)
                .background(AppColors.DrawerTileBackground)
                .padding(horizontal = DesignTokens.SpacingMedium),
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
