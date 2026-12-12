package com.tk.quicksearch.widgetsPanel

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.children
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.roundToInt

private val widgetPreviewInflationDispatcher =
    Executors.newFixedThreadPool(
        Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
    ) { runnable ->
        Thread(runnable, "WidgetPreviewInflate").apply { isDaemon = true }
    }.asCoroutineDispatcher()

/** Shows a widget's preview layout at [widgetSizePx], scaled down so all of it fits. */
@Composable
internal fun WidgetRemoteViewsPreview(
    packageName: String,
    layoutRes: Int,
    widgetSizePx: IntSize,
    fallbackIcon: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val inflatedState by produceState<Pair<Boolean, View?>>(
        initialValue = false to null,
        context,
        packageName,
        layoutRes,
    ) {
        fun inflate(): View? =
            runCatching { RemoteViews(packageName, layoutRes).apply(context, FrameLayout(context)) }.getOrNull()
        // Retry on the main thread when background inflation fails.
        value = true to (withContext(widgetPreviewInflationDispatcher) { inflate() } ?: inflate())
    }
    if (!inflatedState.first) {
        Box(modifier = modifier)
        return
    }
    val inflated = inflatedState.second
    if (inflated != null) {
        key(inflated) {
            AndroidView(
                modifier = modifier,
                factory = { ctx ->
                    ScaledWidgetPreviewLayout(ctx).apply {
                        (inflated.parent as? ViewGroup)?.removeView(inflated)
                        // Keeps the size the preview layout declares for its root.
                        addView(inflated)
                    }
                },
                update = { container -> container.widgetSizePx = widgetSizePx },
                onRelease = { container -> container.removeAllViews() },
            )
        }
    } else if (fallbackIcon != null) {
        BitmapImage(
            bitmap = fallbackIcon,
            contentDescription = null,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier)
    }
}

/**
 * Lays its child out at the widget's real size (taller if its content needs it) rather than the
 * space available, then scales it down to fit and centers it, so no part of it is cut off.
 */
private class ScaledWidgetPreviewLayout(context: Context) : FrameLayout(context) {
    var widgetSizePx: IntSize = IntSize.Zero
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            MeasureSpec.getSize(heightMeasureSpec),
        )
        val child = getChildAt(0) ?: return
        val params = child.layoutParams
        val childWidth = params.width.takeIf { it > 0 } ?: widgetSizePx.width
        val widthSpec = MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY)
        if (params.height > 0) {
            child.measure(widthSpec, MeasureSpec.makeMeasureSpec(params.height, MeasureSpec.EXACTLY))
            return
        }
        val wrapsContent = params.height == ViewGroup.LayoutParams.WRAP_CONTENT
        if (!child.hasFlexibleHeightImage()) {
            // Content taller than the widget's slot would be cut off, so let the preview grow to it.
            child.measure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val contentHeight = child.measuredHeight
            if (contentHeight >= widgetSizePx.height || (wrapsContent && contentHeight > 0)) {
                child.measure(widthSpec, MeasureSpec.makeMeasureSpec(contentHeight, MeasureSpec.EXACTLY))
                return
            }
        }
        val heightMode = if (wrapsContent) MeasureSpec.AT_MOST else MeasureSpec.EXACTLY
        child.measure(widthSpec, MeasureSpec.makeMeasureSpec(widgetSizePx.height, heightMode))
    }

    /**
     * An image without a fixed height reports its full source height when unconstrained, which says
     * nothing about how tall the widget's content is; it fits whatever slot it is given.
     */
    private fun View.hasFlexibleHeightImage(): Boolean =
        when (this) {
            is ImageView -> visibility != View.GONE && layoutParams.height <= 0
            is ViewGroup -> visibility != View.GONE && children.any { it.hasFlexibleHeightImage() }
            else -> false
        }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val child = getChildAt(0) ?: return
        val childWidth = child.measuredWidth
        val childHeight = child.measuredHeight
        if (childWidth == 0 || childHeight == 0) return
        val scale = minOf(1f, width.toFloat() / childWidth, height.toFloat() / childHeight)
        child.pivotX = 0f
        child.pivotY = 0f
        child.scaleX = scale
        child.scaleY = scale
        val childLeft = ((width - childWidth * scale) / 2f).roundToInt()
        val childTop = ((height - childHeight * scale) / 2f).roundToInt()
        child.layout(childLeft, childTop, childLeft + childWidth, childTop + childHeight)
    }
}
