package com.tk.quicksearch.search.anniversary

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Drawing for the anniversary popup: a two-tier cake with a number-one candle, and the
// confetti around it.

internal val CakeWidth = 176.dp
internal val CakeHeight = 156.dp
internal val CelebrationTopPadding = DesignTokens.Spacing40

// Cake layout, as fractions of the cake's width (x) and height (y).
private const val FlameTipY = 0.0f
private const val FlameBaseY = 0.13f
private const val CandleTopY = 0.15f
private const val TopTierY = 0.42f
private const val BottomTierY = 0.64f
private const val PlateY = 0.94f
private const val TierShadeFraction = 0.18f

internal class CakeColors(
    val topTier: Color,
    val bottomTier: Color,
    val frosting: Color,
    val topSprinkles: Color,
    val bottomSprinkles: List<Color>,
    val plate: Color,
    val candle: Color,
    val candleStripe: Color,
    val wick: Color,
    val smoke: Color,
)

/**
 * The candle flame's state for one frame: [lit] grows it from nothing when the candle lights,
 * [flicker] and [sway] keep it alive, [spark] (0..1) is the ignition flash, [glow] scales the
 * halo around it, and [smoke] (0..1) is the wisp rising after it is blown out; 0 or 1 draws none.
 */
internal class CandleFlame(
    val lit: Float,
    val flicker: Float,
    val sway: Float,
    val spark: Float,
    val glow: Float,
    val smoke: Float = 0f,
)

/** Whether [point], in the cake canvas of [size], is on the candle's flame or wick top. */
internal fun isOnCandleFlame(point: Offset, size: Size): Boolean =
    abs(point.x - size.width * WickX) < size.width * 0.15f && point.y < size.height * 0.32f

private const val WickX = 0.5025f
private const val SmokePuffs = 7

/** The cake, filling the canvas, with its candle burning as [flame] says. */
internal fun DrawScope.drawCake(
    colors: CakeColors,
    flame: CandleFlame,
) {
    val w = size.width
    val h = size.height
    drawRoundRect(
        color = colors.plate,
        topLeft = Offset(w * 0.06f, h * PlateY),
        size = Size(w * 0.88f, h * 0.022f),
        cornerRadius = CornerRadius(h * 0.011f),
    )
    drawTier(
        body = colors.bottomTier,
        frosting = colors.frosting,
        sprinkles = colors.bottomSprinkles,
        left = 0.1f,
        right = 0.9f,
        top = BottomTierY,
        bottom = PlateY,
    )
    drawTier(
        body = colors.topTier,
        frosting = colors.frosting,
        sprinkles = listOf(colors.topSprinkles),
        left = 0.24f,
        right = 0.76f,
        top = TopTierY,
        bottom = BottomTierY,
    )
    drawNumberOneCandle(colors)
    drawFlame(flame)
    drawSmoke(flame.smoke, colors.smoke)
}

/** One tier: the body with a shaded right edge, a frosting band with round drips, and sprinkles. */
private fun DrawScope.drawTier(
    body: Color,
    frosting: Color,
    sprinkles: List<Color>,
    left: Float,
    right: Float,
    top: Float,
    bottom: Float,
) {
    val w = size.width
    val h = size.height
    val x = w * left
    val tierWidth = w * (right - left)
    val y = h * top
    val tierHeight = h * (bottom - top)
    val corner = CornerRadius(w * 0.05f)
    val tierPath = Path().apply { addRoundRect(RoundRect(x, y, x + tierWidth, y + tierHeight, corner)) }
    drawPath(tierPath, body)
    clipPath(tierPath) {
        drawRect(
            color = Color.Black.copy(alpha = AppColors.TintLightAlpha),
            topLeft = Offset(x + tierWidth * (1f - TierShadeFraction), y),
            size = Size(tierWidth * TierShadeFraction, tierHeight),
        )
    }
    val bandHeight = tierHeight * 0.28f
    drawRoundRect(frosting, Offset(x, y), Size(tierWidth, bandHeight), corner)
    val dripCount = 5
    val dripRadius = tierWidth / (dripCount * 2.5f)
    repeat(dripCount) { i ->
        val cx = x + tierWidth * (i + 0.5f) / dripCount
        val drop = if (i % 2 == 0) 1.2f else 0.8f
        drawCircle(frosting, radius = dripRadius, center = Offset(cx, y + bandHeight + dripRadius * (drop - 1f)))
    }
    val sprinkleCount = 5
    repeat(sprinkleCount) { i ->
        val sx = x + tierWidth * (i + 0.6f) / (sprinkleCount + 0.4f)
        val sy = y + bandHeight + (tierHeight - bandHeight) * (if (i % 2 == 0) 0.55f else 0.78f)
        drawCircle(sprinkles[i % sprinkles.size], radius = w * 0.012f, center = Offset(sx, sy))
    }
}

