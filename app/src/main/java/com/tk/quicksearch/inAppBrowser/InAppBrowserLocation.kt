package com.tk.quicksearch.inAppBrowser

import android.content.Context
import android.net.Uri
import android.webkit.GeolocationPermissions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.AppAlertDialog

/**
 * Sites waiting to hear whether they may use the location. WebView remembers the sites the user
 * allows; a site that is turned down isn't asked about again until the drawer is reopened.
 * [SiteLocationPrompt] shows the prompts. Touched on the main thread only.
 */
internal class SiteLocationRequests {
    class Request(
        val origin: String,
        private val callback: GeolocationPermissions.Callback,
    ) {
        fun answer(allowed: Boolean) = callback.invoke(origin, allowed, allowed)
    }

    private val pending = mutableStateListOf<Request>()
    private val declinedOrigins = HashSet<String>()

    val current: Request? get() = pending.firstOrNull()

    /**
     * WebView lets remembered sites through without asking, which would fail silently once the user
     * takes the app's permission away (or a one-time grant ends). Forget them so sites ask again.
     */
    fun forgetSitesIfPermissionMissing(context: Context) {
        if (!hasLocationPermission(context)) GeolocationPermissions.getInstance().clearAll()
    }

    fun onRequest(
        origin: String,
        callback: GeolocationPermissions.Callback,
    ) {
        val request = Request(origin, callback)
        if (origin in declinedOrigins) request.answer(allowed = false) else pending.add(request)
    }

    /** The page that asked is gone, so nobody is waiting for an answer. */
    fun onCanceled() = pending.clear()

    fun allow(request: Request) {
        if (pending.remove(request)) request.answer(allowed = true)
    }

    fun decline(
        request: Request,
        askAgain: Boolean = false,
    ) {
        if (!pending.remove(request)) return
        if (!askAgain) declinedOrigins.add(request.origin)
        request.answer(allowed = false)
    }
}

/**
 * Asks about each site in [requests], like a browser, then for the app's own location permission if
 * it's missing. After a permanent denial, offers Android's settings instead.
 */
@Composable
internal fun SiteLocationPrompt(requests: SiteLocationRequests) {
    val context = LocalContext.current
    // The site the user allowed, while Android's own prompt is up.
    var awaitingPermission by remember { mutableStateOf<SiteLocationRequests.Request?>(null) }
    val permissionRequest =
        rememberLocationPermissionRequest { granted, needsSettings ->
            val request = awaitingPermission ?: return@rememberLocationPermissionRequest
            awaitingPermission = null
            if (granted) requests.allow(request) else requests.decline(request, askAgain = needsSettings)
        }
    if (permissionRequest.isSettingsDialogShown) return

    val request = requests.current ?: return
    if (awaitingPermission != null) return
    val site = remember(request) { Uri.parse(request.origin).host?.removePrefix("www.") ?: request.origin }
    AppAlertDialog(
        onDismissRequest = { requests.decline(request) },
        confirmLabel = stringResource(R.string.in_app_browser_location_allow),
        onConfirm = {
            if (hasLocationPermission(context)) {
                requests.allow(request)
            } else {
                awaitingPermission = request
                permissionRequest.launch()
            }
        },
        dismissLabel = stringResource(R.string.action_not_now),
        title = { Text(stringResource(R.string.in_app_browser_location_title)) },
        text = { Text(stringResource(R.string.in_app_browser_location_message, site)) },
    )
}
