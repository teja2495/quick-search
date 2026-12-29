package com.tk.quicksearch.overlay

import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import kotlin.math.roundToInt

/** Without blur the sharp app behind shows through the cards, so past this their text gets hard to read. */
private const val MAX_TRANSPARENCY_WITHOUT_BLUR = 0.5f
private const val TRANSPARENCY_STEP = 0.05f

/**
 * The highest Overlay Transparency this device can use right now: all of it where the app behind the
 * overlay can be blurred, by Android or by Samsung's own blur, half where it can't (before Android 12,
 * devices without window blur, battery saver). The saved setting is left alone, so it applies again
 * once blur is back.
 */
@Composable
internal fun rememberMaxOverlayTransparency(): Float =
    if (rememberOverlayBlurSource() == OverlayBlurSource.NONE) MAX_TRANSPARENCY_WITHOUT_BLUR else 1f

/**
 * The note shown above the Overlay Transparency slider on devices that can't blur behind the
 * overlay; null where they can. Battery saver (and One UI's "Reduce transparency and blur") turns blur
 * off on devices that do support it, so the lower limit it brings isn't blamed on the device.
 */
@Composable
internal fun overlayBlurUnsupportedNote(maxTransparency: Float): String? {
    if (maxTransparency >= 1f) return null
    val blurPaused =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (
                SamsungWindowBlur.isSupported ||
                    LocalContext.current.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
            )
    return if (blurPaused) null else stringResource(R.string.settings_overlay_transparency_no_blur)
}

/** Slider steps that keep 5% stops between 0 and [maxTransparency]. */
internal fun overlayTransparencySteps(maxTransparency: Float): Int =
    (maxTransparency / TRANSPARENCY_STEP).roundToInt() - 1

@Composable
private fun rememberOverlayBlurSource(): OverlayBlurSource {
    val context = LocalContext.current
    // Read here so a Samsung blur that fails brings the limit back.
    val samsungBlurSupported = SamsungWindowBlur.isSupported
    var source by remember(context, samsungBlurSupported) { mutableStateOf(currentOverlayBlurSource(context)) }
    DisposableEffect(context, samsungBlurSupported) {
        val monitor = OverlayBlurSourceMonitor(context) { source = currentOverlayBlurSource(context) }
        monitor.register()
        onDispose { monitor.unregister() }
    }
    return source
}
