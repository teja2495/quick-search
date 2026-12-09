package com.tk.quicksearch.overlay

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import com.tk.quicksearch.searchEngines.inline.drawCardGlow
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones

/** True inside the overlay's split layout, where the search bar and results float as cards. */
val LocalOverlayCards = staticCompositionLocalOf { false }

/**
 * The cards' material. Separation from the app behind comes from the overlay's dim (and blur), so
 * the cards themselves stay quiet: their fill is the overlay's card tone (OverlaySurfaceTones), with
 * a light-catching top edge in dark mode and a soft, wide shadow in light mode, where a white edge
 * doesn't show.
 */
private const val DARK_CARD_HIGHLIGHT_ALPHA = 0.16f
private val CardHighlightWidth = DesignTokens.BorderWidth
/** How far down the top-edge highlight fades out. */
private val CardHighlightFade = DesignTokens.Spacing40
private val LightCardShadowExtent = DesignTokens.SpacingXLarge
private val LightCardShadowOffsetY = DesignTokens.SpacingXSmall
private const val LIGHT_CARD_SHADOW_STRENGTH = 2f

/**
 * Makes this node one of the overlay's floating cards: it paints the card tone in [shape] at its own
 * bounds (so the fill follows size animations in the same frame), with the cards' finish. Taps on
 * the card's empty space are swallowed so they don't reach the dismiss-on-scrim handler. Does
 * nothing outside the overlay, or while [enabled] is false.
 */
@Composable
fun Modifier.overlayCard(
    shape: Shape,
    enabled: Boolean = true,
): Modifier {
    if (!enabled || !LocalOverlayCards.current) return this
    val tones = LocalOverlaySurfaceTones.current ?: return this
    val fill = tones.cardFill
    val isDark = LocalAppIsDarkTheme.current
    val showHighlight = isDark && tones.showTopEdgeHighlight
    return this
        .drawWithCache {
            val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            onDrawBehind {
                if (!isDark) drawCardShadow(outline)
                drawPath(outline, fill)
                if (showHighlight) clipPath(outline) { drawCardHighlight(outline) }
            }
        }
        // No semantics or ripple: the card's blank space has no action of its own.
        .pointerInput(Unit) { detectTapGestures { } }
}

private fun DrawScope.drawCardShadow(outline: Path) {
    translate(top = LightCardShadowOffsetY.toPx()) {
        drawCardGlow(outline, Color.Black, LightCardShadowExtent, LIGHT_CARD_SHADOW_STRENGTH)
    }
}

/** Dark mode only, and not on AMOLED's pure black cards. */
@Composable
private fun showOverlayCardHighlight(): Boolean =
    LocalAppIsDarkTheme.current && LocalOverlaySurfaceTones.current?.showTopEdgeHighlight != false

/** The light-catching top edge, drawn inside [outline] (the caller clips to it). */
private fun DrawScope.drawCardHighlight(outline: Path) {
    drawPath(
        path = outline,
        brush =
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = DARK_CARD_HIGHLIGHT_ALPHA),
                1f to Color.Transparent,
                startY = 0f,
                endY = CardHighlightFade.toPx(),
            ),
        // Centred on the edge and clipped to the card, so only its inner half shows.
        style = Stroke(width = CardHighlightWidth.toPx() * 2f),
    )
}

/**
 * True where [overlayCard] paints the card fill, so a card's own content (the search bar, the
 * compact engine card) must not paint the card tone again: stacking two translucent fills would
 * make that card read more opaque than the others.
 */
@Composable
internal fun overlayCardPaintsFill(): Boolean =
    LocalOverlayCards.current && LocalOverlaySurfaceTones.current != null

/**
 * The cards' top-edge highlight drawn over a node's own content, for a card that paints a fill of
 * its own, which would otherwise hide it.
 */
@Composable
internal fun Modifier.overlayCardHighlight(shape: Shape): Modifier {
    if (!showOverlayCardHighlight()) return this
    return drawWithCache {
        val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawWithContent {
            drawContent()
            clipPath(outline) { drawCardHighlight(outline) }
        }
    }
}

/** The overlay cards' finish on a single node drawn with [shape] (the pinned glance bubble). */
@Composable
internal fun Modifier.overlayCardFinish(shape: Shape): Modifier {
    val isDark = LocalAppIsDarkTheme.current
    val showHighlight = showOverlayCardHighlight()
    return drawWithCache {
        val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawWithContent {
            if (!isDark) drawCardShadow(outline)
            drawContent()
            if (showHighlight) clipPath(outline) { drawCardHighlight(outline) }
        }
    }
}
