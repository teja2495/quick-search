package com.tk.quicksearch.overlay

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.searchEngines.engineStrip.drawCardGlow
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import androidx.compose.ui.util.lerp
import com.tk.quicksearch.search.searchScreen.LocalInsetCardSolidFraction
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones

/** True inside the overlay's split layout, where the search bar and results float as cards. */
val LocalOverlayCards = staticCompositionLocalOf { false }

/**
 * One overlay card outline from the user's style: [width] 0 draws none, and a null [color] is the
 * accent, kept faint.
 */
data class OverlayCardBorder(
    val width: Dp = DesignTokens.BorderWidth,
    val color: Color? = null,
)

/**
 * The overlay cards' outlines: [chrome] for the search bar and the compact engine card or pill
 * (SearchBarStyle), [results] for the results card and the pinned glance bubble (ResultCardStyle).
 */
data class OverlayCardBorders(
    val chrome: OverlayCardBorder = OverlayCardBorder(),
    val results: OverlayCardBorder = OverlayCardBorder(),
)

val LocalOverlayCardBorders = staticCompositionLocalOf { OverlayCardBorders() }

/**
 * The cards' material. Separation from the app behind comes from the overlay's dim (and blur), so
 * the cards themselves stay quiet: their fill is the overlay's card tone (OverlaySurfaceTones), with
 * a faint accent outline (the user's border style) and, in light mode, a soft, wide shadow.
 */
private val LightCardShadowExtent = DesignTokens.SpacingXLarge
private val LightCardShadowOffsetY = DesignTokens.SpacingXSmall
private const val LIGHT_CARD_SHADOW_STRENGTH = 2f

/**
 * Makes this node one of the overlay's floating cards: it paints the card tone in [shape] at its own
 * bounds (so the fill follows size animations in the same frame), with the cards' finish. Taps on
 * the card's empty space are swallowed so they don't reach the dismiss-on-scrim handler. Does
 * nothing outside the overlay, or while [enabled] is false. [tone] replaces the card
 * tone (the search bar's custom color). Every card takes the user's Overlay Transparency.
 */
@Composable
fun Modifier.overlayCard(
    shape: Shape,
    enabled: Boolean = true,
    tone: Color? = null,
    border: OverlayCardBorder = LocalOverlayCardBorders.current.chrome,
): Modifier {
    if (!enabled || !LocalOverlayCards.current) return this
    val tones = LocalOverlaySurfaceTones.current ?: return this
    val fill = tone?.let(tones::fill) ?: tones.cardFill
    val isDark = LocalAppIsDarkTheme.current
    val showHighlight = border.width > 0.dp
    val color = border.resolvedColor()
    // Docked onto the opaque number pad, the card turns opaque too so the two match.
    val solidFraction = LocalInsetCardSolidFraction.current
    return this
        .drawWithCache {
            val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            // The outline goes over the content, so a card's own fill never covers or doubles it.
            onDrawWithContent {
                if (!isDark) drawCardShadow(outline)
                drawPath(outline, fill.copy(alpha = lerp(fill.alpha, 1f, solidFraction?.value ?: 0f)))
                drawContent()
                if (showHighlight) clipPath(outline) { drawCardHighlight(outline, color, border.width) }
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

@Composable
private fun OverlayCardBorder.resolvedColor(): Color = color ?: AppColors.Accent.copy(alpha = AppColors.TintStrongAlpha)

/** The accent outline, drawn inside [outline] (the caller clips to it). */
private fun DrawScope.drawCardHighlight(outline: Path, color: Color, width: Dp) {
    drawPath(
        path = outline,
        color = color,
        // Centred on the edge and clipped to the card, so only its inner half shows.
        style = Stroke(width = width.toPx() * 2f),
    )
}

/** The overlay cards' finish on a single node drawn with [shape] (the pinned glance bubble). */
@Composable
internal fun Modifier.overlayCardFinish(shape: Shape, border: OverlayCardBorder): Modifier {
    val isDark = LocalAppIsDarkTheme.current
    val showHighlight = border.width > 0.dp
    val color = border.resolvedColor()
    return drawWithCache {
        val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawWithContent {
            if (!isDark) drawCardShadow(outline)
            drawContent()
            if (showHighlight) clipPath(outline) { drawCardHighlight(outline, color, border.width) }
        }
    }
}

/** The search bar style's outline on the overlay's chrome cards. */
fun com.tk.quicksearch.search.core.SearchBarStyle.overlayBorder(): OverlayCardBorder =
    OverlayCardBorder(borderWidthDp.dp, borderColorArgb?.let { Color(it) })

/** The result card style's outline on the overlay's results card. */
fun com.tk.quicksearch.search.core.ResultCardStyle.overlayBorder(): OverlayCardBorder =
    OverlayCardBorder(borderWidthDp.dp, borderColorArgb?.let { Color(it) })
