package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** How long a row just marked done stays in place with its Undo button. */
internal const val DONE_UNDO_WINDOW_MILLIS = 4_000L

private val UndoCountdownStroke = 2.dp
private val UndoPillHeight = 24.dp

/**
 * The Undo button on an At a Glance row just marked done, outlined by a ring that counts down
 * [DONE_UNDO_WINDOW_MILLIS]; the row is removed when it runs out.
 */
@Composable
internal fun GlanceUndoDonePill(onUndo: () -> Unit) {
    val remaining = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        remaining.animateTo(
            targetValue = 0f,
            animationSpec = tween(DONE_UNDO_WINDOW_MILLIS.toInt(), easing = LinearEasing),
        )
    }
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val progressColor = AppColors.Accent
    AppTextButton(
        onClick = onUndo,
        contentPadding = PaddingValues(horizontal = DesignTokens.SpacingMedium),
        modifier =
            Modifier
                // Overrides TextButton's 40dp default minimum height so the pill stays compact.
                .defaultMinSize(minWidth = 1.dp, minHeight = 1.dp)
                .minimumInteractiveComponentSize()
                .height(UndoPillHeight)
                .drawWithContent {
                    drawContent()
                    drawUndoCountdownRing(remaining.value, trackColor, progressColor)
                },
    ) {
        Text(
            text = stringResource(R.string.action_undo),
            style = MaterialTheme.typography.labelLarge,
            color = AppColors.Accent,
        )
    }
}

/** A pill outline around the Undo button: a faint track, and an accent arc for the [remaining] fraction. */
private fun DrawScope.drawUndoCountdownRing(remaining: Float, trackColor: Color, progressColor: Color) {
    val strokePx = UndoCountdownStroke.toPx()
    val inset = strokePx / 2f
    val width = size.width - strokePx
    val height = size.height - strokePx
    val radius = height / 2f
    val outline =
        Path().apply {
            addRoundRect(RoundRect(inset, inset, inset + width, inset + height, CornerRadius(radius, radius)))
        }
    val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
    drawPath(outline, color = trackColor, style = stroke)
    if (remaining <= 0f) return
    val measure = PathMeasure().apply { setPath(outline, forceClosed = true) }
    val arc = Path()
    measure.getSegment(0f, measure.length * remaining, arc, startWithMoveTo = true)
    drawPath(arc, color = progressColor, style = stroke)
}
