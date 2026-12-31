package com.tk.quicksearch.search.voiceAssistant

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** What the blob is doing. [energy] sets its color and movement, from resting to fully awake. */
internal enum class VoiceBlobMode(val energy: Float, val speed: Float) {
    Resting(energy = 0f, speed = 0f),
    Thinking(energy = 0.6f, speed = 2.4f),
    Listening(energy = 1f, speed = 1f),
}

/** The voice should swell the blob at once but let it sink back slowly, like breath. */
private const val LevelAttackSeconds = 0.07f
private const val LevelReleaseSeconds = 0.32f
private const val ModeChangeSeconds = 0.35f

/** Longest step the animation takes, so a dropped frame doesn't make it jump. */
private const val MaxFrameSeconds = 0.05f
private const val RestThreshold = 0.004f

/** A pose with a pleasant outline, held when system animations are off. */
private const val StillPhase = 2.6f

/** The animated values. They are read only while drawing, so a frame never recomposes the screen. */
@Stable
internal class VoiceBlobState {
    var phase by mutableFloatStateOf(StillPhase)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var energy by mutableFloatStateOf(0f)
        private set
    private var speed = 0f

    /** Runs until the blob has come to rest in [mode]; a resting blob costs no frames. */
    suspend fun animate(mode: VoiceBlobMode) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            level = 0f
            energy = mode.energy
            return
        }
        var previous = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val step = ((now - previous) / 1_000_000_000f).coerceIn(0f, MaxFrameSeconds)
                previous = now
                val target = if (mode == VoiceBlobMode.Listening) VoiceRecognitionSession.level.value else 0f
                level = approach(level, target, step, if (target > level) LevelAttackSeconds else LevelReleaseSeconds)
                energy = approach(energy, mode.energy, step, ModeChangeSeconds)
                speed = approach(speed, mode.speed, step, ModeChangeSeconds)
                phase += step * speed * (1f + level * 0.8f)
            }
            val isStill = level < RestThreshold && energy < RestThreshold && speed < RestThreshold
            if (mode == VoiceBlobMode.Resting && isStill) {
                level = 0f
                energy = 0f
                speed = 0f
                return
            }
        }
    }
}

/** Frame-rate independent easing toward [target]. */
internal fun approach(current: Float, target: Float, seconds: Float, timeConstant: Float): Float {
    if (abs(target - current) < 0.0005f) return target
    return current + (target - current) * (1f - exp(-seconds / timeConstant))
}

/** The assistant: a drop of aurora light that swells with the voice. */
@Composable
internal fun VoiceBlob(
    mode: VoiceBlobMode,
    modifier: Modifier = Modifier,
) {
    val state = remember { VoiceBlobState() }
    LaunchedEffect(state, mode) { state.animate(mode) }
    val isDark = LocalAppIsDarkTheme.current
    val colors = if (isDark) AppColors.AiAuroraOnDark else AppColors.AiAuroraOnLight
    val painter =
        remember(colors) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ShaderBlobPainter(colors)
            } else {
                LayeredBlobPainter(colors)
            }
        }
    Canvas(modifier) {
        if (size.minDimension > 0f) with(painter) { draw(state.phase, state.level, state.energy) }
    }
}

private interface BlobPainter {
    fun DrawScope.draw(phase: Float, level: Float, energy: Float)
}

/** Android 13+: one shaded square, with no blur or offscreen layers. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderBlobPainter(colors: List<Color>) : BlobPainter {
    private val shader =
        RuntimeShader(BlobShader).apply {
            colors.forEachIndexed { index, color -> setColorUniform("color$index", color.toArgb()) }
        }
    private val brush = ShaderBrush(shader)

    override fun DrawScope.draw(phase: Float, level: Float, energy: Float) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("phase", phase)
        shader.setFloatUniform("level", level)
        shader.setFloatUniform("energy", energy)
        drawRect(brush)
    }
}

/** Older Android: the same drop as a halo and three translucent layers turning against each other. */
private class LayeredBlobPainter(private val colors: List<Color>) : BlobPainter {
    private val path = Path()
    private var brushSize = 0f
    private var halo: Brush? = null
    private var layers: List<Brush> = emptyList()

    override fun DrawScope.draw(phase: Float, level: Float, energy: Float) {
        val half = size.minDimension / 2f
        if (brushSize != half) createBrushes(half)
        val base = half * (0.52f + 0.02f * energy + 0.12f * level)
        halo?.let { drawCircle(it, radius = half, alpha = (0.18f + 0.3f * energy + 0.4f * level).coerceAtMost(1f)) }
        layers.forEachIndexed { index, brush ->
            val direction = if (index % 2 == 0) 1f else -1f
            traceBlob(
                radius = base * (1f - 0.05f * index),
                phase = phase * (1f + 0.25f * index) + index * 2.1f,
                wobble = 0.025f + 0.02f * energy + 0.055f * level,
            )
            rotate(direction * phase * 14f + index * 120f) {
                drawPath(path, brush, alpha = 0.38f + 0.32f * energy)
            }
        }
    }

