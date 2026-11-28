package com.tk.quicksearch.search.searchScreen.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import com.tk.quicksearch.R
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * The search bar's trailing button while voice search listens in the bar: a Material 3 Expressive
 * shape behind the mic that breathes and turns slowly while it waits, and morphs from a circle into
 * a soft burst and grows as the user speaks louder. Tapping it stops listening.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VoiceListeningIndicator(
    accentColor: Color,
    onStop: () -> Unit,
) {
    val rawLevel by VoiceRecognitionSession.level.collectAsState()
    val level by animateFloatAsState(
        targetValue = rawLevel,
        animationSpec = AppMotion.defaultSpatial(),
        label = "VoiceListeningLevel",
    )
    val transition = rememberInfiniteTransition(label = "VoiceListening")
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                tween(BreathDurationMs, easing = AppMotion.EmphasizedEasing),
                RepeatMode.Reverse,
            ),
        label = "VoiceListeningBreath",
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(RotationDurationMs, easing = LinearEasing)),
        label = "VoiceListeningRotation",
    )
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.SoftBurst) }
    val androidPath = remember { android.graphics.Path() }
    val composePath = remember(androidPath) { androidPath.asComposePath() }
    val stopLabel = stringResource(R.string.desc_voice_search_stop)

    AppIconButton(onClick = onStop, tooltip = stopLabel) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(DesignTokens.Spacing40)
                    .drawBehind {
                        // Quiet: a breathing circle. Speaking: the burst's points come out and it grows.
                        morph.toPath((level * MaxMorphProgress).coerceIn(0f, 1f), androidPath)
                        val grow = IdleScale + (BreathScale * breath) + (VoiceScale * level)
                        val inset = size.width * (1f - grow) / 2f
                        rotate(rotation) {
                            // The path is in the unit square: move to the inset corner, then scale up.
                            translate(inset, inset) {
                                scale(size.width * grow, size.height * grow, pivot = Offset.Zero) {
                                    drawPath(composePath, accentColor.copy(alpha = FillAlpha + (FillVoiceAlpha * level)))
                                }
                            }
                        }
                    },
        ) {
            Icon(
                imageVector = MaterialSymbols.Mic,
                contentDescription = stopLabel,
                tint = accentColor,
                modifier = Modifier.size(DesignTokens.IconSizeSmall),
            )
        }
    }
}

private const val BreathDurationMs = 1400
private const val RotationDurationMs = 9000
private const val IdleScale = 0.78f
private const val BreathScale = 0.06f
private const val VoiceScale = 0.18f
private const val MaxMorphProgress = 1.4f
private const val FillAlpha = 0.16f
private const val FillVoiceAlpha = 0.14f
