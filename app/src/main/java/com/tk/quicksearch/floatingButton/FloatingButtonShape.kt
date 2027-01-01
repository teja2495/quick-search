package com.tk.quicksearch.floatingButton

import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import androidx.graphics.shapes.transformed
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppPolygons
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The floating button's container: a circle, and while listening a Material cookie that keeps
 * turning and changing into other cookies, so it's clear the microphone is on even in silence. The
 * voice makes it grow and turn faster. It never draws outside its bounds, which the window clips.
 */
internal class FloatingButtonShape : Drawable() {
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cookiePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val animator = TimeAnimator().apply { setTimeListener { _, _, deltaMs -> advance(deltaMs) } }

    private var isListening = false
    private var targetLevel = 0f
    private var level = 0f

    /** From the circle (0) to the cookie (1). */
    private var cookieAmount = 0f
    private var rotation = 0f
    private var elapsedMs = 0L

    fun setColors(
        circle: Int,
        cookie: Int,
    ) {
        circlePaint.color = circle
        cookiePaint.color = cookie
        invalidateSelf()
    }

    fun setListening(listening: Boolean) {
        if (isListening == listening) return
        isListening = listening
        targetLevel = 0f
        if (listening) {
            elapsedMs = 0L
            rotation = 0f
            level = 0f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            cookieAmount = if (listening) 1f else 0f
            invalidateSelf()
        } else if (!animator.isStarted) {
            animator.start()
        }
    }

    /** How loud the voice is, from 0 (silence) to 1 (loud). */
    fun setLevel(level: Float) {
        if (isListening) targetLevel = level
    }

    /** Goes back to the circle at once, for when the button leaves the screen. */
    fun stop() {
        animator.cancel()
        isListening = false
        cookieAmount = 0f
    }

    private fun advance(deltaMs: Long) {
        elapsedMs += deltaMs
        level += (targetLevel - level) * (1f - exp(-deltaMs / LEVEL_SMOOTHING_MS))
        rotation = (rotation + (QUIET_DEGREES_PER_MS + VOICE_DEGREES_PER_MS * level) * deltaMs) % 360f
        val step = deltaMs / AppMotion.DurationShort.toFloat()
        cookieAmount = (cookieAmount + if (isListening) step else -step).coerceIn(0f, 1f)
        if (!isListening && cookieAmount == 0f) animator.cancel()
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val centerX = bounds.exactCenterX()
        val centerY = bounds.exactCenterY()
        val size = minOf(bounds.width(), bounds.height()).toFloat()
        if (cookieAmount > 0f) {
            val morphs = cookieMorphs
            val cycle = elapsedMs / MORPH_MS
            val progress = AppMotion.EmphasizedEasing.transform(elapsedMs % MORPH_MS / MORPH_MS.toFloat())
            morphs[(cycle % morphs.size).toInt()].toPath(progress, path)
            val breath = (sin(2 * PI * elapsedMs / BREATH_MS).toFloat() + 1f) / 2f
            val scale = size * (QUIET_SCALE + BREATH_SCALE * breath + VOICE_SCALE * level)
            canvas.withSave {
                translate(centerX, centerY)
                rotate(rotation)
                scale(scale, scale)
                drawPath(path, cookiePaint)
            }
        }
        if (cookieAmount < 1f) {
            val color = circlePaint.color
            circlePaint.color = ColorUtils.setAlphaComponent(color, (255 * (1f - cookieAmount)).toInt())
            canvas.drawCircle(centerX, centerY, size / 2f, circlePaint)
            circlePaint.color = color
        }
    }

    // The button fades as a whole view instead.
    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val LEVEL_SMOOTHING_MS = 90f
        const val QUIET_DEGREES_PER_MS = 0.06f
        const val VOICE_DEGREES_PER_MS = 0.12f
        const val MORPH_MS = 900L
        const val BREATH_MS = 1400L

        // Together at most 1, the size of the circle.
        const val QUIET_SCALE = 0.82f
        const val BREATH_SCALE = 0.05f
        const val VOICE_SCALE = 0.13f

        /** Each cookie into the next, and the last back into the first. */
        val cookieMorphs: List<Morph> by lazy {
            val cookies =
                listOf(AppPolygons.cookie9, AppPolygons.cookie4, AppPolygons.cookie12, AppPolygons.cookie6)
                    .map { it.fitToTurningCircle() }
            cookies.mapIndexed { index, cookie -> Morph(cookie, cookies[(index + 1) % cookies.size]) }
        }

        /** Centered on 0 with a diameter of 1, so that no corner leaves the bounds as it turns. */
        fun RoundedPolygon.fitToTurningCircle(): RoundedPolygon {
            val turning = calculateMaxBounds()
            val diameter = turning[2] - turning[0]
            return transformed(
                Matrix().apply {
                    setTranslate(-centerX, -centerY)
                    postScale(1f / diameter, 1f / diameter)
                },
            )
        }
    }
}
