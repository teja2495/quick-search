package com.tk.quicksearch.shared.localNetwork

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress

/**
 * Android 17 blocks apps from the local network without the "Nearby devices" permission. It is
 * requested only when the user opens a local page or uses an AI provider on a local server.
 * [LocalNetworkPermissionHost] shows the system prompt on the resumed screen.
 */
object LocalNetworkAccess {
    private const val LOCAL_NETWORK_PROTECTION_SDK = 37

    internal class Host(
        val launch: () -> Unit,
    )

    // Touched on the main thread only.
    private val resumedHosts = ArrayList<Host>()
    private var pending: CompletableDeferred<Boolean>? = null

    // After a denial, don't ask again until the app restarts.
    @Volatile private var denied = false

    /** True when this Android version guards the local network behind the permission. */
    internal fun isPermissionRequired(): Boolean = Build.VERSION.SDK_INT >= LOCAL_NETWORK_PROTECTION_SDK

    fun isMissing(context: Context): Boolean =
        isPermissionRequired() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) !=
            PackageManager.PERMISSION_GRANTED

    /** True when [url] names a local host that can't be reached until the permission is granted. */
    fun isNeededFor(
        context: Context,
        url: String,
    ): Boolean = isMissing(context) && Uri.parse(url).host?.let(LocalNetworkAddresses::isLocalHost) == true

    /** True when [url] is local and the user already turned the permission down. */
    fun isDeniedFor(
        context: Context,
        url: String,
    ): Boolean = denied && isNeededFor(context, url)

    /** Like [isNeededFor], but also looks up names that resolve to a local address. */
    suspend fun isNeededForServer(
        context: Context,
        url: String,
    ): Boolean {
        if (!isMissing(context)) return false
        val host = Uri.parse(url).host ?: return false
        if (LocalNetworkAddresses.isLocalHost(host)) return true
        return withContext(Dispatchers.IO) {
            runCatching { InetAddress.getAllByName(host) }
                .getOrNull()
                ?.any { LocalNetworkAddresses.isLocalHost(it.hostAddress.orEmpty().substringBefore('%')) } == true
        }
    }

    /**
     * Asks for the permission if it's missing and returns whether it's granted. Returns false
     * without asking when no screen can show the prompt, or after an earlier denial. Callers that
     * arrive while the prompt is up share its answer.
     */
    suspend fun request(context: Context): Boolean {
        if (!isMissing(context)) return true
        if (denied) return false
        return withContext(Dispatchers.Main.immediate) {
            val answer =
                pending ?: run {
                    val host = resumedHosts.lastOrNull() ?: return@withContext false
                    if (runCatching { host.launch() }.isFailure) return@withContext false
                    CompletableDeferred<Boolean>().also { pending = it }
                }
            answer.await()
        }
    }

    internal fun onHostResumed(host: Host) {
        resumedHosts.remove(host)
        resumedHosts.add(host)
    }

    internal fun onHostPaused(host: Host) {
        resumedHosts.remove(host)
    }

    /** A rotated screen comes back and receives the answer; one that closed never will. */
    internal fun onHostDisposed(
        host: Host,
        isChangingConfigurations: Boolean,
    ) {
        resumedHosts.remove(host)
        if (!isChangingConfigurations) complete(granted = false)
    }

    internal fun onResult(granted: Boolean) {
        denied = !granted
        complete(granted)
    }

    private fun complete(granted: Boolean) {
        val answer = pending ?: return
        pending = null
        answer.complete(granted)
    }
}

/** Shows the prompt for [LocalNetworkAccess.request]. Place it once in each activity that hosts search. */
@Composable
fun LocalNetworkPermissionHost() {
    if (!LocalNetworkAccess.isPermissionRequired()) return
    val launcher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
            LocalNetworkAccess::onResult,
        )
    val host =
        remember(launcher) {
            LocalNetworkAccess.Host { launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }
        }
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, host) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> LocalNetworkAccess.onHostResumed(host)
                    Lifecycle.Event.ON_PAUSE -> LocalNetworkAccess.onHostPaused(host)
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            LocalNetworkAccess.onHostDisposed(host, activity?.isChangingConfigurations == true)
        }
    }
}