/** A number-one shaped candle standing on the top tier, with two light stripes and a wick. */
private fun DrawScope.drawNumberOneCandle(colors: CakeColors) {
    val w = size.width
    val h = size.height
    val stemLeft = w * 0.47f
    val stemRight = w * 0.535f
    val top = h * CandleTopY
    val bottom = h * TopTierY
    val one =
        Path().apply {
            moveTo(stemLeft, top)
            lineTo(stemRight, top)
            lineTo(stemRight, bottom)
            lineTo(stemLeft, bottom)
            lineTo(stemLeft, top + h * 0.075f)
            // The "1"'s flag, sloping down to the left.
            lineTo(w * 0.425f, top + h * 0.1f)
            lineTo(w * 0.415f, top + h * 0.055f)
            close()
        }
    drawPath(one, colors.candle)
    clipPath(one) {
        listOf(0.45f, 0.7f).forEach { fraction ->
            val y = top + (bottom - top) * fraction
            drawRect(
                color = colors.candleStripe.copy(alpha = AppColors.ContentMutedAlpha),
                topLeft = Offset(stemLeft, y),
                size = Size(stemRight - stemLeft, h * 0.018f),
            )
        }
    }
    drawLine(
        color = colors.wick,
        start = Offset(w * 0.5025f, top),
        end = Offset(w * 0.5025f, h * FlameBaseY),
        strokeWidth = w * 0.01f,
    )
}

/**
 * The candle flame: a glowing halo, then a teardrop growing from its base that leans with the
 * sway, and the ignition spark's rays while it lights.
 */
private fun DrawScope.drawFlame(flame: CandleFlame) {
    val w = size.width
    val h = size.height
    val base = Offset(w * 0.5025f, h * FlameBaseY)
    val flameHeight = h * (FlameBaseY - FlameTipY)
    if (flame.spark > 0f && flame.spark < 1f) {
        // Rays fly out from the wick and fade as the flame takes over.
        val reach = flameHeight * (0.4f + flame.spark * 1.3f)
        val rayAlpha = 1f - flame.spark
        repeat(SparkRays) { i ->
            val angle = (i * 2.0 * PI / SparkRays - PI / 2).toFloat()
            val direction = Offset(cos(angle), sin(angle))
            drawLine(
                color = AppColors.CelebrationFlame.copy(alpha = rayAlpha),
                start = base + direction * (reach * 0.55f),
                end = base + direction * reach,
                strokeWidth = w * 0.012f,
                cap = StrokeCap.Round,
            )
        }
    }
    val scale = flame.lit * flame.flicker
    if (scale <= 0f) return
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        AppColors.CelebrationFlame.copy(alpha = AppColors.TintLightAlpha * 2f * flame.lit),
                        AppColors.CelebrationFlame.copy(alpha = 0f),
                    ),
                center = Offset(base.x, base.y - flameHeight * 0.45f),
                radius = flameHeight * 1.7f * flame.glow,
            ),
        radius = flameHeight * 1.7f * flame.glow,
        center = Offset(base.x, base.y - flameHeight * 0.45f),
    )
    rotate(flame.sway, pivot = base) {
        scale(scale, pivot = base) {
            drawPath(teardrop(base, flameHeight, flameHeight * 0.42f), AppColors.CelebrationFlame)
            drawPath(teardrop(base, flameHeight * 0.55f, flameHeight * 0.22f), AppColors.CelebrationFlameCore)
        }
    }
}

private const val SparkRays = 8

/**
 * After the flame is blown out: the wick's ember fading, and soft puffs of smoke that drift up from
 * it, swaying, spreading and thinning out as [progress] runs from 0 to 1.
 */
