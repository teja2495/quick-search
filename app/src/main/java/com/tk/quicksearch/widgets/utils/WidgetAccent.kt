package com.tk.quicksearch.widgets.utils

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import com.tk.quicksearch.search.core.AccentColorMode
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.data.preferences.BootstrapPreferences
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.shared.ui.theme.ThemeColorRegistry
import me.tatarka.google.material.palettes.CorePalette

/**
 * The accent the widgets' Accent option draws in: the same one the app shows. With a wallpaper or
 * custom image background that is the accent analysed from the image (or the custom accent); with
 * Material You, or when the app has no image accent, it is the system wallpaper palette (Android 12+).
 */
internal sealed interface WidgetAccent {
    /** Draws the accent shade that reads on a dark or light background. */
    fun color(
        context: Context,
        onDarkBackground: Boolean,
    ): Color

    /** The system wallpaper palette, read through resources so the launcher follows dark mode. */
    data object System : WidgetAccent {
        override fun color(
            context: Context,
            onDarkBackground: Boolean,
        ): Color = Color(ContextCompat.getColor(context, WidgetColorUtils.accentColorRes(onDarkBackground)))
    }

    /** An accent from [baseArgb], toned like the app's own image accent. */
    data class Fixed(
        val baseArgb: Int,
    ) : WidgetAccent {
        // Same palette as the app theme (Theme.kt), so the widget accent matches it exactly.
        @Suppress("DEPRECATION")
        private val palette by lazy { CorePalette.of(baseArgb).a1 }

        override fun color(
            context: Context,
            onDarkBackground: Boolean,
        ): Color =
            Color(
                palette.tone(
                    if (onDarkBackground) {
                        ThemeColorRegistry.MaterialYouPrimaryToneDark
                    } else {
                        ThemeColorRegistry.MaterialYouPrimaryToneLight
                    },
                ),
            )
    }

    companion object {
        /** The app's accent, or null when there is none to read (no image accent before Android 12). */
        fun resolve(context: Context): WidgetAccent? = resolveWithSource(context).first

        /**
         * Whether the app's accent comes from the wallpaper: the accent analysed from the wallpaper or
         * custom image, or the system wallpaper palette under Material You. False for a custom accent
         * or the fallback system palette, which new widgets then don't default to.
         */
        fun readsWallpaper(context: Context): Boolean = resolveWithSource(context).second

        private fun resolveWithSource(context: Context): Pair<WidgetAccent?, Boolean> {
            val prefs = UiPreferences(context)
            val systemAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            if (prefs.isDeviceThemeEnabled() && systemAvailable) return System to true
            val source = prefs.getBackgroundSource()
            if (source != BackgroundSource.THEME) {
                when (prefs.getAccentColorMode()) {
                    AccentColorMode.CUSTOM -> return Fixed(prefs.getCustomAccentColorArgb()) to false
                    AccentColorMode.FROM_WALLPAPER -> {
                        val saved = BootstrapPreferences.getBackgroundAppearance(context)
                        val matches =
                            saved != null &&
                                saved.backgroundSourceName == source.name &&
                                (
                                    source != BackgroundSource.CUSTOM_IMAGE ||
                                        saved.imageUri == prefs.getCustomImageUri()?.trim()
                                )
                        if (matches) return Fixed(saved.accentColorArgb) to true
                    }
                    AccentColorMode.NONE -> Unit
                }
            }
            return (if (systemAvailable) System else null) to false
        }
    }
}

/** The app's accent for the widget settings screen; null until read, or when there is none. */
internal val LocalWidgetAccent = androidx.compose.runtime.staticCompositionLocalOf<WidgetAccent?> { null }
