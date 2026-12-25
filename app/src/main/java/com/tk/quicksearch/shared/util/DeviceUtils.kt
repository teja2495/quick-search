package com.tk.quicksearch.shared.util

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.search.data.preferences.AppColumnsRange

/**
 * Utility functions for device detection and configuration.
 */

/**
 * Locks the activity to portrait on phones; larger form factors (tablets, unfolded foldables) keep
 * free rotation. Done in code rather than the manifest because most activities use a translucent
 * theme, and Android 8.0 (API 26) throws when a translucent activity requests a fixed orientation.
 * Activities are recreated on fold/unfold, so this re-evaluates on every posture change.
 */
fun Activity.lockPortraitOrientationOnPhones() {
    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.O) return
    requestedOrientation =
        if (isPhoneFormFactor()) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
}

/**
 * Uses the display's maximum window bounds rather than the current window configuration so a
 * tablet in split-screen or freeform mode is not misclassified as a phone.
 */
private fun Activity.isPhoneFormFactor(): Boolean {
    val smallestWidthDp =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            minOf(bounds.width(), bounds.height()) / resources.displayMetrics.density
        } else {
            resources.configuration.smallestScreenWidthDp.toFloat()
        }
    return smallestWidthDp < 600f
}

/**
 * Checks if the current device is a tablet based on screen size.
 * Tablets are typically devices with smallest screen width >= 600dp.
 */
@Composable
fun isTablet(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.smallestScreenWidthDp >= 600
}

/**
 * Checks if the device is in landscape orientation.
 */
@Composable
fun isLandscape(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
}

@Composable
fun rememberPhysicalKeyboardConnected(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var inputDeviceChangeVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(context) {
        val inputManager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        val listener =
            object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) {
                    inputDeviceChangeVersion++
                }

                override fun onInputDeviceRemoved(deviceId: Int) {
                    inputDeviceChangeVersion++
                }

                override fun onInputDeviceChanged(deviceId: Int) {
                    inputDeviceChangeVersion++
                }
            }

        inputManager?.registerInputDeviceListener(listener, null)
        onDispose {
            inputManager?.unregisterInputDeviceListener(listener)
        }
    }

    return remember(configuration, inputDeviceChangeVersion) {
        context.isPhysicalKeyboardConnected()
    }
}

/** The Apps Per Row range for the current window width. */
@Composable
fun currentAppColumnsRange(): AppColumnsRange = LocalConfiguration.current.appColumnsRange()

/** Apps per row from [appColumns] at the current window width. */
@Composable
fun getAppGridColumns(appColumns: AppColumns): Int = appColumns[currentAppColumnsRange()]

/**
 * Checks if the device is a tablet using Context.
 * Useful when not in a Composable context.
 */
fun isTablet(context: Context): Boolean {
    val configuration = context.resources.configuration
    return configuration.smallestScreenWidthDp >= 600
}

fun Context.isPhysicalKeyboardConnected(): Boolean =
    resources.configuration.hasAvailablePhysicalKeyboard() || hasAlphabeticPhysicalKeyboardInputDevice()

private fun Configuration.hasAvailablePhysicalKeyboard(): Boolean =
    keyboard != Configuration.KEYBOARD_NOKEYS &&
        hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO

private fun hasAlphabeticPhysicalKeyboardInputDevice(): Boolean =
    InputDevice.getDeviceIds().any { deviceId ->
        val device = InputDevice.getDevice(deviceId) ?: return@any false
        !device.isVirtual &&
            device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC &&
            (device.sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD
    }

/** [getAppGridColumns] for use outside composables. */
fun getAppGridColumns(context: Context, appColumns: AppColumns): Int =
    appColumns[context.resources.configuration.appColumnsRange()]

private fun Configuration.appColumnsRange(): AppColumnsRange =
    AppColumnsRange.forWindow(widthDp = screenWidthDp, smallestWidthDp = smallestScreenWidthDp)

/**
 * Checks whether the device is classified by Android as low-RAM.
 * Useful for reducing expensive search workloads on constrained devices.
 */
fun isLowRamDevice(context: Context): Boolean {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    return activityManager?.isLowRamDevice == true
}