private fun DrawScope.drawSmoke(
    progress: Float,
    color: Color,
) {
    if (progress <= 0f || progress >= 1f) return
    val w = size.width
    val h = size.height
    val wick = Offset(w * WickX, h * FlameBaseY)
    if (progress < 0.35f) {
        drawCircle(
            color = AppColors.CelebrationFlame.copy(alpha = 1f - progress / 0.35f),
            radius = w * 0.014f,
            center = wick,
        )
    }
    repeat(SmokePuffs) { i ->
        // Each puff leaves the wick a little after the one before, and lives about half the time.
        val local = (progress - i * 0.07f) / 0.55f
        if (local <= 0f || local >= 1f) return@repeat
        val drift = sin(local * PI.toFloat() * 2f + i) * w * 0.035f * local
        val center = Offset(wick.x + drift, wick.y - local * h * 0.36f)
        val fadeIn = (local * 4f).coerceAtMost(1f)
        drawCircle(
            color = color.copy(alpha = (1f - local) * 0.32f * fadeIn),
            radius = w * (0.014f + 0.04f * local),
            center = center,
        )
    }
}

private fun teardrop(base: Offset, height: Float, width: Float): Path =
    Path().apply {
        moveTo(base.x, base.y - height)
        cubicTo(base.x + width * 0.2f, base.y - height * 0.6f, base.x + width, base.y - height * 0.35f, base.x, base.y)
        cubicTo(base.x - width, base.y - height * 0.35f, base.x - width * 0.2f, base.y - height * 0.6f, base.x, base.y - height)
        close()
    }

/** Where the cake's tiers meet, in the page canvas: the reference point for the confetti. */
private fun DrawScope.cakeAnchor(cakeTopLeft: Offset): Offset =
    Offset(cakeTopLeft.x + CakeWidth.toPx() / 2f, cakeTopLeft.y + CakeHeight.toPx() * BottomTierY)

private enum class ConfettiShape { Strip, Dot, Squiggle, Star }

/** A confetti piece placed relative to [cakeAnchor], in dp; [color] indexes the confetti colors. */
private class ConfettiPiece(
    val shape: ConfettiShape,
    val x: Dp,
    val y: Dp,
    val rotation: Float = 0f,
    val color: Int,
)

// Hand-placed in a loose arc around the cake so no two pieces touch.
private val ConfettiPieces =
    listOf(
        ConfettiPiece(ConfettiShape.Strip, (-113).dp, (-88).dp, -25f, 2),
        ConfettiPiece(ConfettiShape.Dot, (-90).dp, (-69).dp, color = 4),
        ConfettiPiece(ConfettiShape.Squiggle, (-121).dp, (-45).dp, color = 1),
        ConfettiPiece(ConfettiShape.Strip, (-100).dp, (-21).dp, 35f, 0),
        ConfettiPiece(ConfettiShape.Dot, (-130).dp, 2.dp, color = 3),
        ConfettiPiece(ConfettiShape.Strip, (-107).dp, 22.dp, -10f, 4),
        ConfettiPiece(ConfettiShape.Star, (-61).dp, (-92).dp, color = 4),
        ConfettiPiece(ConfettiShape.Dot, (-33).dp, (-104).dp, color = 0),
        ConfettiPiece(ConfettiShape.Strip, 34.dp, (-104).dp, 20f, 3),
        ConfettiPiece(ConfettiShape.Dot, 68.dp, (-96).dp, color = 1),
        ConfettiPiece(ConfettiShape.Strip, 111.dp, (-82).dp, -35f, 0),
        ConfettiPiece(ConfettiShape.Squiggle, 123.dp, (-53).dp, color = 2),
        ConfettiPiece(ConfettiShape.Dot, 97.dp, (-32).dp, color = 4),
        ConfettiPiece(ConfettiShape.Strip, 124.dp, (-8).dp, 25f, 1),
        ConfettiPiece(ConfettiShape.Star, 101.dp, 18.dp, color = 2),
        ConfettiPiece(ConfettiShape.Dot, 128.dp, 27.dp, color = 3),
    )

/**
 * Confetti hanging around the cake in [colors]; pieces past the canvas edges are left out. Each
 * piece bobs and rocks on its own phase of [time] (0..1, one loop), so the arc floats.
 */
