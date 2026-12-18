package com.tk.quicksearch.widgets.utils

import androidx.annotation.ColorRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.widgets.utils.BorderColorOption

/**
 * Utility functions for widget color calculations.
 * Shared between widget rendering and preview.
 */
object WidgetColorUtils {
    /**
     * Threshold alpha value above which we use dark grey text on white backgrounds.
     */
    private const val ALPHA_THRESHOLD = 0.6f

    fun getBackgroundColor(
        backgroundColorIsWhite: Boolean,
        backgroundAlpha: Float,
    ): Color {
        val baseColor =
            if (backgroundColorIsWhite) {
                AppColors.WidgetBackgroundLight
            } else {
                AppColors.WidgetBackgroundDark
            }
        return baseColor.copy(alpha = backgroundAlpha)
    }

    fun getBackgroundColor(
        theme: WidgetTheme,
        backgroundAlpha: Float,
    ): Color {
        val isWhite =
            when (theme) {
                WidgetTheme.LIGHT -> true

                // white background
                WidgetTheme.DARK -> false

                // dark grey/black background
                WidgetTheme.SYSTEM -> false // default to dark for now (could be made dynamic later)
            }
        return getBackgroundColor(isWhite, backgroundAlpha)
    }

    /**
     * Calculates the border color with alpha applied.
     * Resolves the final color based on the [borderColorOption]:
     * - WHITE: pure white
     * - BLACK: pure black
     * - CUSTOM: the ARGB value stored in [borderColor]
     * - ACCENT: [accentColor], the wallpaper accent shade resolved by the caller
     */
    fun getBorderColor(
        borderColor: Int,
        borderAlpha: Float,
        effectiveTheme: WidgetTheme = WidgetTheme.DARK,
        borderColorOption: BorderColorOption = BorderColorOption.BLACK,
        accentColor: Color? = null,
    ): Color {
        // Keep some transparency even if the user picks a fully opaque border.
        val appliedAlpha = borderAlpha.coerceAtMost(0.4f)
        val base = when (borderColorOption) {
            BorderColorOption.DEVICE_THEME ->
                if (effectiveTheme == WidgetTheme.DARK) AppColors.WidgetBorder else AppColors.WidgetBorderDefault
            BorderColorOption.WHITE -> AppColors.WidgetBorder
            BorderColorOption.BLACK -> AppColors.WidgetBorderDefault
            BorderColorOption.CUSTOM -> Color(borderColor)
            BorderColorOption.ACCENT ->
                accentColor
                    ?: if (effectiveTheme == WidgetTheme.DARK) AppColors.WidgetBorder else AppColors.WidgetBorderDefault
        }
        return base.copy(alpha = appliedAlpha)
    }

    /**
     * Text and icons remain fully opaque (no transparency).
     */
    fun getTextIconColor(
        textIconColorIsWhite: Boolean,
        backgroundAlpha: Float,
    ): Color {
        val base =
            if (textIconColorIsWhite) {
                AppColors.WidgetTextLight
            } else {
                if (backgroundAlpha > ALPHA_THRESHOLD) {
                    AppColors.WidgetTextDarkGrey
                } else {
                    AppColors.WidgetTextDark
                }
            }
        return base
    }

    fun getTextIconColor(
        theme: WidgetTheme,
        backgroundAlpha: Float,
        textIconColorOverride: TextIconColorOverride,
        customBackgroundColor: Color? = null,
        isSystemInDarkTheme: Boolean = false,
    ): Color {
        val isWhite =
            when (textIconColorOverride) {
                TextIconColorOverride.WHITE -> {
                    true
                }

                // white text/icons
                TextIconColorOverride.BLACK -> {
                    false
                }

                // black text/icons
                // Accent picks its light or dark shade the way the theme picks white or black;
                // callers swap in the accent with [accentColorRes].
                TextIconColorOverride.THEME, TextIconColorOverride.ACCENT -> { // follow theme
                    if (customBackgroundColor != null) {
                        customBackgroundColor.luminance() < 0.5f
                    } else {
                        val effectiveTheme =
                            when (theme) {
                                WidgetTheme.SYSTEM -> if (isSystemInDarkTheme) WidgetTheme.DARK else WidgetTheme.LIGHT
                                else -> theme
                            }
                        effectiveTheme == WidgetTheme.DARK // dark theme uses white text, light theme uses black
                    }
                }
            }
        return getTextIconColor(isWhite, backgroundAlpha)
    }

    /**
     * Accent color for the search bar's search icon: Material 3 primary, from the wallpaper on
     * Android 12+. It switches with the system when [followsSystem]; otherwise its shade sits
     * against [textIconColor], the lighter accent beside light text and the darker beside dark.
     */
    @ColorRes
    fun searchIconAccentColorRes(
        textIconColor: Color,
        followsSystem: Boolean,
    ): Int =
        if (followsSystem) {
            R.color.quick_search_widget_search_accent
        } else {
            accentColorRes(onDarkBackground = textIconColor.luminance() > 0.5f)
        }

    /** The wallpaper accent shade that reads on a dark or light background. */
    @ColorRes
    fun accentColorRes(onDarkBackground: Boolean): Int =
        if (onDarkBackground) {
            R.color.quick_search_widget_search_accent_on_dark
        } else {
            R.color.quick_search_widget_search_accent_on_light
        }
}
