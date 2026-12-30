package com.tk.quicksearch.search.apps.speedBump

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.models.AppInfo

/**
 * Opens apps and their shortcuts from a Quick Search surface: first the SpeedBump pause when the
 * app is bumped, then App Lock, then the launch itself. The surface must also compose
 * [SpeedBumpLauncherHost], somewhere that stays composed while the pause is showing.
 */
@Stable
internal class SpeedBumpLauncher(private val context: Context) {
    /** The app waiting out its pause, with the launch to run afterwards. */
    var pending by mutableStateOf<PendingLaunch?>(null)
        private set

    fun launchApp(app: AppInfo, launch: () -> Unit) {
        if (SpeedBump.shouldShow(context, app.packageName)) {
            pending = PendingLaunch(app, launch)
        } else {
            AppLockGate.runAfterUnlock(context, app.packageName, app.appName, action = launch)
        }
    }

    /** A shortcut opens its app, so it waits for that app's pause too. */
    fun launchShortcut(shortcut: StaticShortcut, launch: () -> Unit) =
        launchApp(
            speedBumpAppInfo(shortcut.packageName, shortcut.appLabel),
            launch,
        )

    fun open(launch: PendingLaunch) {
        pending = null
        val app = launch.app
        AppLockGate.runAfterUnlock(context, app.packageName, app.appName) {
            SpeedBumpGate.onPausePassed(app.packageName)
            launch.launch()
        }
    }

    fun cancel() {
        pending = null
    }

    class PendingLaunch(val app: AppInfo, val launch: () -> Unit)
}

@Composable
internal fun rememberSpeedBumpLauncher(): SpeedBumpLauncher {
    val context = LocalContext.current
    return remember(context) { SpeedBumpLauncher(context) }
}

/** Shows the pause for [launcher]'s pending launch, if any. */
@Composable
internal fun SpeedBumpLauncherHost(
    launcher: SpeedBumpLauncher,
    iconPackPackage: String?,
    appIconShape: AppIconShape,
) {
    launcher.pending?.let { pending ->
        SpeedBumpOverlay(
            appInfo = pending.app,
            iconPackPackage = iconPackPackage,
            appIconShape = appIconShape,
            onOpen = { launcher.open(pending) },
            onCancel = launcher::cancel,
        )
    }
}