internal fun DrawScope.drawConfetti(
    cakeTopLeft: Offset,
    colors: List<Color>,
    time: Float,
) {
    val anchor = cakeAnchor(cakeTopLeft)
    val stripLength = 10.dp.toPx()
    val stripThickness = 4.dp.toPx()
    val bob = 3.dp.toPx()
    ConfettiPieces.forEachIndexed { index, piece ->
        // Whole cycles per loop keep the motion seamless when the loop restarts.
        val phase = (time * (1 + index % 2) + index * 0.137f) * 2f * PI.toFloat()
        val center = Offset(anchor.x + piece.x.toPx(), anchor.y + piece.y.toPx() + sin(phase) * bob)
        if (center.x < 0f || center.x > size.width || center.y < 0f) return@forEachIndexed
        val color = colors[piece.color % colors.size]
        val rock = cos(phase) * 12f
        when (piece.shape) {
            ConfettiShape.Strip ->
                rotate(piece.rotation + rock, pivot = center) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(center.x - stripLength / 2f, center.y - stripThickness / 2f),
                        size = Size(stripLength, stripThickness),
                        cornerRadius = CornerRadius(stripThickness / 2f),
                    )
                }
            ConfettiShape.Dot -> drawCircle(color, radius = 2.75.dp.toPx(), center = center)
            ConfettiShape.Squiggle -> drawPath(squiggle(center, 4.dp.toPx()), color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            ConfettiShape.Star ->
                rotate(rock * 2f, pivot = center) { drawPath(star(center, 5.5.dp.toPx()), color) }
        }
    }
}

/** Twinkles around the cake, as offsets from [cakeAnchor] in dp. */
private val SparkleSpots =
    listOf(
        Offset(-72f, -112f),
        Offset(84f, -118f),
        Offset(-142f, -70f),
        Offset(146f, -24f),
        Offset(-56f, -40f),
        Offset(60f, -58f),
    )

/**
 * Four-point sparkles in [color] that grow, shine and vanish in turn over [time] (0..1, one loop),
 * so there is always one catching the light somewhere around the cake.
 */
internal fun DrawScope.drawSparkles(
    cakeTopLeft: Offset,
    color: Color,
    time: Float,
) {
    val anchor = cakeAnchor(cakeTopLeft)
    val maxRadius = 7.dp.toPx()
    SparkleSpots.forEachIndexed { index, spot ->
        val local = (time * 2f + index / SparkleSpots.size.toFloat()) % 1f
        // Each sparkle shines for the first half of its cycle and rests for the second.
        val shine = if (local < 0.5f) sin(local * 2f * PI.toFloat()) else 0f
        if (shine <= 0f) return@forEachIndexed
        val center = Offset(anchor.x + spot.x.dp.toPx(), anchor.y + spot.y.dp.toPx())
        if (center.x < 0f || center.x > size.width || center.y < 0f) return@forEachIndexed
        rotate(local * 90f, pivot = center) {
            drawPath(sparkle(center, maxRadius * shine), color.copy(alpha = shine))
        }
    }
}

/** A four-point sparkle with concave sides, of outer radius [radius]. */
private fun sparkle(center: Offset, radius: Float): Path =
    Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x, center.y, center.x + radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y + radius)
        quadraticTo(center.x, center.y, center.x - radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y - radius)
        close()
    }

/** Two small waves, [step] wide each, centered on [center]. */
internal fun squiggle(center: Offset, step: Float): Path =
    Path().apply {
        moveTo(center.x - step * 2f, center.y)
        relativeQuadraticTo(step / 2f, -step * 1.4f, step, 0f)
        relativeQuadraticTo(step / 2f, step * 1.4f, step, 0f)
        relativeQuadraticTo(step / 2f, -step * 1.4f, step, 0f)
        relativeQuadraticTo(step / 2f, step * 1.4f, step, 0f)
    }

/** A five-pointed star of outer radius [radius]. */
internal fun star(center: Offset, radius: Float): Path =
    Path().apply {
        repeat(10) { i ->
            val r = if (i % 2 == 0) radius else radius * 0.45f
            val angle = -PI / 2 + i * PI / 5
            val point = Offset(center.x + (r * cos(angle)).toFloat(), center.y + (r * sin(angle)).toFloat())
            if (i == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
        }
        close()
    }
