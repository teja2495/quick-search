package com.tk.quicksearch.widgets.mediaControlsWidget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import com.tk.quicksearch.widgets.utils.WidgetTheme
import com.tk.quicksearch.widgets.utils.usesMaterialYou

private const val LightColorLuminance = 0.5f
private const val ProminentCircleBorderAlpha = 0.35f
private const val ArtPlaceholderAlpha = 0.15f
private const val ArtPlaceholderIconAlpha = 0.7f
private const val SubtitleAlpha = 0.7f

/**
 * Media Controls colors from the chosen background and text/icon colors. Play/pause is a filled
 * circle in the content color, with its icon in whichever of black or white reads on it.
 */
internal data class MediaControlsColors(
    /** Background at full opacity; the transparency setting is applied where it is drawn. */
    val background: Color,
    val content: Color,
) {
    val playPauseCircle: Color get() = content
    val playPauseIcon: Color get() = if (content.luminance() > LightColorLuminance) Color.Black else Color.White
    val subtitle: Color get() = content.copy(alpha = SubtitleAlpha)
    val prominentCircleBorder: Color get() = content.copy(alpha = ProminentCircleBorderAlpha)
    val artPlaceholder: Color get() = content.copy(alpha = ArtPlaceholderAlpha)
    val artPlaceholderIcon: Color get() = content.copy(alpha = ArtPlaceholderIconAlpha)
}

/**
 * Colors for these settings. System and Material You are resolved for the current mode
 * ([isSystemDark]); the widget redraws when the system theme or wallpaper changes. Automatic text
 * is white or black, whichever reads on the background.
 */
internal fun WidgetPreferences.mediaControlsColors(
    context: Context,
    isSystemDark: Boolean,
): MediaControlsColors {
    val materialYouSurface = if (usesMaterialYou) WidgetMaterialYou.surface(context, isSystemDark) else null
    val background =
        materialYouSurface
            ?: backgroundColor?.let(::Color)
            ?: when (theme) {
                WidgetTheme.LIGHT -> Color.White
                WidgetTheme.DARK -> Color.Black
                WidgetTheme.SYSTEM -> if (isSystemDark) Color.Black else Color.White
            }
    val content =
        customTextIconColor?.let(::Color)
            ?: when (textIconColorOverride) {
                TextIconColorOverride.BLACK -> Color.Black
                TextIconColorOverride.WHITE -> Color.White
                TextIconColorOverride.THEME, TextIconColorOverride.ACCENT -> if (background.luminance() > LightColorLuminance) Color.Black else Color.White
            }
    return MediaControlsColors(background = background, content = content)
}
