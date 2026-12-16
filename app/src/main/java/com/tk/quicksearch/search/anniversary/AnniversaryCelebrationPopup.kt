package com.tk.quicksearch.search.anniversary

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppBottomPopup
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppButtonSize
import com.tk.quicksearch.shared.ui.components.LocalPopupOverlayContent
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.util.performHapticFeedbackSafely
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// Quick Search's anniversary: a popup shown once a year before the release notes popup. Which
// users see it is decided in AnniversaryCelebration.kt, along with the steps to remove it.

/**
 * The anniversary popup: a cake drops in and lands with a bounce, confetti cannons fire across
 * the whole window, the candle lights, and the thank-you, the headline and the update
 * tally follow, with the button last. Tapping the cake throws more confetti. [onContinue] runs
 * only from the button, which is the one way to close the popup, and should go on to the release
 * notes. [blurBehind] blurs the app's screen behind the popup; the overlay turns it off.
 */
@Composable
fun AnniversaryCelebrationPopup(
    versionName: String?,
    onContinue: () -> Unit,
    blurBehind: Boolean = true,
) {
    val animationsEnabled = rememberCelebrationAnimationsEnabled()
    val confetti = rememberConfettiState(animationsEnabled)
    val confettiColors = celebrationColors()
    val reveal = rememberCelebrationReveal()
    if (blurBehind) HostBlurBehindEffect(animationsEnabled)
    LaunchedEffect(Unit) { AnniversaryCelebration.onPopupShown() }
    val ambientTransition = rememberInfiniteTransition(label = "anniversaryAmbient")
    val ambient = ambientTransition.loop(AmbientLoopMillis, animationsEnabled, "ambientTime")
    val shineTime = ambientTransition.loop(ShineLoopMillis, animationsEnabled, "headlineShine")
    val cakeLayout = remember { CakeLayout() }

    // Confetti flies over the whole popup window, not just the card, and above everything else
    // drawn there; it takes no touches.
    val outerOverlay = LocalPopupOverlayContent.current
    val overlay: @Composable BoxScope.() -> Unit =
        remember(outerOverlay, confetti, confettiColors) {
            {
                outerOverlay?.invoke(this)
                ConfettiLayer(confetti, confettiColors, Modifier.matchParentSize())
            }
        }
    CompositionLocalProvider(LocalPopupOverlayContent provides overlay) {
        AppBottomPopup(
            onDismiss = onContinue,
            // See-through card, so the backdrop runs from the popup's top edge behind the cake.
            contentCardColor = Color.Transparent,
            contentSpacing = 0.dp,
            backgroundContent = {
                CelebrationBackdrop(
                    cakeLayout = cakeLayout,
                    reveal = { reveal.value },
                    confettiColors = confettiColors,
                    ambient = { ambient.value },
                    modifier = Modifier.matchParentSize(),
                )
            },
            contentTopPadding = DesignTokens.SpacingSmall,
            contentBottomPadding = DesignTokens.SpacingSmall,
            showCloseButton = false,
            // Only the See what's new button closes it: no tap outside, swipe down or back.
            dismissible = false,
            title = {},
            belowCardContent = {
                // Appears last, once the page has been read. Until then it takes no room: the popup
                // grows upward to make space for it as it fades in.
                val showButton by remember { derivedStateOf { ButtonReveal.isRevealed(reveal.value) } }
                val buttonGrow = remember { Animatable(0f) }
                LaunchedEffect(showButton) {
                    if (showButton) buttonGrow.animateTo(1f, tween(ButtonGrowMillis, easing = AppMotion.SmoothInOutEasing))
                }
                if (showButton) {
                    AppButton(
                        onClick = {
                            AnniversaryCelebration.onSeeWhatsNewClicked()
                            onContinue()
                        },
                        modifier =
                            Modifier
                                // The slot opens from nothing in one even glide, growing the popup
                                // upward, while the button rises out of the popup's bottom edge and
                                // fades in at the same pace.
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    val grow = buttonGrow.value
                                    layout(placeable.width, (placeable.height * grow).roundToInt()) {
                                        placeable.placeWithLayer(0, 0) { alpha = grow }
                                    }
                                }
                                .fillMaxWidth()
                                .padding(top = DesignTokens.SpacingHuge),
                        size = AppButtonSize.Medium,
                    ) {
                        Text(
                            text =
                                if (versionName != null) {
                                    stringResource(R.string.anniversary_see_whats_new_in_version, versionName)
                                } else {
                                    stringResource(R.string.anniversary_see_whats_new)
                                },
                        )
                    }
                }
            },
        ) {
            AnniversaryCelebrationPage(
                reveal = { reveal.value },
                confetti = confetti,
                confettiColors = confettiColors,
                animationsEnabled = animationsEnabled,
                cakeLayout = cakeLayout,
                ambient = { ambient.value },
                shineTime = { shineTime.value },
            )
        }
    }
}

