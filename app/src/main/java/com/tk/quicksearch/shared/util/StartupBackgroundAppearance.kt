package com.tk.quicksearch.shared.util

import android.content.Context
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.data.preferences.BootstrapPreferences
import com.tk.quicksearch.search.data.preferences.BootstrapPreferences.SavedBackgroundAppearance
import com.tk.quicksearch.widgets.utils.requestAccentWidgetsRefresh

/**
 * The last analysed background appearance (accent colour and darkness), kept across process deaths
 * so a cold start draws its final accent and system bar colours on the first frame. Analysing the
 * image again still runs after launch and replaces the value only when the background changed.
 */
object StartupBackgroundAppearance {
    @Volatile private var loaded = false
    @Volatile private var saved: SavedBackgroundAppearance? = null

    /** Reads the saved value once per process, from the startup snapshot path. */
    fun load(context: Context) {
        if (loaded) return
        saved = BootstrapPreferences.getBackgroundAppearance(context)
        loaded = true
    }

    /** The saved appearance for this background, from memory only; never touches disk. */
    fun peek(
        backgroundSource: BackgroundSource,
        customImageUri: String?,
    ): ImageAppearance? {
        val current = saved ?: return null
        if (current.backgroundSourceName != backgroundSource.name) return null
        if (backgroundSource == BackgroundSource.CUSTOM_IMAGE && current.imageUri != customImageUri?.trim()) return null
        if (backgroundSource == BackgroundSource.THEME) return null
        return ImageAppearance(isDark = current.isDark, accentColorArgb = current.accentColorArgb)
    }

    /** Records a freshly analysed appearance; writes only when it differs from the saved one. */
    fun record(
        context: Context,
        backgroundSource: BackgroundSource,
        customImageUri: String?,
        appearance: ImageAppearance?,
    ) {
        if (appearance == null || backgroundSource == BackgroundSource.THEME) return
        val next =
            SavedBackgroundAppearance(
                backgroundSourceName = backgroundSource.name,
                imageUri = customImageUri?.trim()?.takeIf { backgroundSource == BackgroundSource.CUSTOM_IMAGE },
                isDark = appearance.isDark,
                accentColorArgb = appearance.accentColorArgb,
            )
        if (loaded && next == saved) return
        saved = next
        loaded = true
        BootstrapPreferences.setBackgroundAppearance(context, next)
        // The widgets' Accent option draws in this accent.
        requestAccentWidgetsRefresh(context)
    }
}
