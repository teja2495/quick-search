package com.tk.quicksearch.overlay

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import java.util.function.Consumer

/** Blur applied to the app behind the overlay, in dp. */
private const val BEHIND_BLUR_RADIUS_DP = 12

/**
 * Blurs the app behind the overlay's window (Android 12+), so the floating cards don't compete with
 * it. The system can turn cross-window blur off at any time (battery saver, some devices never allow
 * it), so [isActive] follows it and the overlay falls back to a heavier dim when it is off.
 */
internal class OverlayBehindBlur(private val activity: Activity) {
    private val active = mutableStateOf(false)
    val isActive: State<Boolean> get() = active

    private var requested = false
    private var listener: Consumer<Boolean>? = null

    /** Turns the blur on or off for this window; call again whenever the overlay's mode changes. */
    fun setRequested(requested: Boolean) {
        this.requested = requested
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val window = activity.window
        val radiusPx = (BEHIND_BLUR_RADIUS_DP * activity.resources.displayMetrics.density).toInt()
        window.attributes = window.attributes.apply { blurBehindRadius = if (requested) radiusPx else 0 }
        if (requested) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
        updateActive(activity.windowManager.isCrossWindowBlurEnabled)
    }

    fun register() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || listener != null) return
        registerListener()
    }

    fun unregister() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        listener?.let { activity.windowManager.removeCrossWindowBlurEnabledListener(it) }
        listener = null
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerListener() {
        val newListener = Consumer<Boolean> { updateActive(it) }
        listener = newListener
        activity.windowManager.addCrossWindowBlurEnabledListener(activity.mainExecutor, newListener)
    }

    private fun updateActive(systemAllowsBlur: Boolean) {
        active.value = requested && systemAllowsBlur
    }
}