/**
 * The party palette: the theme's accents plus the flame's amber. Light mode leaves out the pale
 * container tones, which vanish on white, and the error red, which reads as a warning there.
 */
@Composable
private fun celebrationColors(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    val isDark = LocalAppIsDarkTheme.current
    return remember(scheme, isDark) {
        if (isDark) {
            listOf(
                scheme.primary,
                scheme.secondary,
                scheme.tertiary,
                scheme.error,
                scheme.primaryContainer,
                scheme.tertiaryContainer,
                AppColors.CelebrationFlame,
            )
        } else {
            listOf(
                scheme.primary,
                scheme.inversePrimary,
                scheme.tertiary,
                scheme.secondary,
                AppColors.CelebrationFlame,
            )
        }
    }
}

/** The page reveals in its first 1.5 s; the button waits 2 s more, then the popup grows to show it. */
private const val ContentRevealMillis = 1_500
private const val ButtonWaitMillis = 2_000
private const val ButtonRevealMillis = 600
private const val ButtonGrowMillis = AppMotion.DurationLarge
private const val CelebrationRevealMillis = ContentRevealMillis + ButtonWaitMillis + ButtonRevealMillis
private const val AmbientLoopMillis = 4_000
/** The headline's shine crosses in [ShineSweepMillis], then rests [ShineRestMillis] before the next. */
private const val ShineSweepMillis = 2_400
private const val ShineRestMillis = 150
private const val ShineLoopMillis = ShineSweepMillis + ShineRestMillis
private const val CandleLightDelayMillis = 280L
private const val CandleSmokeMillis = 1_800
private val RevealRise = 18.dp
private val CakeDropDistance = 160.dp

/** A reveal window from [startMillis] to [endMillis], as fractions of [CelebrationRevealMillis]. */
private fun revealWindow(startMillis: Int, endMillis: Int): ClosedFloatingPointRange<Float> =
    startMillis.toFloat() / CelebrationRevealMillis..endMillis.toFloat() / CelebrationRevealMillis

// Each part fades up in turn.
private val CakeReveal = revealWindow(0, 260)
private val HeadlineReveal = revealWindow(480, 990)
private val BodyReveal = revealWindow(750, 1_250)
private val StatReveal = revealWindow(1_000, ContentRevealMillis)
private val ButtonReveal = revealWindow(ContentRevealMillis + ButtonWaitMillis, CelebrationRevealMillis)

/**
 * Progress of the celebration page's staggered reveal, 0 to 1. It follows the system animation
 * scale, so with animations off everything, the button included, shows at once.
 */
@Composable
private fun rememberCelebrationReveal(): Animatable<Float, AnimationVector1D> {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(CelebrationRevealMillis, easing = LinearEasing)) }
    return reveal
}

/** Fades the element up from slightly below, with a slight grow, while [progress] crosses [window]. */
private fun Modifier.revealIn(
    progress: () -> Float,
    window: ClosedFloatingPointRange<Float>,
    rise: Dp = RevealRise,
): Modifier =
    graphicsLayer {
        val linear = ((progress() - window.start) / (window.endInclusive - window.start)).coerceIn(0f, 1f)
        val eased = AppMotion.EmphasizedDecelerateEasing.transform(linear)
        alpha = eased
        translationY = (1f - eased) * rise.toPx()
        val grow = 0.94f + 0.06f * eased
        scaleX = grow
        scaleY = grow
    }

