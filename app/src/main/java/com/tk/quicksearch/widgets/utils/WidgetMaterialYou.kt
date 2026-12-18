package com.tk.quicksearch.widgets.utils

import android.content.Context
import android.os.Build
import androidx.annotation.ColorRes
import androidx.compose.ui.graphics.Color
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import kotlin.math.roundToInt
import androidx.glance.color.ColorProvider as DayNightColorProvider

/**
 * The Material You widget background: the neutral surface tone Google's own widgets use, light in
 * light mode and dark in dark mode, tinted by the wallpaper palette. Needs Android 12+.
 */
internal object WidgetMaterialYou {
    val isAvailable: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Opaque surface color for [isDark]; matches `res/color*-v31/quick_search_widget_device_primary*`. */
    fun surface(
        context: Context,
        isDark: Boolean,
    ): Color? {
        if (!isAvailable) return null
        return Color(
            context.getColor(
                if (isDark) android.R.color.system_neutral2_800 else android.R.color.system_neutral2_100,
            ),
        )
    }

    /**
     * The surface at [alpha] (rounded to 10% steps) as a resource, so the launcher itself switches it
     * with dark mode and picks up a new wallpaper palette without the widget redrawing.
     */
    @ColorRes
    fun surfaceColorRes(alpha: Float): Int =
        when ((alpha.coerceIn(0f, 1f) * 10f).roundToInt()) {
            0 -> R.color.quick_search_widget_device_primary_alpha_0
            1 -> R.color.quick_search_widget_device_primary_alpha_10
            2 -> R.color.quick_search_widget_device_primary_alpha_20
            3 -> R.color.quick_search_widget_device_primary_alpha_30
            4 -> R.color.quick_search_widget_device_primary_alpha_40
            5 -> R.color.quick_search_widget_device_primary_alpha_50
            6 -> R.color.quick_search_widget_device_primary_alpha_60
            7 -> R.color.quick_search_widget_device_primary_alpha_70
            8 -> R.color.quick_search_widget_device_primary_alpha_80
            9 -> R.color.quick_search_widget_device_primary_alpha_90
            else -> R.color.quick_search_widget_device_primary_alpha_100
        }

    /** Card background for [config]: the Material You surface when chosen, otherwise [day]/[night]. */
    fun backgroundProvider(
        config: WidgetPreferences,
        day: Color,
        night: Color,
    ): ColorProvider =
        if (config.usesMaterialYou) {
            ColorProvider(surfaceColorRes(config.backgroundAlpha))
        } else {
            DayNightColorProvider(day = day, night = night)
        }
}

/** Whether the Material You background is chosen and this device can show it. */
internal val WidgetPreferences.usesMaterialYou: Boolean
    get() = useDeviceThemeBackground && WidgetMaterialYou.isAvailable

/**
 * A new widget's starting background while the app uses Material You: the Device surface, light or
 * dark with the system, with automatic text and a matching border.
 */
internal fun WidgetPreferences.withMaterialYouBackground(): WidgetPreferences =
    copy(
        theme = WidgetTheme.SYSTEM,
        backgroundColor = null,
        useDeviceThemeBackground = true,
        textIconColorOverride = TextIconColorOverride.THEME,
        borderColorOption =
            if (borderColorOption == BorderColorOption.CUSTOM || borderColorOption == BorderColorOption.ACCENT) {
                borderColorOption
            } else {
                BorderColorOption.DEVICE_THEME
            },
    )
