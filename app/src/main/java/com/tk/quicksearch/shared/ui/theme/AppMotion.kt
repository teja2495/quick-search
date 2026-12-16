package com.tk.quicksearch.shared.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Motion specs for the whole app. Components take their springs from here, never from inline
 * `spring(...)` values, so a new motion language is a change to this file alone.
 *
 * The theme runs stock Material components on `MotionScheme.expressive()` (see `Theme.kt`). The
 * spatial springs here mirror that scheme's values so app-owned animations, including ones outside
 * composition, match the stock components without a composable read.
 */
object AppMotion {
    /** Damping of the fast spatial spring: small components (button shape morphs). */
    const val FastSpatialDamping = 0.6f

    /** Stiffness of the fast spatial spring. */
    const val FastSpatialStiffness = 800f

    /** Damping of the default spatial spring: partial-screen movement and rotation. */
    const val DefaultSpatialDamping = 0.8f

    /** Stiffness of the default spatial spring. */
    const val DefaultSpatialStiffness = 380f

    /** Stiffness of the container transform spring: between Compose's low (200) and medium-low (400). */
    const val ContainerTransformStiffness = 280f

    /** Fast spatial spring for small shape changes, such as a pressed button squaring its corners. */
    fun <T> fastSpatial(): SpringSpec<T> =
        spring(dampingRatio = FastSpatialDamping, stiffness = FastSpatialStiffness)

    /** Default spatial spring for moves and rotations, such as a section chevron turning. */
    fun <T> defaultSpatial(): SpringSpec<T> =
        spring(dampingRatio = DefaultSpatialDamping, stiffness = DefaultSpatialStiffness)

    /** Critically damped settle, e.g. a released page swipe or pager tab sliding home. */
    fun <T> settle(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
            visibilityThreshold = visibilityThreshold,
        )

    /**
     * Soft, no-bounce spring for a card growing into a larger one, driven as a 0..1 progress. The
     * threshold is fine enough that a tall card doesn't visibly jump when the spring finishes.
     */
    fun containerTransform(): SpringSpec<Float> =
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = ContainerTransformStiffness,
            visibilityThreshold = 0.0005f,
        )

    /** Damping of the playful bounce: low enough for a visible overshoot and a second hop. */
    const val PlayfulBounceDamping = 0.42f

    /**
     * Springy landing for celebratory moments only, such as the anniversary cake dropping in.
     * Too lively for everyday UI.
     */
    fun <T> playfulBounce(): SpringSpec<T> =
        spring(dampingRatio = PlayfulBounceDamping, stiffness = Spring.StiffnessLow)

    /** Scale and fade of a grid tile being dragged, merged into a folder, or dropped. */
    fun <T> dragFeedback(): SpringSpec<T> = spring(stiffness = Spring.StiffnessMediumLow)

    /** No-bounce glide of a grid tile into its new slot after a reorder or drop. */
    fun <T> placement(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = visibilityThreshold)

    // Easing for tweens --------------------------------------------------------------------
    // Material 3 easing curves. Use these instead of Material 2's FastOutSlowIn, LinearOutSlowIn
    // and FastOutLinearIn.

    /** Emphasized easing for most transitions: a move, resize, or crossfade that starts and ends on screen. */
    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Emphasized decelerate for elements entering the screen. */
    val EmphasizedDecelerateEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Emphasized accelerate for elements leaving the screen. */
    val EmphasizedAccelerateEasing: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /**
     * Even ease in and out, slow at both ends with no fast start, for a glide that should read as
     * one smooth motion, such as the anniversary popup growing to show its button.
     */
    val SmoothInOutEasing: Easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

    // Durations (ms) for tweens and fades -------------------------------------------------
    // Steps of the Material 3 duration scale (short1 50 ... long1 450, extraLong1 700). Snap a
    // fade or tween to the nearest step rather than adding a one-off value.

    /** Micro-hold between animation phases (Material short1). */
    const val DurationMicro = 50

    /** Tiny fades, such as a thumbnail or overlay badge appearing (Material short2). */
    const val DurationQuick = 100

    /** Exits and small icon swaps, which run faster than the matching enter (Material short3). */
    const val DurationExit = 150

    /** Short transitions such as height changes and enter fades (Material short4). */
    const val DurationShort = 200

    /** Enters that also move or scale, such as chrome sliding in (Material medium1). */
    const val DurationStandard = 250

    /** Medium transitions such as entry/exit fades and the wallpaper fade-in (Material medium2). */
    const val DurationMedium = 300

    /** Whole-surface enters, such as the overlay opening or the background crossfade (Material medium4). */
    const val DurationLarge = 400

    /** Slow ambient crossfades, such as the rotating search hint (Material extraLong1). */
    const val DurationExtraLong = 700

    /** Glow and border cool-down fades. */
    const val DurationGlowFade = 500
}
