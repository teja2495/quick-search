package com.tk.quicksearch.reminders

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.settings.settingsScreen.circularAppIconBitmap
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppButtonSize
import com.tk.quicksearch.shared.ui.components.AppOutlinedButton
import com.tk.quicksearch.shared.ui.components.AppTonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The ringing reminder's full screen, following Material 3's alarm pattern: the reminder's name as
 * the largest text, its due time below, and the ways to answer it at the bottom: Dismiss and Snooze
 * (which opens its lengths) side by side, and Done, the primary action, on its own row. The first
 * touch anywhere stops the ringtone ([onSilence]) without closing the screen.
 */
@Composable
internal fun ReminderAlertScreen(
    reminder: ReminderInfo,
    isRinging: Boolean,
    onSilence: () -> Unit,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
    onSnooze: (minutes: Long) -> Unit,
) {
    val context = LocalContext.current
    val dueText = remember(reminder) { ReminderScheduler.dueText(context, reminder) }
    val repeatText = remember(reminder.repeat) { reminder.repeat?.let { ReminderRepeat.label(context.resources, it) } }
    var showSnoozeLengths by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(isRinging) {
                    if (!isRinging) return@pointerInput
                    // Watches touches on their way down, so a tap on a button also silences and still acts.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        onSilence()
                    }
                },
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = DesignTokens.SpacingXXLarge, vertical = DesignTokens.SpacingLarge),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AlertAppBadge()
            Spacer(Modifier.weight(1f))
            RingingBell(isRinging = isRinging)
            Spacer(Modifier.height(DesignTokens.SpacingXXLarge))
            Text(
                text = reminder.title,
                style =
                    if (reminder.title.length <= SHORT_TITLE_LENGTH) {
                        MaterialTheme.typography.displayMedium
                    } else {
                        MaterialTheme.typography.headlineLarge
                    },
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(DesignTokens.SpacingLarge))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
            ) {
                AlertPill(text = dueText, icon = MaterialSymbols.Schedule, emphasized = true)
                if (repeatText != null) AlertPill(text = repeatText, icon = MaterialSymbols.Repeat, emphasized = false)
            }
            Spacer(Modifier.weight(1.2f))
            AnimatedVisibility(
                visible = showSnoozeLengths,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = DesignTokens.SpacingMedium),
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                ) {
                    SnoozeLengths.forEach { minutes ->
                        AppTonalButton(
                            onClick = { onSnooze(minutes) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = DesignTokens.SpacingXSmall),
                        ) {
                            Text(
                                text = snoozeLengthLabel(minutes),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                AppOutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    size = AppButtonSize.Medium,
                    icon = MaterialSymbols.Close,
                ) {
                    Text(stringResource(R.string.reminder_alert_dismiss), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AppTonalButton(
                    onClick = { showSnoozeLengths = !showSnoozeLengths },
                    modifier = Modifier.weight(1f),
                    size = AppButtonSize.Medium,
                    icon = MaterialSymbols.Snooze,
                ) {
                    Text(stringResource(R.string.reminder_alert_snooze), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(DesignTokens.SpacingMedium))
            AppButton(
                onClick = onDone,
                modifier = Modifier.fillMaxWidth().heightIn(min = DoneButtonHeight),
                size = AppButtonSize.Medium,
                icon = MaterialSymbols.Check,
            ) {
                Text(
                    text = stringResource(R.string.reminder_notification_action_done),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

/** The app's icon and name at the top, so it's clear the alert comes from Quick Search. */
@Composable
private fun AlertAppBadge() {
    val context = LocalContext.current
    val appIcon by
        produceState<ImageBitmap?>(initialValue = null, context) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                        circularAppIconBitmap(context.packageManager.getApplicationIcon(context.packageName)).asImageBitmap()
                    }.getOrNull()
                }
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        appIcon?.let { icon ->
            // Decorative: the name next to it says the same thing.
            Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(AppBadgeIconSize).clip(AppShapes.full))
        }
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun snoozeLengthLabel(minutes: Long): String =
    if (minutes % MINUTES_PER_HOUR == 0L) {
        val hours = (minutes / MINUTES_PER_HOUR).toInt()
        pluralStringResource(R.plurals.app_menu_usage_hours, hours, hours)
    } else {
        pluralStringResource(R.plurals.app_menu_usage_minutes, minutes.toInt(), minutes.toInt())
    }

/** A pill under the title in the accent: the due time ([emphasized]) or the repeat rule. */
@Composable
private fun AlertPill(
    text: String,
    icon: ImageVector,
    emphasized: Boolean,
) {
    Surface(
        shape = AppShapes.full,
        color = if (emphasized) AppColors.AccentTintStrong else AppColors.AccentTintTonal,
        contentColor = AppColors.Accent,
    ) {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = if (emphasized) DesignTokens.SpacingLarge else DesignTokens.SpacingMedium,
                    vertical = if (emphasized) DesignTokens.SpacingSmall else DesignTokens.SpacingXSmall,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(if (emphasized) DesignTokens.IconSize else DesignTokens.IconSizeSmall),
            )
            Text(
                text = text,
                style = if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/**
 * The bell on a Material 3 Expressive cookie shape in the accent. While the ringtone plays the shape
 * turns slowly, softer copies of it ripple outward, and the bell swings from its top in a
 * ring-ring-pause rhythm. Once silenced the shape settles into a circle and everything is still.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RingingBell(isRinging: Boolean) {
    val accent = AppColors.Accent
    val waveColor = AppColors.AccentTintEmphasis
    val transition = rememberInfiniteTransition(label = "ReminderAlertBell")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(SpinDurationMs, easing = LinearEasing)),
        label = "ReminderAlertSpin",
    )
    val wave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WaveDurationMs, easing = AppMotion.EmphasizedDecelerateEasing)),
        label = "ReminderAlertWave",
    )
    val swing by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec =
            infiniteRepeatable(
                keyframes {
                    durationMillis = SwingDurationMs
                    // A quick damped swing, then a rest, like a bell being struck.
                    0f at 0 using AppMotion.SmoothInOutEasing
                    -SwingDegrees at 90 using AppMotion.SmoothInOutEasing
                    SwingDegrees * 0.85f at 200 using AppMotion.SmoothInOutEasing
                    -SwingDegrees * 0.65f at 310 using AppMotion.SmoothInOutEasing
                    SwingDegrees * 0.45f at 420 using AppMotion.SmoothInOutEasing
                    -SwingDegrees * 0.25f at 520 using AppMotion.SmoothInOutEasing
                    0f at 620
                    0f at SwingDurationMs
                },
            ),
        label = "ReminderAlertSwing",
    )
    // 0 is the cookie, 1 the circle it settles into once silenced.
    val calm by animateFloatAsState(
        targetValue = if (isRinging) 0f else 1f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "ReminderAlertCalm",
    )
    val morph = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Circle) }
    val androidPath = remember { android.graphics.Path() }
    val composePath = remember(androidPath) { androidPath.asComposePath() }
    Box(
        modifier =
            Modifier
                .size(BellAreaSize)
                .drawBehind {
                    val shapeSize = BellShapeSize.toPx()
                    morph.toPath(calm.coerceIn(0f, 1f), androidPath)
                    fun drawShape(
                        scale: Float,
                        color: Color,
                        alpha: Float,
                    ) {
                        val side = shapeSize * scale
                        val inset = (size.width - side) / 2f
                        rotate(spin) {
                            // The path is in the unit square: move to the inset corner, then scale up.
                            translate(inset, inset) {
                                scale(side, side, pivot = Offset.Zero) { drawPath(composePath, color, alpha = alpha) }
                            }
                        }
                    }
                    if (isRinging) {
                        // Two waves half a beat apart, each growing from the shape and fading.
                        listOf(wave, (wave + 0.5f) % 1f).forEach { progress ->
                            drawShape(1f + (WaveReach * progress), waveColor, alpha = 1f - progress)
                        }
                    }
                    drawShape(1f, accent, alpha = 1f)
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MaterialSymbols.NotificationsActive,
            contentDescription = null,
            tint = AppColors.OnAccent,
            modifier =
                Modifier
                    .size(BellIconSize)
                    .graphicsLayer {
                        rotationZ = if (isRinging) swing else 0f
                        // Swings from the bell's crown, not its middle.
                        transformOrigin = TransformOrigin(0.5f, BellPivotY)
                    },
        )
    }
}

/** Snooze lengths offered on the alert, in minutes. */
private val SnoozeLengths = listOf(5L, 10L, 30L, 60L)
private const val MINUTES_PER_HOUR = 60L

/** Titles up to this many characters get the display size; longer ones a headline size, so they fit in a few lines. */
private const val SHORT_TITLE_LENGTH = 24

private val BellAreaSize = 168.dp
private val BellShapeSize = 96.dp
private val BellIconSize = 44.dp
private val DoneButtonHeight = 64.dp
private val AppBadgeIconSize = 24.dp
private const val BellPivotY = 0.12f

/** How far the waves grow past the shape, as a fraction of its size. */
private const val WaveReach = 0.7f
private const val WaveDurationMs = 2000
private const val SpinDurationMs = 12_000
private const val SwingDurationMs = 1400
private const val SwingDegrees = 18f
