package com.tk.quicksearch.search.apps

import android.graphics.Color as AndroidColor
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.tk.quicksearch.shared.ui.theme.AppShapes
import kotlin.math.roundToInt

/**
 * The outline app icons are drawn with, for tiles that sit beside them such as folders: round for
 * themed icons, the user's corner radius when the icon shape is forced, otherwise the device's own
 * icon shape. Icon packs can mix shapes, so they use the device's shape too.
 */
@Composable
internal fun rememberAppIconContainerShape(
    appIconShape: AppIconShape,
    showsThemedIcons: Boolean,
): Shape {
    val maskShape = rememberAppIconMaskShape()
    return when {
        showsThemedIcons && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> AppShapes.full
        appIconShape == AppIconShape.CIRCLE -> maskShape
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> SystemIconShape
        else -> AppShapes.large
    }
}

/** The mask the system applies to adaptive icons, scaled to the drawn size. */
@RequiresApi(Build.VERSION_CODES.O)
private object SystemIconShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val icon = AdaptiveIconDrawable(ColorDrawable(AndroidColor.TRANSPARENT), null)
        icon.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
        // Copied because the drawable owns the path it returns.
        return Outline.Generic(Path().apply { addPath(icon.iconMask.asComposePath()) })
    }
}
