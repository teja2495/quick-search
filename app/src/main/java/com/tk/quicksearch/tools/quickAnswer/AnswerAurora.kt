package com.tk.quicksearch.tools.quickAnswer

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardDefaults
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import kotlin.coroutines.coroutineContext

// While the answer loads, blurred words in soft color drift in and out of focus. When it arrives, they fade
// into the real text, which sharpens in the same place.
//
// Android 13+ draws the words with one GPU shader (SoftFocusPainter); older versions draw
// the same words sharp (SharpWordsPainter).
// Animated values are read only while drawing, so no frame recomposes the card. The one exception is
// its height during the reveal, which is read in layout and doesn't remeasure the answer.

// Tuning ----------------------------------------------------------------------------------

/** Length of the whole reveal: words, text, and footer. Each part eases its own share of it. */
private const val RevealMillis = 1_000

/** Moment of the motion shown when system animations are off. */
private const val StillSeconds = 1.6f

/** How blurred the answer is when it starts to appear. Android 12+; older versions only fade it in. */
private val TextBlur = 5.dp

/** When the card finishes growing from its loading height to the answer's, as a fraction of the reveal. */
private const val HeightEnd = 0.7f

/** When the text starts to appear, as a fraction of the reveal. */
private const val TextStart = 0.2f

/** When the footer starts to fade in, as a fraction of the reveal. */
private const val FooterStart = 0.7f

/** Flat cards (Compact Layout) have no edge to sit on, so the color fades out toward the bottom. */
private val FlatCardFeather = 32.dp

// State -----------------------------------------------------------------------------------

/** The result card and the follow-up action share the same reveal timeline. */
internal val LocalAnswerAurora = compositionLocalOf<AnswerAuroraState?> { null }

@Stable
internal class AnswerAuroraState(isLoading: Boolean) {
    /** 0 while loading, then 0..1 as the answer appears. Starts at 1 so a restored answer just shows. */
    val reveal = Animatable(if (isLoading) 0f else 1f)
    val textStarted by derivedStateOf { reveal.value >= TextStart }

    /** Height of the loading card in px, where the reveal starts growing from. */
    var loadingHeight = 0

    var seconds by mutableFloatStateOf(0f)
    var isActive by mutableStateOf(isLoading)
        private set

    /** How far the drawing has faded in, 0..1. */
    val intro get() = smoothStep(-0.1f, 0.5f, seconds)

    suspend fun load() {
        reveal.snapTo(0f)
        val isStill = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
        seconds = if (isStill) StillSeconds else 0f
        isActive = true
    }

    suspend fun reveal() {
        if (!isActive) return
        reveal.animateTo(1f, tween(RevealMillis, easing = LinearEasing))
        isActive = false
    }

    /** Advances the drift every frame, or holds it still when system animations are off. */
    suspend fun drift() {
        var previous = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                if (now > previous) seconds += (now - previous) / 1_000_000_000f
                previous = now
            }
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return
        }
    }
}

@Composable
internal fun rememberAnswerAuroraState(answer: QuickAnswerState): AnswerAuroraState? {
    if (answer.status == QuickAnswerStatus.Idle || answer.modelPages.isNotEmpty()) return null
    val isLoading = answer.status == QuickAnswerStatus.Loading
    val state = remember { AnswerAuroraState(isLoading) }
    LaunchedEffect(isLoading) { if (isLoading) state.load() else state.reveal() }
    return state
}

// Modifiers -------------------------------------------------------------------------------

/**
 * Draws [state]'s animation over the card, clipped to its shape, and moves the card from its loading
 * height to the answer's height as part of the reveal.
 */
@Composable
internal fun Modifier.answerAurora(
    state: AnswerAuroraState,
    isLoading: Boolean,
): Modifier {
    if (state.isActive) LaunchedEffect(state) { state.drift() }
    val isFlat = LocalCompactLayoutEnabled.current
    val shape = if (isFlat) RectangleShape else SearchResultCardDefaults.shape
    val isDark = LocalAppIsDarkTheme.current
    val colors = if (isDark) AppColors.AiAuroraOnDark else AppColors.AiAuroraOnLight
    val painter =
        remember(colors, isDark) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SoftFocusPainter(colors, isDark)
            } else {
                SharpWordsPainter(colors, isDark)
            }
        }
    return auroraOverlay(state, painter, shape, isFlat)
        .clip(shape)
        .revealHeight(state, isLoading)
}

private fun Modifier.revealHeight(state: AnswerAuroraState, isLoading: Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        if (isLoading) state.loadingHeight = placeable.height
        val height =
            if (!isLoading && state.isActive) {
                lerp(state.loadingHeight, placeable.height, smoothStep(0f, HeightEnd, state.reveal.value))
            } else {
                placeable.height
            }
        layout(placeable.width, height) { placeable.place(0, 0) }
    }

private fun Modifier.auroraOverlay(
    state: AnswerAuroraState,
    painter: AuroraPainter,
    shape: Shape,
    isFlat: Boolean,
): Modifier =
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val feather = if (isFlat) FlatCardFeather.toPx() else 0f
        onDrawWithContent {
            drawContent()
            if (state.isActive && size.minDimension > 0f) {
                with(painter) { draw(outline, feather, state.seconds, state.intro, state.reveal.value) }
            }
        }
    }

/** Brings the answer into focus: it fades in blurred, then sharpens. */
internal fun Modifier.answerReveal(state: AnswerAuroraState): Modifier =
    graphicsLayer {
        val progress = state.reveal.value
        alpha = smoothStep(0.1f, 0.75f, progress)
        val blur = (1f - smoothStep(0.1f, 1f, progress)) * TextBlur.toPx()
        renderEffect =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blur > 0.5f) {
                BlurEffect(blur, blur, TileMode.Decal)
            } else {
                null
            }
    }

/** Fades the card's footer in at the end of the reveal. */
internal fun Modifier.auroraFooterReveal(state: AnswerAuroraState): Modifier =
    graphicsLayer { alpha = smoothStep(FooterStart, 1f, state.reveal.value) }

internal fun smoothStep(from: Float, to: Float, value: Float): Float {
    val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// Drawing ---------------------------------------------------------------------------------

internal interface AuroraPainter {
    fun DrawScope.draw(outline: Outline, feather: Float, seconds: Float, intro: Float, reveal: Float)
}
