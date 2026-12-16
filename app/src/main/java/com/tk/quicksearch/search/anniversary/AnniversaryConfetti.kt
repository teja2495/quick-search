package com.tk.quicksearch.search.anniversary

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Full-window confetti for the anniversary popup: two cannons fire from the bottom corners when
// the cake lands, and tapping the cake throws a smaller burst from the cake itself. Pieces fly on
// simple physics (gravity, air drag, a sideways flutter) and flip as they fall.

/**
 * Whether the system animator scale is above zero; with animations off the confetti never fires.
 * Reads the scale the system already gave this process, so it queries no settings provider.
 * Android 7 has no such check, so there it assumes animations are on.
 */
@Composable
internal fun rememberCelebrationAnimationsEnabled(): Boolean =
    remember {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
    }

// Physics, in dp and seconds.
private const val Gravity = 820f
private const val AirDrag = 1.9f
private const val TerminalFallSpeed = 340f
private const val FlutterSpeed = 46f
private const val CannonPieces = 70
private const val TapBurstPieces = 44
private const val FadeOutSeconds = 0.6f

private enum class PieceShape { Rect, Circle, Star, Ribbon }

private class Piece(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var rotation: Float,
    val spin: Float,
    var flip: Float,
    val flipSpeed: Float,
    val flutterPhase: Float,
    val size: Float,
    val color: Int,
    val shape: PieceShape,
    val lifetime: Float,
    var age: Float = 0f,
)

private sealed interface Burst {
    /** Both bottom corners of the window, aimed up and inward. */
    data object Cannons : Burst

    /** A fountain from a point in window coordinates. */
    data class Fountain(val origin: Offset) : Burst
}

/**
 * Confetti on its own clock. [fireCannons] and [fireFrom] queue bursts; [ConfettiLayer] spawns
 * them once it knows its size and runs the frame loop only while pieces are in the air.
 */
internal class ConfettiState(val enabled: Boolean) {
    private val pieces = ArrayList<Piece>()
    private val pending = ArrayList<Burst>()
    private val random = Random(System.nanoTime())

    /** Bumped by each queued burst, to restart the frame loop. */
    internal var bursts by mutableIntStateOf(0)
        private set

    /** Bumped every frame; read in the draw phase only. */
    internal var frame by mutableLongStateOf(0L)
        private set

    /** The layer's top-left in window coordinates. */
    internal var layerOrigin = Offset.Zero

    fun fireCannons() = queue(Burst.Cannons)

    /** A burst from [windowPoint], in window coordinates (from `positionInWindow`). */
    fun fireFrom(windowPoint: Offset) = queue(Burst.Fountain(windowPoint))

    private fun queue(burst: Burst) {
        if (!enabled) return
        pending += burst
        bursts++
    }

    internal suspend fun run(widthDp: Float, heightDp: Float, density: Float) {
        var last = 0L
        while (pieces.isNotEmpty() || pending.isNotEmpty()) {
            withFrameNanos { now ->
                if (pending.isNotEmpty()) {
                    pending.forEach { spawn(it, widthDp, heightDp, density) }
                    pending.clear()
                }
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                step(dt, heightDp)
                frame = now
            }
        }
    }

    private fun spawn(burst: Burst, widthDp: Float, heightDp: Float, density: Float) {
        when (burst) {
            Burst.Cannons -> {
                cannon(x = -8f, y = heightDp * 0.82f, angle = -62f, widthDp = widthDp)
                cannon(x = widthDp + 8f, y = heightDp * 0.82f, angle = -118f, widthDp = widthDp)
            }
            is Burst.Fountain -> {
                val x = (burst.origin.x - layerOrigin.x) / density
                val y = (burst.origin.y - layerOrigin.y) / density
                repeat(TapBurstPieces) {
                    val angle = -90f + random.range(-70f, 70f)
                    add(x, y, angle, speed = random.range(260f, 620f))
                }
            }
        }
    }

    private fun cannon(x: Float, y: Float, angle: Float, widthDp: Float) {
        // Reach scales with the window, so tablets get the same arc as phones.
        val reach = (widthDp / 400f).coerceIn(0.9f, 1.6f)
        repeat(CannonPieces) {
            add(x, y, angle + random.range(-16f, 16f), speed = random.range(620f, 1180f) * reach)
        }
    }

