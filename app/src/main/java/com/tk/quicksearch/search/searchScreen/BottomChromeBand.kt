package com.tk.quicksearch.search.searchScreen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import com.tk.quicksearch.searchEngines.extendToScreenEdges
import com.tk.quicksearch.searchEngines.engineStrip.compactTopDividerColor
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * The full-bleed surface of anything docked above the keyboard that isn't in a card: the compact
 * engine strip, the AI follow-up input, and the quick-action pills when they are on their own.
 */
@Composable
internal fun BottomChromeBand(
    showWallpaperBackground: Boolean,
    modifier: Modifier = Modifier,
    showTopDivider: Boolean = true,
    /** The content is floating cards of its own in the overlay, so the band draws nothing behind it. */
    contentFloats: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier =
            if (contentFloats) modifier else modifier.extendToScreenEdges().insetCardBackdrop(true, RectangleShape),
        color =
            if (contentFloats) {
                Color.Transparent
            } else {
                insetCardBackground(true, AppColors.getSearchEngineSectionBackground(showWallpaperBackground))
            },
        shape = RectangleShape,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (showTopDivider && !contentFloats) {
                HorizontalDivider(
                    color = compactTopDividerColor(showWallpaperBackground),
                    thickness = DesignTokens.BorderWidth,
                )
            }
            content()
        }
    }
}
