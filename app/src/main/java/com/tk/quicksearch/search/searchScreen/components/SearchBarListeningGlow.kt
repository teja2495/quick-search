package com.tk.quicksearch.search.searchScreen.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.PathMeasure
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Drives the glow that travels around the search bar while voice search listens in it, so the
 * listening state is hard to miss even when the eye isn't on the mic button. Every value is read
 * only in the draw phase, so the animation redraws the bar without recomposing it.
 */
@Stable
internal class SearchBarListeningGlow {
    internal val visibility = Animatable(0f)

    /** How far the highlights have travelled around the border, 0 to 1 per lap. */
    internal val travel = Animatable(0f)
    internal val level = Animatable(0f)
}

@Composable
internal fun rememberSearchBarListeningGlow(isListening: Boolean): SearchBarListeningGlow {
    val glow = remember { SearchBarListeningGlow() }
    LaunchedEffect(isListening) {
        if (isListening) {
            launch { glow.visibility.animateTo(1f, tween(AppMotion.DurationGlowFade, easing = AppMotion.EmphasizedEasing)) }
            launch {
                VoiceRecognitionSession.level.collectLatest { glow.level.animateTo(it, AppMotion.defaultSpatial()) }
            }
            // Travels only while listening; nothing animates once the glow has faded out.
            glow.travel.snapTo(0f)
            glow.travel.animateTo(1f, infiniteRepeatable(tween(LapDurationMs, easing = LinearEasing)))
        } else {
            glow.visibility.animateTo(0f, tween(AppMotion.DurationGlowFade, easing = AppMotion.EmphasizedEasing))
            glow.level.snapTo(0f)
        }
    }
    return glow
}

/**
 * A glow in [color] around the bar: a soft halo all the way round that brightens and widens as the
 * user speaks louder, and two highlights with fading tails that travel along the border at an even
 * speed. The glow is blurred where the platform supports it (API 28+) and kept outside the bar.
 */
internal fun Modifier.searchBarListeningGlow(
    glow: SearchBarListeningGlow,
    cornerRadius: Dp,
    color: Color,
): Modifier =
    drawWithCache {
        val outline =
            Path().apply {
                addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(cornerRadius.toPx())))
            }
        val nativeOutline = outline.asAndroidPath()
        val measure = PathMeasure(nativeOutline, true)
        val perimeter = measure.length
        val segment = android.graphics.Path()
        // Opaque accent, so a translucent default outline color doesn't dim the whole glow.
        val argb = color.copy(alpha = 1f).toArgb()
        val glowWidth = GlowWidth.toPx()
        val glowPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.color = argb
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    maskFilter = BlurMaskFilter(GlowBlur.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
            }
        val corePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = DesignTokens.SearchFieldBorderWidth.toPx()
                this.color = argb
            }

        // Calls [draw] once per tail step of both highlights, with [segment] holding that step and
        // the step's strength, 1 at the head fading to 0 at the end of the tail.
        fun forEachTailStep(head: Float, draw: (Float) -> Unit) {
            val step = perimeter * TailFraction / TailSteps
            repeat(Highlights) { highlight ->
                val highlightHead = head + perimeter * highlight / Highlights
                repeat(TailSteps) { index ->
                    segment.rewind()
                    val end = highlightHead - step * index
                    val start = ((end - step) % perimeter + perimeter) % perimeter
                    val stop = start + step
                    if (stop <= perimeter) {
                        measure.getSegment(start, stop, segment, true)
                    } else {
                        measure.getSegment(start, perimeter, segment, true)
                        measure.getSegment(0f, stop - perimeter, segment, true)
                    }
                    val fade = 1f - index.toFloat() / TailSteps
                    draw(fade * fade)
                }
            }
        }

        onDrawBehind {
            val visibility = glow.visibility.value
            if (visibility <= 0f || perimeter <= 0f) return@onDrawBehind
            val level = glow.level.value
            val head = glow.travel.value * perimeter
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                // The glow stays outside the bar so it never tints the field behind the text.
                clipPath(outline, ClipOp.Difference) {
                    glowPaint.strokeWidth = glowWidth * (1f + GlowVoiceGrowth * level)
                    glowPaint.alpha = alpha255(visibility * (HaloAlpha + HaloVoiceAlpha * level))
                    native.drawPath(nativeOutline, glowPaint)
                    forEachTailStep(head) { strength ->
                        glowPaint.alpha = alpha255(visibility * strength * (HighlightGlowAlpha + HaloVoiceAlpha * level))
                        native.drawPath(segment, glowPaint)
                    }
                }
                corePaint.alpha = alpha255(visibility * BorderAlpha)
                native.drawPath(nativeOutline, corePaint)
                forEachTailStep(head) { strength ->
                    corePaint.alpha = alpha255(visibility * strength * (1f - BorderAlpha))
                    native.drawPath(segment, corePaint)
                }
            }
        }
    }

private fun alpha255(alpha: Float): Int = (alpha.coerceIn(0f, 1f) * 255f).toInt()

private const val LapDurationMs = 3200
private const val Highlights = 2
private const val TailFraction = 0.22f
private const val TailSteps = 12
private val GlowWidth = 6.dp
private val GlowBlur = 6.dp
private const val GlowVoiceGrowth = 1.2f
private const val HaloAlpha = 0.28f
private const val HaloVoiceAlpha = 0.4f
private const val HighlightGlowAlpha = 0.55f
private const val BorderAlpha = 0.45f
