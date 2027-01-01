package com.tk.quicksearch.search.anniversary

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// Drawing for the New Year popup, on the same canvas as the anniversary cake: the year in big
// tilted digits, with fireworks going off above it.

internal const val NewYearNumber = "2027"

private const val NumberWidthFraction = 0.96f
private const val NumberBaselineY = 0.95f
private const val DigitTilt = 5f

/** A firework's center and reach as fractions of the canvas, and which of the colors it takes. */
private class Firework(val x: Float, val y: Float, val reach: Float, val color: Int)

private val Fireworks =
    listOf(
        Firework(x = 0.24f, y = 0.3f, reach = 0.23f, color = 0),
        Firework(x = 0.77f, y = 0.26f, reach = 0.25f, color = 2),
        Firework(x = 0.5f, y = 0.18f, reach = 0.2f, color = 1),
    )
private const val FireworkRays = 12

/**
 * [digits] side by side along the bottom of the canvas, scaled together to fill its width and
 * tilted in turn, each in the next of [colors].
 */
internal fun DrawScope.drawNewYearNumber(
    digits: List<TextLayoutResult>,
    colors: List<Color>,
) {
    val totalWidth = digits.sumOf { it.size.width }.toFloat()
    if (totalWidth <= 0f) return
    val fit = size.width * NumberWidthFraction / totalWidth
    val baseline = size.height * NumberBaselineY
    val left = (size.width - totalWidth) / 2f
    scale(fit, pivot = Offset(size.width / 2f, baseline)) {
        var x = left
        digits.forEachIndexed { index, digit ->
            val tilt = if (index % 2 == 0) -DigitTilt else DigitTilt
            rotate(tilt, pivot = Offset(x + digit.size.width / 2f, baseline)) {
                drawText(digit, color = colors[index % colors.size], topLeft = Offset(x, baseline - digit.firstBaseline))
            }
            x += digit.size.width
        }
    }
}

/**
 * Fireworks bursting in turn over [time] (0..1, one loop), faded by [alpha]. Each shoots out fast,
 * slows, then droops and fades.
 */
internal fun DrawScope.drawFireworks(
    colors: List<Color>,
    time: Float,
    alpha: Float,
) {
    if (alpha <= 0f) return
    val w = size.width
    Fireworks.forEachIndexed { index, firework ->
        // Whole cycles per loop, offset so that a stopped clock still shows each one mid-burst.
        val progress = (time * 2f + (index + 0.4f) / Fireworks.size) % 1f
        val spread = 1f - (1f - progress).pow(3)
        val fade = (1f - progress * progress) * alpha.coerceAtMost(1f)
        val color = colors[firework.color % colors.size]
        val center = Offset(w * firework.x, size.height * firework.y + progress * progress * w * 0.05f)
        repeat(FireworkRays) { ray ->
            val angle = (ray * 2.0 * PI / FireworkRays).toFloat()
            val direction = Offset(cos(angle), sin(angle))
            // Long and short rays alternate.
            val reach = w * firework.reach * spread * if (ray % 2 == 0) 1f else 0.62f
            drawLine(
                color = color.copy(alpha = fade),
                start = center + direction * (reach * (0.35f + 0.5f * progress)),
                end = center + direction * reach,
                strokeWidth = w * 0.014f,
                cap = StrokeCap.Round,
            )
        }
    }
}