/** Whether the reveal has reached [window]. */
private fun ClosedFloatingPointRange<Float>.isRevealed(progress: Float): Boolean = progress > start

/** A 0..1 clock that loops forever, for ambient motion; stopped at 0 with animations off. */
@Composable
private fun InfiniteTransition.loop(
    periodMillis: Int,
    enabled: Boolean,
    label: String,
): State<Float> =
    animateFloat(
        initialValue = 0f,
        targetValue = if (enabled) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(periodMillis, easing = LinearEasing), RepeatMode.Restart),
        label = label,
    )

/**
 * The popup's page: a birthday cake with a number-one candle, floating
 * confetti and twinkling sparkles around it, then the headline with a passing shine, the
 * thank-you and the update tally.
 */
@Composable
private fun AnniversaryCelebrationPage(
    reveal: () -> Float,
    confetti: ConfettiState,
    confettiColors: List<Color>,
    animationsEnabled: Boolean,
    cakeLayout: CakeLayout,
    ambient: () -> Float,
    shineTime: () -> Float,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme

    // -1 is the cake above its spot; it falls to 0 and overshoots a little, which squashes it.
    val cakeDrop = remember { Animatable(if (animationsEnabled) -1f else 0f) }
    val cakeWiggle = remember { Animatable(0f) }
    val candleLit = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val candleSpark = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val flameFlare = remember { Animatable(1f) }
    val candleSmoke = remember { Animatable(0f) }
    val cakeWindowCenter = remember { floatArrayOf(0f, 0f) }

    LaunchedEffect(Unit) {
        if (!animationsEnabled) return@LaunchedEffect
        launch { cakeDrop.animateTo(0f, AppMotion.playfulBounce()) }
        // The moment the cake touches down: a thump, the cannons, then the candle lights.
        snapshotFlow { cakeDrop.value >= 0f }.first { it }
        performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.CONFIRM)
        confetti.fireCannons()
        delay(CandleLightDelayMillis)
        launch { candleSpark.animateTo(1f, tween(AppMotion.DurationLarge, easing = AppMotion.EmphasizedDecelerateEasing)) }
        candleLit.animateTo(1f, AppMotion.fastSpatial())
    }

    val onCakeTapped: () -> Unit = {
        performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.CONFIRM)
        confetti.fireFrom(Offset(cakeWindowCenter[0], cakeWindowCenter[1]))
        scope.launch { cakeWiggle.animateTo(0f, AppMotion.playfulBounce(), initialVelocity = 90f) }
        scope.launch {
            flameFlare.snapTo(1.45f)
            flameFlare.animateTo(1f, AppMotion.playfulBounce())
        }
    }

    // Tapping the flame blows it out with a curl of smoke; tapping the wick again relights it.
    val onFlameTapped: () -> Unit = {
        if (candleLit.targetValue > 0f) {
            performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.CLOCK_TICK)
            scope.launch { candleLit.animateTo(0f, tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedAccelerateEasing)) }
            scope.launch {
                candleSmoke.snapTo(0f)
                candleSmoke.animateTo(1f, tween(CandleSmokeMillis, easing = LinearEasing))
            }
        } else {
            performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.CONFIRM)
            scope.launch {
                candleSpark.snapTo(0f)
                candleSpark.animateTo(1f, tween(AppMotion.DurationLarge, easing = AppMotion.EmphasizedDecelerateEasing))
            }
            scope.launch { candleLit.animateTo(1f, AppMotion.fastSpatial()) }
        }
    }

    val isDark = LocalAppIsDarkTheme.current
    val cakeColors =
        remember(colorScheme, confettiColors, isDark) {
            if (isDark) {
                CakeColors(
                    topTier = colorScheme.primary,
                    bottomTier = colorScheme.primaryContainer,
                    frosting = colorScheme.tertiary,
                    topSprinkles = colorScheme.primaryContainer,
                    bottomSprinkles = confettiColors,
                    plate = colorScheme.outline,
                    candle = colorScheme.tertiary,
                    candleStripe = colorScheme.onTertiary,
                    wick = colorScheme.onSurfaceVariant,
                    smoke = colorScheme.onSurfaceVariant,
                )
            } else {
                // The same cake in light tones: a pale top tier over a deep one, with soft pink
                // frosting, so it doesn't turn dark and muddy on the white card.
                CakeColors(
                    topTier = colorScheme.primaryContainer,
                    bottomTier = colorScheme.primary,
                    frosting = colorScheme.tertiaryContainer,
                    topSprinkles = colorScheme.primary,
                    bottomSprinkles =
                        listOf(
                            colorScheme.primaryContainer,
                            colorScheme.tertiaryContainer,
                            AppColors.CelebrationFlame,
                            colorScheme.inversePrimary,
                        ),
                    plate = colorScheme.outlineVariant,
                    candle = colorScheme.tertiary,
                    candleStripe = colorScheme.tertiaryContainer,
                    wick = colorScheme.onSurfaceVariant,
                    smoke = colorScheme.onSurfaceVariant,
                )
            }
        }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier.fillMaxWidth().padding(
                    start = DesignTokens.SpacingLarge,
                    end = DesignTokens.SpacingLarge,
                    top = CelebrationTopPadding,
                    bottom = DesignTokens.SpacingLarge,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            Canvas(
                modifier =
                    Modifier
                        .size(CakeWidth, CakeHeight)
                        .onGloballyPositioned {
                            cakeLayout.cake = it
                            val origin = it.positionInWindow()
                            cakeWindowCenter[0] = origin.x + it.size.width / 2f
                            cakeWindowCenter[1] = origin.y + it.size.height * 0.4f
                        }
                        // Hidden treats: tapping the flame blows it out (and the wick relights it),
                        // tapping the rest of the cake throws more confetti. Decorative, so they
                        // add no accessibility actions.
                        .pointerInput(animationsEnabled) {
                            if (!animationsEnabled) return@pointerInput
                            detectTapGestures { point ->
                                val canvas = Size(size.width.toFloat(), size.height.toFloat())
                                if (isOnCandleFlame(point, canvas)) onFlameTapped() else onCakeTapped()
                            }
                        }
                        .graphicsLayer {
                            val drop = cakeDrop.value
                            alpha = (1f + drop * 2f).coerceIn(0f, 1f)
                            translationY = drop.coerceAtMost(0f) * CakeDropDistance.toPx()
                            // Squash and stretch: wide and short as it lands past its spot.
                            val squash = drop.coerceAtLeast(0f)
                            scaleY = 1f - squash * 0.9f
                            scaleX = 1f + squash * 0.6f
                            rotationZ = cakeWiggle.value
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        },
            ) {
                val t = ambient() * 2f * PI.toFloat()
                // Whole cycles per loop so the flicker never jumps when the loop restarts.
                val flicker = 1f + 0.07f * sin(t * 10f) + 0.04f * sin(t * 23f)
                drawCake(
                    cakeColors,
                    CandleFlame(
                        lit = candleLit.value.coerceAtLeast(0f),
                        flicker = flicker * flameFlare.value,
                        sway = 6f * sin(t * 4f) + 2.5f * sin(t * 11f),
                        spark = candleSpark.value,
                        glow = 1f + 0.12f * sin(t * 6f),
                        smoke = candleSmoke.value,
                    ),
                )
            }
            Text(
                text = stringResource(R.string.anniversary_celebration_title),
                // Balanced lines, so a two-line headline doesn't leave one word on its own.
                style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading),
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .padding(top = DesignTokens.SpacingSmall)
                        .revealIn(reveal, HeadlineReveal)
                        .shine(
                            colors = listOf(colorScheme.primary, AppColors.CelebrationFlame, colorScheme.tertiary),
                            time = shineTime,
                        ),
            )
            Text(
                text = stringResource(R.string.anniversary_celebration_message),
                style = MaterialTheme.typography.bodyLarge,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.revealIn(reveal, BodyReveal),
            )
            UpdateTallyCard(
                modifier = Modifier.padding(top = DesignTokens.SpacingXSmall).revealIn(reveal, StatReveal),
            )
        }
    }
}

