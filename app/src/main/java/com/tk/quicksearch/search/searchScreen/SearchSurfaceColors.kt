package com.tk.quicksearch.search.searchScreen

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.luminance
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones
import com.tk.quicksearch.shared.ui.theme.isAmoledPopupTheme
import com.tk.quicksearch.shared.ui.theme.isAmoledSurfaceTheme
import com.tk.quicksearch.shared.ui.theme.overlayThemeTints
import com.tk.quicksearch.shared.ui.theme.resolveSearchColorTheme

internal data class SearchSurfaceColors(
    val amoledSurfacesActive: Boolean,
    val amoledPopupsActive: Boolean,
    val searchColorTheme: com.tk.quicksearch.shared.ui.theme.SearchColorTheme?,
    val overlayTints: OverlayResultTints,
)

/** Card, divider, and action tints of result rows; null where the regular theme colors apply. */
internal data class OverlayResultTints(
    val cardColor: androidx.compose.ui.graphics.Color?,
    val dividerTint: androidx.compose.ui.graphics.Color?,
    val actionTint: androidx.compose.ui.graphics.Color?,
)

/**
 * Follows the theme it is called under, so content inside HomeTextContrastTheme resolves its own
 * instead of reusing the screen's.
 */
@Composable
internal fun rememberOverlayResultTints(state: SearchUiState): OverlayResultTints {
    val tints = overlayThemeTints(state, MaterialTheme.colorScheme.background.luminance() < 0.5f)
    return OverlayResultTints(
        cardColor = LocalOverlaySurfaceTones.current?.rowFill ?: tints.cardColor,
        dividerTint = tints.dividerTint,
        actionTint = tints.actionTint,
    )
}

@Composable
internal fun ProvideOverlayResultTints(tints: OverlayResultTints, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalOverlayResultCardColor provides tints.cardColor,
        LocalOverlayDividerColor provides tints.dividerTint,
        LocalOverlayActionColor provides tints.actionTint,
        content = content,
    )
}

@Composable
internal fun rememberSearchSurfaceColors(state: SearchUiState): SearchSurfaceColors {
    val isDarkMode = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val amoledSurfacesActive =
            isAmoledSurfaceTheme(
                    amoledThemeEnabled = state.amoledThemeEnabled,
                    theme = state.appTheme,
                    isDarkMode = isDarkMode,
                    deviceThemeEnabled = state.deviceThemeEnabled,
                    backgroundSource = state.backgroundSource,
            )
    val amoledPopupsActive =
            isAmoledPopupTheme(
                    amoledThemeEnabled = state.amoledThemeEnabled,
                    isDarkMode = isDarkMode,
                    deviceThemeEnabled = state.deviceThemeEnabled,
            )
    val searchColorTheme =
            if (state.deviceThemeEnabled) {
                null
            } else {
                resolveSearchColorTheme(
                        theme = state.appTheme,
                        backgroundSource = state.backgroundSource,
                        isDarkMode = isDarkMode,
                        intensity = state.overlayThemeIntensity,
                        amoledThemeEnabled = state.amoledThemeEnabled,
                )
            }
    return SearchSurfaceColors(
        amoledSurfacesActive,
        amoledPopupsActive,
        searchColorTheme,
        rememberOverlayResultTints(state),
    )
}
