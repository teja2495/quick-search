package com.tk.quicksearch.widgets.calendarWidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.LruCache
import kotlin.math.roundToInt

/**
 * Today's number as a white mask the size of the cookie, for the widget to tint over it. Glance can
 * only center a text view, whose font padding and the digits' own shapes leave the number visibly
 * off center; here the number is centered on its actual outline. Being a mask, it still switches
 * color with light and dark mode through the tint.
 */
internal object CalendarWidgetTodayBadge {
    /** The number's glyphs take at most this share of the badge, so it sits clear of the lobes. */
    private const val MAX_TEXT_HEIGHT_FRACTION = 0.34f
    private const val MAX_TEXT_WIDTH_FRACTION = 0.5f

    /** Masks for a few sizes; each is small, and one is drawn per redraw. */
    private val cache = LruCache<String, Bitmap>(8)

    /** The mask for [number] in a [sizeDp] square, at most [textSp] (scaled by the user's font size). */
    fun numberMask(
        context: Context,
        number: String,
        sizeDp: Float,
        textSp: Float,
    ): Bitmap {
        val resources = context.resources
        val density = resources.displayMetrics.density
        val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(1)
        val textPx = textSp * density * resources.configuration.fontScale
        val key = "$number|$sizePx|$textPx"
        cache.get(key)?.let { return it }

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = textPx
            }
        val bounds = Rect()
        paint.getTextBounds(number, 0, number.length, bounds)
        // Shrinks the number when its glyphs would crowd the badge.
        val fit =
            minOf(
                1f,
                sizePx * MAX_TEXT_HEIGHT_FRACTION / bounds.height().coerceAtLeast(1),
                sizePx * MAX_TEXT_WIDTH_FRACTION / bounds.width().coerceAtLeast(1),
            )
        if (fit < 1f) {
            paint.textSize = textPx * fit
            paint.getTextBounds(number, 0, number.length, bounds)
        }
        // Centers the glyphs' outline, not the advance box or the line's ascent and descent.
        canvas.drawText(number, sizePx / 2f - bounds.exactCenterX(), sizePx / 2f - bounds.exactCenterY(), paint)
        cache.put(key, bitmap)
        return bitmap
    }
}
