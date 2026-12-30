package com.tk.quicksearch.search.apps.speedBump

import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.theme.QuickSearchTheme

/**
 * Opens apps from code that has no Compose surface of its own to show the SpeedBump pause on:
 * trampoline activities, the ViewModel's navigation, and At a Glance rows. Runs the pause for a
 * bumped app, then App Lock, then the launch. Screens that open apps directly use
 * [SpeedBumpLauncher] instead.
 *
 * Main thread only.
 */
object SpeedBumpGate {
    private const val PassMillis = 5_000L

    /** The app whose pause just ran, for a launch that goes through another trampoline activity. */
    private var passedPackage: String? = null
    private var passedUntil = 0L

    fun runBeforeOpening(
        context: Context,
        packageName: String,
        appName: String? = null,
        onCancelled: () -> Unit = {},
        action: () -> Unit,
    ) = runAfterPause(context, packageName, appName, onCancelled) { onLaunch ->
        AppLockGate.runAfterUnlock(context, packageName, appName, onCancelled) {
            onLaunch()
            action()
        }
    }

    /**
     * For searches: [lockPackages] are all the apps the search might open, as App Lock stays on the
     * safe side, while [openedPackage] is the one it will open, so an app that stays closed gets no
     * pause. [openedPackage] is only worked out when some app is bumped.
     */
    fun runBeforeSearching(
        context: Context,
        lockPackages: Collection<String>,
        openedPackage: () -> String?,
        onCancelled: () -> Unit = {},
        action: () -> Unit,
    ) {
        val packageName = if (SpeedBump.bumpedPackages(context).isEmpty()) null else openedPackage()
        if (packageName == null) {
            AppLockGate.runAfterUnlockAny(context, lockPackages, onCancelled, action)
        } else {
            runAfterPause(context, packageName, appName = null, onCancelled) { onLaunch ->
                AppLockGate.runAfterUnlockAny(context, lockPackages, onCancelled) {
                    onLaunch()
                    action()
                }
            }
        }
    }

    /** Call right before launching [packageName] after its pause, so the launch doesn't pause again. */
    internal fun onPausePassed(packageName: String) {
        passedPackage = packageName
        passedUntil = SystemClock.elapsedRealtime() + PassMillis
        SpeedBumpLaunchWatcher.allowLaunchFromQuickSearch(packageName)
    }

    /**
     * Whether the pause for [packageName] ran just before this launch. For activities a paused app
     * shortcut opens on its way to the app; the pass is used up by asking.
     */
    internal fun consumePass(packageName: String): Boolean {
        val passed = passedPackage == packageName && SystemClock.elapsedRealtime() < passedUntil
        if (passed) passedPackage = null
        return passed
    }

    /** [next] gets a callback to run right before the launch, once App Lock has also let it through. */
    private fun runAfterPause(
        context: Context,
        packageName: String,
        appName: String?,
        onCancelled: () -> Unit,
        next: (onLaunch: () -> Unit) -> Unit,
    ) {
        // Without an activity to show it on there is no pause; unlike App Lock this isn't a guard
        // that has to fail closed.
        val activity =
            if (SpeedBump.shouldShow(context, packageName)) AppLockGate.hostActivity(context) else null
        if (activity == null) {
            next {}
            return
        }
        val app = speedBumpAppInfo(packageName, appName?.takeIf { it.isNotBlank() } ?: AppLockGate.appLabel(context, packageName))
        activity.runOnUiThread {
            showPause(activity, app, onCancelled) { next { onPausePassed(packageName) } }
        }
    }

    /** The pause is a dialog, so the view hosting it takes no space in [activity]. */
    private fun showPause(
        activity: ComponentActivity,
        app: AppInfo,
        onCancelled: () -> Unit,
        onPassed: () -> Unit,
    ) {
        activity.keepKeyboardClosedAfterPause()
        val preferences = UserAppPreferences(activity)
        val host = ComposeView(activity)
        var resolved = false

        fun resolve(next: () -> Unit) {
            if (resolved) return
            resolved = true
            (host.parent as? ViewGroup)?.removeView(host)
            next()
        }

        host.setContent {
            QuickSearchTheme(
                fontScaleMultiplier = preferences.getFontScaleMultiplier(),
                appTheme = preferences.getAppTheme(),
                appThemeMode = preferences.getAppThemeMode(),
            ) {
                SpeedBumpOverlay(
                    appInfo = app,
                    iconPackPackage = preferences.getSelectedIconPackPackage(),
                    appIconShape = preferences.getAppIconShape(),
                    onOpen = { resolve(onPassed) },
                    onCancel = { resolve(onCancelled) },
                )
            }
        }
        // Also gives an activity that never set content the owners Compose needs.
        activity.addContentView(host, ViewGroup.LayoutParams(0, 0))
    }

    /**
     * The search window raises the keyboard for a focused field when a dialog over it closes, so a
     * keyboard that was already closed needs the field to lose focus first.
     */
    private fun ComponentActivity.keepKeyboardClosedAfterPause() {
        val focused = currentFocus ?: return
        val keyboardOpen = ViewCompat.getRootWindowInsets(focused)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        val hasHardwareKeyboard = resources.configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
        if (!keyboardOpen && !hasHardwareKeyboard) focused.clearFocus()
    }
}

/** Just enough of an app for the pause: its icon and name. */
internal fun speedBumpAppInfo(packageName: String, appName: String) =
    AppInfo(
        appName = appName,
        packageName = packageName,
        lastUsedTime = 0L,
        totalTimeInForeground = 0L,
        firstInstallTime = 0L,
        isSystemApp = false,
    )