    private fun DrawScope.createBrushes(half: Float) {
        brushSize = half
        halo =
            Brush.radialGradient(
                0.45f to colors[1].copy(alpha = 0.5f),
                1f to colors[1].copy(alpha = 0f),
                center = center,
                radius = half,
            )
        layers =
            listOf(colors[1] to colors[0], colors[2] to colors[1], colors[3] to colors[2]).map { (from, to) ->
                Brush.linearGradient(
                    colors = listOf(from, to.copy(alpha = 0.35f)),
                    start = Offset(center.x - half * 0.5f, center.y - half * 0.5f),
                    end = Offset(center.x + half * 0.5f, center.y + half * 0.5f),
                )
            }
    }

    private fun DrawScope.traceBlob(radius: Float, phase: Float, wobble: Float) {
        path.rewind()
        for (step in 0 until PathSteps) {
            val angle = step * FullTurn / PathSteps
            val wave =
                sin(angle * 2f - phase * 0.8f) * 0.6f +
                    sin(angle * 3f + phase * 1.1f) * 0.5f +
                    sin(angle * 5f + phase * 1.7f) * 0.2f
            val distance = radius * (1f + wave * wobble)
            val x = center.x + cos(angle) * distance
            val y = center.y + sin(angle) * distance
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private companion object {
        const val PathSteps = 72
        const val FullTurn = (2.0 * PI).toFloat()
    }
}

/**
 * The outline is a circle bent by slow waves. Inside, two warped currents mix the four colors, the
 * edge is lit like glass, and light falls off around it before the square ends.
 */
private const val BlobShader = """
uniform float2 size;
uniform float phase;
uniform float level;
uniform float energy;
layout(color) uniform half4 color0;
layout(color) uniform half4 color1;
layout(color) uniform half4 color2;
layout(color) uniform half4 color3;

float3 palette(float t) {
    float x = fract(t) * 4.0;
    float3 c = mix(float3(color0.rgb), float3(color1.rgb), smoothstep(0.0, 1.0, x));
    c = mix(c, float3(color2.rgb), smoothstep(1.0, 2.0, x));
    c = mix(c, float3(color3.rgb), smoothstep(2.0, 3.0, x));
    return mix(c, float3(color0.rgb), smoothstep(3.0, 4.0, x));
}

float grain(float2 pixel) {
    float3 g = fract(pixel.xyx * float3(0.1031, 0.1030, 0.0973));
    g += float3(dot(g, g.yzx + float3(33.33)));
    return fract((g.x + g.y) * g.z);
}

half4 main(float2 pixel) {
    float halfSize = 0.5 * min(size.x, size.y);
    float2 p = (pixel - 0.5 * size) / halfSize;
    float dist = length(p);
    float angle = atan(p.y, p.x + 0.00001);

    float wave = sin(angle * 2.0 - phase * 0.8) * 0.6
        + sin(angle * 3.0 + phase * 1.1) * 0.5
        + sin(angle * 5.0 + phase * 1.7) * 0.25 * level;
    float radius = (0.54 + 0.02 * energy + 0.12 * level) * (1.0 + wave * (0.018 + 0.02 * energy + 0.045 * level));
    float edge = dist - radius;
    float body = 1.0 - smoothstep(-1.2 / halfSize, 1.2 / halfSize, edge);

    float2 q = p;
    q += 0.38 * sin(q.yx * 2.4 + float2(phase * 0.7, -phase * 0.55));
    q += 0.12 * sin(q.yx * 3.4 + float2(-phase * 0.9, phase * 0.75) + 1.7);
    float current = 0.5 + 0.5 * sin(q.x * 1.5 + q.y * 1.2 + phase * 0.4);
    float3 color = palette(0.1 + 0.55 * current);

    float inside = clamp(dist / max(radius, 0.001), 0.0, 1.0);
    float rim = smoothstep(0.55, 1.0, inside);
    float veil = 0.5 + 0.5 * sin(q.x * 3.2 - q.y * 2.6 - phase * 0.6);
    float light = 1.0 - smoothstep(0.0, 0.75, length(p - float2(-0.2, -0.26) * radius / 0.55));
    color += float3(0.16 * light + 0.12 * rim * rim);
    float fill = mix(0.26 + 0.3 * rim, 0.62 + 0.3 * rim, energy) + 0.12 * veil * energy;

    float halo = exp(-max(edge, 0.0) * 7.0) * (1.0 - smoothstep(0.68, 1.0, dist));
    halo *= 0.1 + 0.24 * energy + 0.3 * level;

    float alpha = clamp(mix(halo, fill, body), 0.0, 1.0);
    alpha = clamp(alpha + (grain(pixel) - 0.5) * 0.012 * step(0.004, alpha), 0.0, 1.0);
    float3 shown = clamp(color, 0.0, 1.0);
    return half4(half3(shown * alpha), half(alpha));
}
"""
