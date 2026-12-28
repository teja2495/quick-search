package com.tk.quicksearch.search.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import com.tk.quicksearch.search.data.preferences.UiPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import android.graphics.Color as AndroidColor

/**
 * Zoom factor when rasterizing adaptive icons for a forced mask. Keep this slightly above 1.0
 * so masked icons look full, but avoid excessive zoom that can clip edge glyphs on some apps.
 */
private const val MaskedAdaptiveIconContentScale = 1.42f

// Process-wide so every surface and the icon cache key agree. Null until first read from
// preferences or seeded by the startup snapshot (which also re-seeds it after a backup import).
private val appIconCornerPercentFlow = MutableStateFlow<Int?>(null)

/** Corner radius of masked app icons as a percent of the icon size; 50 is a circle. */
internal fun appIconCornerPercent(context: Context): Int =
    appIconCornerPercentFlow.value
        ?: UiPreferences.normalizeAppIconCornerPercent(iconPreferences(context).getAppIconCornerPercent())
            .also { appIconCornerPercentFlow.compareAndSet(null, it) }

/** Updates the corner radius used by masked app icons; icons re-render with the new mask. */
fun setAppIconCornerPercent(percent: Int) {
    appIconCornerPercentFlow.value = UiPreferences.normalizeAppIconCornerPercent(percent)
}

@Composable
fun rememberAppIconCornerPercent(): Int {
    val context = LocalContext.current
    val initial = remember(context) { appIconCornerPercent(context) }
    val percent by appIconCornerPercentFlow.collectAsState()
    return percent ?: initial
}

/** Compose clip shape matching the bitmap mask applied when the app icon shape is forced. */
@Composable
fun rememberAppIconMaskShape(): RoundedCornerShape {
    val percent = rememberAppIconCornerPercent()
    return remember(percent) { RoundedCornerShape(percent) }
}

private fun Canvas.drawMaskShape(
    size: Float,
    cornerPercent: Int,
    paint: Paint,
) {
    val radius = size * cornerPercent / 100f
    drawRoundRect(0f, 0f, size, size, radius, radius, paint)
}

/**
 * Fits an icon that brings its own shape (legacy icon, icon pack icon, or a legacy icon the system
 * wrapped as adaptive) into the mask. Transparent padding is trimmed first. When the icon's shape
 * covers the whole mask outline it is scaled to fill the mask; otherwise it is shrunk to fit inside
 * the mask, on a white mask-shaped plate when [fillBackground] is set (like the launcher's legacy
 * icon treatment), so no part of it is cut off.
 *
 * Without [fillBackground] (icon packs), an icon on its own plate always fills the mask, even when
 * the plate is translucent or rounder than the mask. Shrinking those made them smaller than the
 * other icons beside them.
 */
internal fun Bitmap.maskCropped(
    cornerPercent: Int,
    fillBackground: Boolean = false,
    outputSize: Int = maxOf(width, height),
): Bitmap {
    val output = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val content = opaqueContentBounds() ?: return output
    val size = outputSize.toFloat()
    val fillsMask =
        coversMaskOutline(content, cornerPercent) ||
            (!fillBackground && coversMaskOutline(content, CircleCornerPercent, ContentAlphaThreshold + 1))
    if (fillsMask || fillBackground) {
        paint.color = AndroidColor.WHITE
        canvas.drawMaskShape(size, cornerPercent, paint)
        paint.xfermode = PorterDuffXfermode(if (fillsMask) PorterDuff.Mode.SRC_IN else PorterDuff.Mode.SRC_ATOP)
    }
    val dest = if (fillsMask) RectF(0f, 0f, size, size) else fittedInsideMask(content, size, cornerPercent)
    canvas.drawBitmap(this, Rect(content), dest, paint)
    return output
}