/** Fraction of each shine loop spent crossing the headline; the rest it rests. */
private const val ShineSweepFraction = ShineSweepMillis.toFloat() / ShineLoopMillis

/**
 * A band of [colors] sweeping across the text once per ambient loop, drawn only over the glyphs.
 * Between sweeps the text keeps its own color, so its contrast never depends on the shine.
 */
private fun Modifier.shine(
    colors: List<Color>,
    time: () -> Float,
): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val sweep = time() / ShineSweepFraction
            if (sweep <= 0f || sweep >= 1f) return@drawWithContent
            val band = size.width * 0.55f
            // Even ease in and out, so the shine glides across rather than darting through the middle.
            val eased = (1f - cos(sweep * PI.toFloat())) / 2f
            val x = -band + (size.width + band * 2f) * eased
            drawRect(
                brush =
                    Brush.linearGradient(
                        colors = listOf(colors.first().copy(alpha = 0f)) + colors + colors.last().copy(alpha = 0f),
                        start = Offset(x - band, 0f),
                        end = Offset(x + band, size.height * 0.25f),
                    ),
                blendMode = BlendMode.SrcAtop,
            )
        }

/**
 * The year's update tally, held still: a rocket badge beside the sentence, whose number is set
 * bold in the accent color, on a card with a soft accent wash and a gradient rim.
 */