    private fun add(x: Float, y: Float, angleDeg: Float, speed: Float) {
        val radians = angleDeg * PI.toFloat() / 180f
        val shape =
            when (random.nextInt(10)) {
                in 0..4 -> PieceShape.Rect
                in 5..6 -> PieceShape.Circle
                7 -> PieceShape.Star
                else -> PieceShape.Ribbon
            }
        pieces +=
            Piece(
                x = x,
                y = y,
                vx = cos(radians) * speed,
                vy = sin(radians) * speed,
                rotation = random.range(0f, 360f),
                spin = random.range(-540f, 540f),
                flip = random.range(0f, 2f * PI.toFloat()),
                flipSpeed = random.range(5f, 13f),
                flutterPhase = random.range(0f, 2f * PI.toFloat()),
                size = random.range(6f, 11f),
                color = random.nextInt(Int.MAX_VALUE),
                shape = shape,
                lifetime = random.range(2.8f, 4.2f),
            )
    }

    private fun step(dt: Float, heightDp: Float) {
        if (dt == 0f) return
        val drag = 1f - AirDrag * dt
        val iterator = pieces.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            p.age += dt
            p.vx *= drag
            p.vy = (p.vy * drag + Gravity * dt).coerceAtMost(TerminalFallSpeed)
            // Falling pieces drift side to side like paper.
            val flutter = if (p.vy > 0f) sin(p.age * 4f + p.flutterPhase) * FlutterSpeed else 0f
            p.x += (p.vx + flutter) * dt
            p.y += p.vy * dt
            p.rotation += p.spin * dt
            p.flip += p.flipSpeed * dt
            if (p.age >= p.lifetime || p.y > heightDp + 24f) iterator.remove()
        }
    }

    internal fun DrawScope.drawPieces(colors: List<Color>) {
        val d = density
        pieces.forEach { p ->
            val alpha = ((p.lifetime - p.age) / FadeOutSeconds).coerceIn(0f, 1f)
            if (alpha <= 0f) return@forEach
            val color = colors[p.color % colors.size].copy(alpha = alpha)
            val center = Offset(p.x * d, p.y * d)
            val s = p.size * d
            // The flip squashes the piece across one axis, so it reads as paper turning over.
            val turn = abs(cos(p.flip)).coerceAtLeast(0.12f)
            rotate(p.rotation, pivot = center) {
                scale(scaleX = turn, scaleY = 1f, pivot = center) {
                    when (p.shape) {
                        PieceShape.Rect ->
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(center.x - s * 0.5f, center.y - s * 0.3f),
                                size = Size(s, s * 0.6f),
                                cornerRadius = CornerRadius(s * 0.12f),
                            )
                        PieceShape.Circle -> drawCircle(color, radius = s * 0.36f, center = center)
                        PieceShape.Star -> drawPath(star(center, s * 0.62f), color)
                        PieceShape.Ribbon ->
                            drawPath(
                                squiggle(center, s * 0.42f),
                                color,
                                style = Stroke(width = s * 0.24f, cap = StrokeCap.Round),
                            )
                    }
                }
            }
        }
    }
}

private fun Random.range(from: Float, to: Float): Float = from + nextFloat() * (to - from)

@Composable
internal fun rememberConfettiState(enabled: Boolean): ConfettiState = remember(enabled) { ConfettiState(enabled) }

/**
 * Draws [state]'s confetti over the whole window. It takes no touches, so the popup under it
 * stays usable while confetti falls.
 */
@Composable
internal fun ConfettiLayer(
    state: ConfettiState,
    colors: List<Color>,
    modifier: Modifier = Modifier,
) {
    if (!state.enabled) return
    val density = LocalDensity.current.density
    var sizePx by remember { mutableStateOf(Size.Zero) }
    LaunchedEffect(state, state.bursts, sizePx) {
        if (sizePx == Size.Zero) return@LaunchedEffect
        state.run(widthDp = sizePx.width / density, heightDp = sizePx.height / density, density = density)
    }
    Canvas(
        modifier =
            modifier.onGloballyPositioned {
                state.layerOrigin = it.positionInWindow()
                val size = Size(it.size.width.toFloat(), it.size.height.toFloat())
                if (size != sizePx) sizePx = size
            },
    ) {
        state.frame // Redraw every frame while pieces fly.
        with(state) { drawPieces(colors) }
    }
}