/** Bounds of the pixels that are not (nearly) transparent, or null for an empty bitmap. */
private fun Bitmap.opaqueContentBounds(): Rect? {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (y in 0 until height) {
        val row = y * width
        for (x in 0 until width) {
            if (AndroidColor.alpha(pixels[row + x]) > ContentAlphaThreshold) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    return if (right < 0) null else Rect(left, top, right + 1, bottom + 1)
}

/**
 * True when the icon's alpha is at least [minAlpha] all along the mask outline (inset slightly) once
 * [content] is stretched to the mask, i.e. its own shape fully contains the mask and filling it cuts
 * no detail.
 */
private fun Bitmap.coversMaskOutline(
    content: Rect,
    cornerPercent: Int,
    minAlpha: Int = OpaqueAlphaThreshold,
): Boolean {
    val size = minOf(content.width(), content.height()).toFloat()
    if (size < 8f || content.width() * 10 < content.height() * 9 || content.height() * 10 < content.width() * 9) {
        return false
    }
    val inset = size * OutlineSampleInset
    val inner = size - 2 * inset
    val radius = inner * cornerPercent / 100f
    val outline = Path().apply { addRoundRect(RectF(inset, inset, inset + inner, inset + inner), radius, radius, Path.Direction.CW) }
    val measure = PathMeasure(outline, true)
    val point = FloatArray(2)
    var opaque = 0
    for (i in 0 until OutlineSamples) {
        measure.getPosTan(measure.length * i / OutlineSamples, point, null)
        val x = (content.left + point[0] * content.width() / size).toInt().coerceIn(0, width - 1)
        val y = (content.top + point[1] * content.height() / size).toInt().coerceIn(0, height - 1)
        if (AndroidColor.alpha(getPixel(x, y)) >= minAlpha) opaque++
    }
    return opaque >= OutlineSamples * OutlineOpaqueFraction
}

/** Centers [content] inside the mask so its bounding box stays within the rounded shape. */
private fun fittedInsideMask(
    content: Rect,
    size: Float,
    cornerPercent: Int,
): RectF {
    // A square's corner reaches into a rounded corner of radius r by r * (1 - 1/sqrt(2)) per side.
    val cornerInset = size * cornerPercent / 100f * (1f - 1f / kotlin.math.sqrt(2f))
    val box = (size - 2 * cornerInset) * FittedContentScale
    val scale = box / maxOf(content.width(), content.height())
    val w = content.width() * scale
    val h = content.height() * scale
    return RectF((size - w) / 2f, (size - h) / 2f, (size + w) / 2f, (size + h) / 2f)
}

// Any plate, from square to circle, covers the outline of the circle inscribed in its bounds.
private const val CircleCornerPercent = 50
private const val ContentAlphaThreshold = 24
private const val OpaqueAlphaThreshold = 200
private const val OutlineSamples = 48
private const val OutlineSampleInset = 0.03f
private const val OutlineOpaqueFraction = 0.95f
private const val FittedContentScale = 0.92f

/**
 * Rasterizes [drawable]; with [maskCornerPercent] set, applies that rounded mask itself. Layers are
 * drawn at the zoomed size rather than scaled afterwards, so vector icons stay sharp. Adaptive icons
 * whose visible area is not opaque up to the mask (typically legacy icons the system wrapped in an
 * adaptive container) are fitted like legacy icons instead of zoomed and clipped.
 */
@RequiresApi(Build.VERSION_CODES.O)
internal fun adaptiveToBitmap(
    drawable: AdaptiveIconDrawable,
    targetSize: Int,
    maskCornerPercent: Int?,
): Bitmap {
    if (maskCornerPercent == null) {
        return drawable.toBitmap(width = targetSize, height = targetSize)
    }

    val zoomInset = (targetSize * (MaskedAdaptiveIconContentScale - 1f) / 2f).toInt()
    val zoomed = drawable.renderLayers(targetSize, zoomInset)
    if (zoomed.coversMaskOutline(Rect(0, 0, targetSize, targetSize), maskCornerPercent)) {
        return zoomed.maskCropped(maskCornerPercent).also { zoomed.recycle() }
    }
    zoomed.recycle()

    // Rendered at twice the size so trimming the padding around the wrapped icon does not blur it.
    val full = drawable.renderLayers(targetSize * 2, inset = 0)
    return full.maskCropped(maskCornerPercent, fillBackground = true, outputSize = targetSize).also { full.recycle() }
}

/** Draws the background and foreground layers into a [size] square, bleeding [inset] px past each edge. */
@RequiresApi(Build.VERSION_CODES.O)
private fun AdaptiveIconDrawable.renderLayers(
    size: Int,
    inset: Int,
): Bitmap {
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    listOfNotNull(background, foreground).forEach { layer ->
        val previous = Rect(layer.bounds)
        layer.setBounds(-inset, -inset, size + inset, size + inset)
        layer.draw(canvas)
        layer.bounds = previous
    }
    return bitmap
}