@Composable
private fun UpdateTallyCard(modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    val sentence =
        pluralStringResource(R.plurals.anniversary_celebration_updates, AnniversaryUpdateCount, AnniversaryUpdateCount)
    val locale = LocalConfiguration.current.locales[0]
    val numberStyle =
        SpanStyle(
            // Same size as the sentence, so every line keeps the same height.
            color = colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
    val text =
        remember(sentence, locale, numberStyle) {
            // The number in the locale's own digits, as the plural resource formatted it.
            val number = String.format(locale, "%d", AnniversaryUpdateCount)
            val at = sentence.indexOf(number)
            buildAnnotatedString {
                append(sentence)
                if (at >= 0) addStyle(numberStyle, at, at + number.length)
            }
        }
    // Light mode takes softer rim tones, so the border frames the card rather than outlining it.
    val rim =
        Brush.linearGradient(
            if (LocalAppIsDarkTheme.current) {
                listOf(
                    colorScheme.primary,
                    colorScheme.tertiary,
                    AppColors.CelebrationFlame.copy(alpha = AppColors.ContentMutedAlpha),
                )
            } else {
                listOf(
                    colorScheme.inversePrimary,
                    colorScheme.tertiary.copy(alpha = AppColors.ContentMutedAlpha),
                    AppColors.CelebrationFlame.copy(alpha = AppColors.ContentMutedAlpha),
                )
            },
        )
    val wash =
        Brush.linearGradient(
            listOf(
                colorScheme.primary.copy(alpha = AppColors.TintLightAlpha),
                colorScheme.tertiary.copy(alpha = AppColors.TintLightAlpha / 2f),
            ),
        )
    Row(
        modifier =
            // Widened first, outside the caller's reveal layer: a fading layer is clipped to its
            // own bounds, which would cut off the overflowing edges while the card fades in.
            Modifier
                // Wider than the page's text, into its side padding, so the sentence fits two lines.
                .layout { measurable, constraints ->
                    val extra = (DesignTokens.SpacingLarge * 2).roundToPx()
                    val width = constraints.maxWidth + extra
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
                }
                .then(modifier)
                .clip(AppShapes.large)
                .background(colorScheme.surfaceContainerHigh)
                .background(wash)
                .border(TallyRimWidth, rim, AppShapes.large)
                .padding(horizontal = DesignTokens.SpacingMedium, vertical = DesignTokens.SpacingLarge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
    ) {
        Box(
            modifier =
                Modifier
                    .size(TallyBadgeSize)
                    .clip(AppShapes.full)
                    .background(
                        Brush.linearGradient(listOf(colorScheme.primaryContainer, colorScheme.tertiaryContainer)),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MaterialSymbols.RocketLaunch,
                contentDescription = null,
                tint = colorScheme.onPrimaryContainer,
                modifier = Modifier.size(DesignTokens.IconSizeSmall),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

private val TallyRimWidth = 1.5.dp
private val TallyBadgeSize = 36.dp

/** Where the cake sits, so the backdrop can center on it; read only while drawing. */
private class CakeLayout {
    var cake: LayoutCoordinates? = null
}

/**
 * Behind the whole popup, clipped to its shape: floating confetti and twinkling sparkles around
 * the cake. It finds the cake on each frame, so it follows the cake through
 * the popup's slide-in and any scrolling.
 */
@Composable
private fun CelebrationBackdrop(
    cakeLayout: CakeLayout,
    reveal: () -> Float,
    confettiColors: List<Color>,
    ambient: () -> Float,
    modifier: Modifier = Modifier,
) {
    val backdrop = remember { CakeLayout() }
    Canvas(
        modifier =
            modifier
                .onGloballyPositioned { backdrop.cake = it }
                .revealIn(reveal, CakeReveal, rise = 0.dp),
    ) {
        val self = backdrop.cake ?: return@Canvas
        val cake = cakeLayout.cake ?: return@Canvas
        if (!self.isAttached || !cake.isAttached) return@Canvas
        val cakeTopLeft = self.localPositionOf(cake, Offset.Zero)
        val time = ambient()
        drawConfetti(cakeTopLeft, confettiColors, time)
        drawSparkles(cakeTopLeft, AppColors.CelebrationFlame, time)
    }
}

/** How much the app behind the popup is blurred (Android 12+). */
private val PopupBlurBehindRadius = 10.dp

/** The blur still fading out after a popup closed; a popup that opens meanwhile stops it. */
private var blurFadeOut: ValueAnimator? = null

private fun View.setBlurRadius(radius: Float) {
    setRenderEffect(if (radius > 0f) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) else null)
}

/**
 * Softly blurs the app's own screen behind the popup, fading the blur in with the popup and out
 * as it goes. Call it outside the popup's dialog, so [LocalView] is the host
 * screen. It blurs the host view itself rather than asking the system to blur behind the dialog
 * window, which many devices turn off (battery saver, Samsung's blur setting). Below Android 12
 * there is no blur, only the dialog's usual dim.
 */
@Composable
private fun HostBlurBehindEffect(animationsEnabled: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val radiusPx = with(LocalDensity.current) { PopupBlurBehindRadius.toPx() }
    val blur = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val currentRadiusPx by rememberUpdatedState(radiusPx)
    LaunchedEffect(view, radiusPx) {
        blurFadeOut?.cancel()
        blurFadeOut = null
        launch { blur.animateTo(1f, tween(AppMotion.DurationLarge, easing = AppMotion.EmphasizedDecelerateEasing)) }
        snapshotFlow { blur.value }.collect { fraction -> view.setBlurRadius(radiusPx * fraction) }
    }
    DisposableEffect(view) {
        onDispose {
            // The popup's dialog closes at once, so the blur fades out after it on a plain animator,
            // which outlives this composition. It follows the system animation scale.
            val from = currentRadiusPx * blur.value
            blurFadeOut?.cancel()
            blurFadeOut =
                ValueAnimator.ofFloat(from, 0f).apply {
                    duration = AppMotion.DurationExit.toLong()
                    interpolator = TimeInterpolator { AppMotion.EmphasizedAccelerateEasing.transform(it) }
                    addUpdateListener { view.setBlurRadius(it.animatedValue as Float) }
                    start()
                }
        }
    }
}
