package com.tk.quicksearch.shared.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.tk.quicksearch.overlay.rememberMaxOverlayTransparency
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.search.core.SearchUiState

/**
 * The overlay's two surface levels, Material 3 style: [card] fills the floating cards (results
 * card, search bar, engine strip) and [row] fills the result rows and chips inside them, one tone
 * apart so they always separate. Both are neutrals with a hint of the theme's accent; the
 * colourful theme gradient stays on Home, where it is the background rather than a card.
 */
@Immutable
internal data class OverlaySurfaceTones(
    val card: Color,
    val row: Color,
    /** The user's Overlay Transparency as opacity. [card] and [row] stay opaque, for contrast checks. */
    val opacity: Float,
) {
    /** What the floating cards paint. */
    val cardFill: Color = fill(card)

    /**
     * What surfaces on a card paint: the lightest tint that turns [card] into [row]. A see-through
     * row tone would stack with the card's own fill and end up nearly solid.
     */
    val rowFill: Color = if (opacity >= 1f) row else tintOver(card, row)

    /** [tone] at the overlay's opacity, for a surface that sits straight on the dimmed app behind. */
    fun fill(tone: Color): Color = tone.copy(alpha = tone.alpha * opacity)
}

/** The least opaque color that gives [target] when drawn over an opaque [base]. */
internal fun tintOver(base: Color, target: Color): Color {
    fun neededAlpha(from: Float, to: Float): Float =
        when {
            to > from -> (to - from) / (1f - from)
            to < from -> (from - to) / from
            else -> 0f
        }
    val alpha =
        maxOf(
            neededAlpha(base.red, target.red),
            neededAlpha(base.green, target.green),
            neededAlpha(base.blue, target.blue),
        )
    if (alpha <= 0f) return Color.Transparent
    fun channel(from: Float, to: Float): Float = (from + (to - from) / alpha).coerceIn(0f, 1f)
    return Color(
        red = channel(base.red, target.red),
        green = channel(base.green, target.green),
        blue = channel(base.blue, target.blue),
        alpha = alpha,
    )
}

/** True for bottom chrome laid out on an overlay card rather than straight on the dimmed app. */
internal val LocalOnOverlayCard = staticCompositionLocalOf { false }

/** The overlay's surface tones; null outside the overlay, where cards follow the page background. */
internal val LocalOverlaySurfaceTones = staticCompositionLocalOf<OverlaySurfaceTones?> { null }

private val OverlayDarkNeutral = Color(0xFF1D1D20)
private val OverlayLightNeutral = Color(0xFFEDEDF0)

/**
 * How much of the theme accent tints the card surface at neutral theme intensity: the dark
 * primary in dark mode, the (light) primary container in light mode, which keeps the card light.
 */
private const val DARK_CARD_TINT = 0.18f
private const val LIGHT_CARD_TINT = 0.45f

/** How far a row steps away from its card: lighter in dark mode, towards white in light mode. */
private const val DARK_ROW_STEP = 0.08f
private const val LIGHT_ROW_STEP = 0.75f

@Composable
internal fun rememberOverlaySurfaceTones(
    state: SearchUiState,
    isDarkMode: Boolean,
): OverlaySurfaceTones {
    val scheme = MaterialTheme.colorScheme
    val amoled =
        isAmoledSurfaceTheme(
            amoledThemeEnabled = state.amoledThemeEnabled,
            theme = state.appTheme,
            isDarkMode = isDarkMode,
            deviceThemeEnabled = state.deviceThemeEnabled,
        )
    // AMOLED stays solid black.
    val maxTransparency = rememberMaxOverlayTransparency()
    val opacity = if (amoled) 1f else 1f - state.overlayTransparency.coerceAtMost(maxTransparency)
    return remember(scheme, state.appTheme, state.deviceThemeEnabled, state.overlayThemeIntensity, amoled, isDarkMode, opacity) {
        when {
            amoled ->
                OverlaySurfaceTones(
                    card = Color.Black,
                    row = AppColors.AmoledCardBackground,
                    opacity = opacity,
                )
            state.deviceThemeEnabled ->
                OverlaySurfaceTones(
                    card = scheme.surfaceContainer,
                    row = if (isDarkMode) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest,
                    opacity = opacity,
                )
            else -> themeTintedTones(state.appTheme, isDarkMode, state.overlayThemeIntensity, opacity)
        }
    }
}

private fun themeTintedTones(
    theme: AppTheme,
    isDarkMode: Boolean,
    intensity: Float,
    opacity: Float,
): OverlaySurfaceTones {
    val neutral = if (isDarkMode) OverlayDarkNeutral else OverlayLightNeutral
    // Mono stays a pure neutral; the theme intensity slider scales the tint (0.5 is the default).
    val tintScale = if (theme == AppTheme.MONOCHROME) 0f else (intensity.coerceIn(0f, 1f) * 2f).coerceAtMost(1.5f)
    val accent = ThemeColorRegistry.accent(theme)
    val card =
        if (isDarkMode) {
            lerp(neutral, accent.darkPrimary, DARK_CARD_TINT * tintScale)
        } else {
            lerp(neutral, accent.lightPrimaryContainer, LIGHT_CARD_TINT * tintScale)
        }
    val row =
        if (isDarkMode) lerp(card, Color.White, DARK_ROW_STEP) else lerp(card, Color.White, LIGHT_ROW_STEP)
    return OverlaySurfaceTones(card = card, row = row, opacity = opacity)
}
