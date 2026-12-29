package com.tk.quicksearch.tools.quickAnswer

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.util.lerp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Android 13 and newer: blurred words drift in and out of focus until the real ones turn sharp. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class SoftFocusPainter(colors: List<Color>, isDark: Boolean) : AuroraPainter {
    private val shader =
        RuntimeShader(SoftFocusShader).apply {
            colors.forEachIndexed { index, color -> setColorUniform("color$index", color.toArgb()) }
            setFloatUniform("dark", if (isDark) 1f else 0f)
        }
    private val brush = ShaderBrush(shader)

    override fun DrawScope.draw(outline: Outline, feather: Float, seconds: Float, intro: Float, reveal: Float) {
        // The shader works in dp, so the words keep their size on every screen density.
        shader.setFloatUniform("density", density)
        shader.setFloatUniform("size", size.width / density, size.height / density)
        shader.setFloatUniform("feather", feather / density)
        shader.setFloatUniform("time", seconds)
        shader.setFloatUniform("intro", intro)
        shader.setFloatUniform("r", reveal)
        drawOutline(outline, brush)
    }
}

/** Android 12 and older: the same drifting words as [SoftFocusShader], drawn sharp. Keep the two in step. */
internal class SharpWordsPainter(private val colors: List<Color>, private val isDark: Boolean) : AuroraPainter {
    override fun DrawScope.draw(outline: Outline, feather: Float, seconds: Float, intro: Float, reveal: Float) {
        val strength = intro * (1f - smoothStep(0.1f, 0.7f, reveal))
        if (strength <= 0f) return
        val width = size.width / density
        for (line in 0 until 4) {
            val end = if (line == 3) width * 0.52f else width - 24f
            var start = 20f
            for (i in 0 until 12) {
                val fullLength = 22f + 46f * hash(i + 2f, line * 3f + 5f)
                if (start + fullLength * 0.6f < end) {
                    val length = min(fullLength, end - start)
                    val middle = start + length / 2f
                    val focus = 0.5f + 0.5f * sin(middle * 0.013f + line * 0.55f - seconds * 2.1f)
                    val drift = 2.5f * (1f - focus)
                    val x = middle + sin(seconds * 0.9f + i * 2f + line) * drift
                    val y = 32f + line * 24f + cos(seconds * 1.1f + i + line * 2f) * drift
                    val color = colorAt(x / width * 0.55f + line * 0.09f - seconds * 0.12f)
                    val edge = if (feather > 0f) smoothStep(0f, feather, size.height - y * density) else 1f
                    drawRoundRect(
                        color = if (isDark) lerp(color, Color.White, 0.12f) else color,
                        topLeft = Offset((x - length / 2f + 1f) * density, (y - 4.5f) * density),
                        size = Size((length - 2f) * density, 9f * density),
                        cornerRadius = CornerRadius(4.5f * density),
                        alpha = lerp(0.28f, 0.85f, focus) * strength * edge,
                    )
                }
                start += fullLength + 8f
            }
        }
    }

    /** The colors as one endless loop; 1 is a full turn. */
    private fun colorAt(turn: Float): Color {
        val position = turn.mod(1f) * colors.size
        val index = position.toInt().coerceAtMost(colors.lastIndex)
        return lerp(colors[index], colors[(index + 1) % colors.size], smoothStep(0f, 1f, position - index))
    }

    private fun hash(x: Float, y: Float): Float {
        val a = (x * 123.34f).mod(1f)
        val b = (y * 456.21f).mod(1f)
        val shift = a * (a + 45.32f) + b * (b + 45.32f)
        return ((a + shift) * (b + shift)).mod(1f)
    }
}

// `p` is the pixel in dp, `c` its color, and `a` its opacity. `r` goes 0..1 as the answer appears.
private const val SoftFocusShader = """
uniform float2 size;
uniform float density;
uniform float feather;
uniform float time;
uniform float intro;
uniform float r;
uniform float dark;
layout(color) uniform half4 color0;
layout(color) uniform half4 color1;
layout(color) uniform half4 color2;
layout(color) uniform half4 color3;

// The four colors as one endless loop; 1 is a full turn.
float3 pal(float t) {
    t = fract(t) * 4.0;
    float3 k = mix(float3(color0.rgb), float3(color1.rgb), smoothstep(0.0, 1.0, t));
    k = mix(k, float3(color2.rgb), smoothstep(1.0, 2.0, t));
    k = mix(k, float3(color3.rgb), smoothstep(2.0, 3.0, t));
    return mix(k, float3(color0.rgb), smoothstep(3.0, 4.0, t));
}

// Signed distance to a rounded box.
float box(float2 at, float2 b, float k) {
    float2 q = abs(at) - b + float2(k);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - k;
}

float hash(float2 at) {
    float2 h = fract(at * float2(123.34, 456.21));
    h += float2(dot(h, h + float2(45.32)));
    return fract(h.x * h.y);
}

float grain(float2 pixel) {
    float3 g = fract(pixel.xyx * float3(0.1031, 0.1030, 0.0973));
    g += float3(dot(g, g.yzx + float3(33.33)));
    return fract((g.x + g.y) * g.z);
}

half4 main(float2 coord) {
    float2 p = coord / density;
    float a = 0.0;
    float3 cs = float3(0.0);
    float ws = 0.0;
    for (int line = 0; line < 4; line++) {
        float L = float(line);
        float x0 = 20.0;
        float mx = line == 3 ? size.x * 0.52 : size.x - 24.0;
        for (int i = 0; i < 12; i++) {
            float I = float(i);
            float ww = 22.0 + 46.0 * hash(float2(I + 2.0, L * 3.0 + 5.0));
            if (x0 + ww * 0.6 < mx) {
                ww = min(ww, mx - x0);
                float2 ce = float2(x0 + ww * 0.5, 32.0 + L * 24.0);
                float fo = 0.5 + 0.5 * sin(ce.x * 0.013 + L * 0.55 - time * 2.1);
                ce += float2(sin(time * 0.9 + I * 2.0 + L), cos(time * 1.1 + I + L * 2.0)) * 2.5 * (1.0 - fo);
                float bl = mix(8.0, 3.0, fo) * mix(1.0, 0.7, r);
                float d = box(p - ce, float2(ww * 0.5 - 1.0, 4.5), 4.5);
                float g = (1.0 - smoothstep(-bl * 0.5, bl, d)) * mix(0.28, 0.85, fo);
                a = 1.0 - (1.0 - a) * (1.0 - g);
                cs += pal(ce.x / size.x * 0.55 + L * 0.09 - time * 0.12) * g;
                ws += g;
            }
            x0 += ww + 8.0;
        }
    }
    float3 c = mix(cs / max(ws, 0.001), float3(1.0), 0.12 * dark);
    a *= intro * (1.0 - smoothstep(0.1, 0.7, r));

    if (feather > 0.0) a *= smoothstep(0.0, feather, size.y - p.y);
    // A little noise hides color steps in the wide gradients.
    a = clamp(a + (grain(floor(coord)) - 0.5) * 0.008 * smoothstep(0.0, 0.035, a), 0.0, 1.0);
    return half4(half3(clamp(c, float3(0.0), float3(1.0)) * a), half(a));
}
"""
