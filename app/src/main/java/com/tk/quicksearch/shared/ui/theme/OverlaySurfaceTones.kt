package com.tk.quicksearch.shared.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
    /** Dark mode's light-catching top edge on the cards; off on AMOLED's pure black cards. */
    val showTopEdgeHighlight: Boolean = true,
    /**
     * What the cards actually paint: [card] made slightly see-through so the dimmed app behind shows
     * a little. [card] itself stays opaque for contrast checks and the rows derived from it.
     */
    val cardFill: Color = card.copy(alpha = OVERLAY_CARD_FILL_ALPHA),
)

/** The overlay cards' opacity: a slight see-through over the dimmed app behind. AMOLED stays opaque. */
internal const val OVERLAY_CARD_FILL_ALPHA = 0.9f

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
    return remember(scheme, state.appTheme, state.deviceThemeEnabled, state.overlayThemeIntensity, amoled, isDarkMode) {
        when {
            amoled ->
                OverlaySurfaceTones(
                    card = Color.Black,
                    row = AppColors.AmoledCardBackground,
                    showTopEdgeHighlight = false,
                    cardFill = Color.Black,
                )
            state.deviceThemeEnabled ->
                OverlaySurfaceTones(
                    card = scheme.surfaceContainer,
                    row = if (isDarkMode) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest,
                )
            else -> themeTintedTones(state.appTheme, isDarkMode, state.overlayThemeIntensity)
        }
    }
}

private fun themeTintedTones(
    theme: AppTheme,
    isDarkMode: Boolean,
    intensity: Float,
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
    return OverlaySurfaceTones(card = card, row = row)
}
