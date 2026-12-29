package com.tk.quicksearch.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.core.content.ContextCompat
import java.util.function.Consumer

/** What can blur the app behind the overlay right now, in order of preference. */
internal enum class OverlayBlurSource { ANDROID, SAMSUNG, NONE }

/** One UI's "Reduce transparency and blur". */
private const val REDUCE_TRANSPARENCY_SETTING = "accessibility_reduce_transparency"

internal fun resolveOverlayBlurSource(
    androidBlurEnabled: Boolean,
    samsungBlurSupported: Boolean,
    samsungBlurPaused: Boolean,
): OverlayBlurSource =
    when {
        androidBlurEnabled -> OverlayBlurSource.ANDROID
        samsungBlurSupported && !samsungBlurPaused -> OverlayBlurSource.SAMSUNG
        else -> OverlayBlurSource.NONE
    }

internal fun currentOverlayBlurSource(context: Context): OverlayBlurSource {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return OverlayBlurSource.NONE
    val androidBlurEnabled =
        context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    val samsungBlurSupported = !androidBlurEnabled && SamsungWindowBlur.isSupported
    return resolveOverlayBlurSource(
        androidBlurEnabled = androidBlurEnabled,
        samsungBlurSupported = samsungBlurSupported,
        samsungBlurPaused = samsungBlurSupported && isSamsungBlurPaused(context),
    )
}

/** Samsung's blur doesn't report its state, so follow the settings that turn One UI's own blur off. */
private fun isSamsungBlurPaused(context: Context): Boolean {
    if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return true
    val resolver = context.contentResolver
    // Depending on the One UI version the setting is global or system, and may not be readable.
    return runCatching { Settings.Global.getInt(resolver, REDUCE_TRANSPARENCY_SETTING, 0) == 1 }.getOrDefault(false) ||
        runCatching { Settings.System.getInt(resolver, REDUCE_TRANSPARENCY_SETTING, 0) == 1 }.getOrDefault(false)
}

/** Calls [onChange] on the main thread whenever [currentOverlayBlurSource] may have changed. */
internal class OverlayBlurSourceMonitor(
    private val context: Context,
    private val onChange: () -> Unit,
) {
    private var androidListener: Consumer<Boolean>? = null
    private var powerSaveReceiver: BroadcastReceiver? = null
    private var settingObserver: ContentObserver? = null

    fun register() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || androidListener != null) return
        val listener = Consumer<Boolean> { onChange() }
        androidListener = listener
        context.getSystemService(WindowManager::class.java)
            .addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
        if (SamsungWindowBlur.isSupported) registerSamsung()
    }

    fun unregister() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        androidListener?.let {
            context.getSystemService(WindowManager::class.java).removeCrossWindowBlurEnabledListener(it)
        }
        androidListener = null
        powerSaveReceiver?.let(context::unregisterReceiver)
        powerSaveReceiver = null
        settingObserver?.let(context.contentResolver::unregisterContentObserver)
        settingObserver = null
    }

    private fun registerSamsung() {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = onChange()
            }
        powerSaveReceiver = receiver
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = this@OverlayBlurSourceMonitor.onChange()
            }
        settingObserver = observer
        val resolver = context.contentResolver
        resolver.registerContentObserver(Settings.Global.getUriFor(REDUCE_TRANSPARENCY_SETTING), false, observer)
        resolver.registerContentObserver(Settings.System.getUriFor(REDUCE_TRANSPARENCY_SETTING), false, observer)
    }
}
