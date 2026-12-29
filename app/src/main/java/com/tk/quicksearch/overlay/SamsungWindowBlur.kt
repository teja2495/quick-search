package com.tk.quicksearch.overlay

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.reflect.Constructor
import java.lang.reflect.Method

/**
 * Samsung's own blur of whatever is behind a view's window. One UI reports Android's cross-window
 * blur as off even on phones that can blur, and uses `View.semSetBlurInfo` for its own panels.
 *
 * It isn't in the Android SDK, so it is looked up by reflection. A missing method or a failed call
 * turns it off for the rest of the process, and the overlay falls back to its heavier dim.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
internal object SamsungWindowBlur {
    private const val TAG = "SamsungWindowBlur"

    /** `SemBlurInfo.BLUR_MODE_WINDOW`. */
    private const val BLUR_MODE_WINDOW = 0

    /** What One UI checks before blurring; on models without it the call only logs an error. */
    private const val WINDOW_BLUR_FEATURE =
        "SEC_FLOATING_FEATURE_GRAPHICS_SUPPORT_3D_SURFACE_TRANSITION_FLAG"

    private class Api(
        val newBuilder: Constructor<*>,
        val setRadius: Method,
        val setBackgroundColor: Method,
        val build: Method,
        val setBlurInfo: Method,
    )

    private val api: Api? by lazy { if (isSamsungWithWindowBlur()) loadApi() else null }

    /** Compose state, so the transparency limit returns if the blur turns out not to work. */
    private var failed by mutableStateOf(false)

    /** Whether this device has the blur, even if a system setting has it paused right now. */
    val isSupported: Boolean
        get() = !failed && api != null

    /**
     * Blurs what is behind [view]'s window, within the view's bounds. Replaces the view's
     * background. The view must be attached. Returns false if the blur could not be applied.
     */
    fun apply(view: View, radiusPx: Int): Boolean {
        val api = api?.takeUnless { failed } ?: return false
        val applied =
            runCatching {
                val builder = api.newBuilder.newInstance(BLUR_MODE_WINDOW)
                api.setRadius.invoke(builder, radiusPx)
                api.setBackgroundColor.invoke(builder, Color.TRANSPARENT)
                api.setBlurInfo.invoke(view, api.build.invoke(builder))
                // One UI draws the blur as the view's background, so none means it was ignored.
                view.background != null
            }.onFailure { Log.w(TAG, "Blur failed", it) }.getOrDefault(false)
        if (!applied) failed = true
        return applied
    }

    private fun isSamsungWithWindowBlur(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        if (!Build.MANUFACTURER.equals("samsung", ignoreCase = true)) return false
        return runCatching {
            val features = Class.forName("com.samsung.android.feature.SemFloatingFeature")
            val instance = features.getMethod("getInstance").invoke(null)
            features.getMethod("getBoolean", String::class.java).invoke(instance, WINDOW_BLUR_FEATURE) == true
        }.getOrDefault(false)
    }

    private fun loadApi(): Api? =
        runCatching {
            val int = Int::class.javaPrimitiveType!!
            val info = Class.forName("android.view.SemBlurInfo")
            val builder = Class.forName("android.view.SemBlurInfo\$Builder")
            Api(
                newBuilder = builder.getConstructor(int),
                setRadius = builder.samsungMethod("setRadius", int),
                setBackgroundColor = builder.samsungMethod("setBackgroundColor", int),
                build = builder.samsungMethod("build"),
                setBlurInfo = View::class.java.samsungMethod("semSetBlurInfo", info),
            )
        }.onFailure { Log.w(TAG, "Blur unavailable", it) }.getOrNull()

    /** Some One UI versions only have the method under a `hidden_` name. */
    private fun Class<*>.samsungMethod(name: String, vararg types: Class<*>): Method =
        runCatching { getMethod(name, *types) }.getOrElse {
            getDeclaredMethod("hidden_$name", *types).apply { isAccessible = true }
        }
}
