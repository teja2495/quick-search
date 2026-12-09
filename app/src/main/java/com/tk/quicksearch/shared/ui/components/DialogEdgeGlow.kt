package com.tk.quicksearch.shared.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalAmoledPopupsActive

/** How far the glow reaches in from the edge. */
private val DialogEdgeGlowExtent = DesignTokens.SpacingMedium

/** Accent opacity right at the edge, eased out to nothing at [DialogEdgeGlowExtent]. */
private const val DialogEdgeGlowEdgeAlpha = 0.2f

/** Concentric strokes that approximate a blur; enough that no single ring reads as a line. */
private const val DialogEdgeGlowSteps = 16

private fun dialogEdgeGlowAlphaAt(distance: Float): Float {
    val remaining = 1f - distance
    return DialogEdgeGlowEdgeAlpha * remaining * remaining
}

/**
 * On AMOLED, dialogs and drawers are as black as the screen behind them, so a soft accent glow just
 * inside [shape]'s edge marks where they end. It is drawn inside, not outside, because dialog
 * windows and sheets clip anything past their bounds. Does nothing outside AMOLED.
 */
@Composable
fun Modifier.dialogEdgeGlow(shape: Shape): Modifier {
    if (!LocalAmoledPopupsActive.current) return this
    // Only the hue is taken; the rings set their own opacity.
    val glowColor = AppColors.Accent.copy(alpha = 1f)
    return this.then(dialogEdgeGlowModifier(glowColor, shape))
}

private fun dialogEdgeGlowModifier(color: Color, shape: Shape): Modifier =
    Modifier.drawWithCache {
        val outlinePath = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val extentPx = DialogEdgeGlowExtent.toPx()
        // Each ring covers everything within its reach, so the rings' opacities sum to the eased
        // falloff: strongest at the edge, fading inward without a visible line.
        val rings =
            (1..DialogEdgeGlowSteps).map { step ->
                val inner = (step - 1).toFloat() / DialogEdgeGlowSteps
                val outer = step.toFloat() / DialogEdgeGlowSteps
                Stroke(width = 2f * extentPx * outer) to
                    (dialogEdgeGlowAlphaAt(inner) - dialogEdgeGlowAlphaAt(outer))
            }
        onDrawWithContent {
            drawContent()
            clipPath(outlinePath) {
                rings.forEach { (stroke, alpha) ->
                    drawPath(path = outlinePath, color = color, alpha = alpha, style = stroke)
                }
            }
        }
    }
