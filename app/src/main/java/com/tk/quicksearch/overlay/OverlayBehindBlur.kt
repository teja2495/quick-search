package com.tk.quicksearch.overlay

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.doOnAttach

/** Blur applied to the app behind the overlay, in dp. */
private const val BEHIND_BLUR_RADIUS_DP = 12

/**
 * Blurs the app behind the overlay's window (Android 12+), so the floating cards don't compete with
 * it. Android's cross-window blur comes first, then Samsung's own ([SamsungWindowBlur]) where One UI
 * keeps Android's off. The system can turn either off at any time (battery saver, some devices never
 * allow it), so [isActive] follows it and the overlay falls back to a heavier dim when both are off.
 */
internal class OverlayBehindBlur(private val activity: Activity) {
    private val active = mutableStateOf(false)
    val isActive: State<Boolean> get() = active

    private var requested = false
    private var samsungBlurView: View? = null
    private val sourceMonitor = OverlayBlurSourceMonitor(activity, ::update)

    private val radiusPx: Int
        get() = (BEHIND_BLUR_RADIUS_DP * activity.resources.displayMetrics.density).toInt()

    /** Turns the blur on or off for this window; call again whenever the overlay's mode changes. */
    fun setRequested(requested: Boolean) {
        this.requested = requested
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val window = activity.window
        window.attributes = window.attributes.apply { blurBehindRadius = if (requested) radiusPx else 0 }
        if (requested) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
        update()
    }

    fun register() = sourceMonitor.register()

    fun unregister() = sourceMonitor.unregister()

    private fun update() {
        val source = if (requested) currentOverlayBlurSource(activity) else OverlayBlurSource.NONE
        active.value = source != OverlayBlurSource.NONE
        if (source == OverlayBlurSource.SAMSUNG) showSamsungBlur() else hideSamsungBlur()
    }

    /**
     * Samsung's blur is the background of a full-screen view, which clears whatever is drawn below
     * it, so the view has to be the window's bottom one. Waiting for the window to attach makes sure
     * the content is already there to go beneath.
     */
    private fun showSamsungBlur() {
        if (samsungBlurView != null) return
        val blurView = View(activity).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        samsungBlurView = blurView
        activity.window.decorView.doOnAttach { decorView ->
            // Hidden again before the window was attached.
            if (samsungBlurView !== blurView) return@doOnAttach
            (decorView as ViewGroup).addView(
                blurView,
                0,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
            blurView.doOnAttach { if (!SamsungWindowBlur.apply(it, radiusPx)) it.post(::update) }
        }
    }

    private fun hideSamsungBlur() {
        val blurView = samsungBlurView ?: return
        samsungBlurView = null
        blurView.background = null
        (blurView.parent as? ViewGroup)?.removeView(blurView)
    }
}
