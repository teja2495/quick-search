package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppThemeColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens

@Composable
internal fun SearchScreenBackground(
    showWallpaperBackground: Boolean,
    wallpaperBitmap: ImageBitmap?,
    wallpaperBackgroundAlpha: Float,
    wallpaperBlurRadius: Float,
    backgroundTransitionDurationMillis: Int = AppMotion.DurationLarge,
    animateBlurRadius: Boolean = true,
    fallbackBackgroundAlpha: Float = 1f,
    useGradientFallback: Boolean = false,
    appTheme: AppTheme = AppTheme.MONOCHROME,
    overlayThemeIntensity: Float = UiPreferences.DEFAULT_OVERLAY_THEME_INTENSITY,
    amoledThemeEnabled: Boolean = false,
    wallpaperFixedHeight: Dp? = null,
    publishFrostedCards: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // Check if we're in dark mode by checking the background color luminance
    val backgroundColor = MaterialTheme.colorScheme.background
    val isDarkMode =
        remember(backgroundColor) {
            // Calculate relative luminance (0 = black, 1 = white)
            // Using the standard formula: 0.299*R + 0.587*G + 0.114*B
            val luminance =
                backgroundColor.red * DesignTokens.LuminanceRedCoefficient +
                    backgroundColor.green * DesignTokens.LuminanceGreenCoefficient +
                    backgroundColor.blue * DesignTokens.LuminanceBlueCoefficient
            luminance < DesignTokens.DarkModeLuminanceThreshold
        }

    val hasWallpaperLayer = showWallpaperBackground && wallpaperBitmap != null
    val overlayAlpha = wallpaperBackgroundAlpha.coerceIn(0f, 1f)
    val blurRadius = wallpaperBlurRadius.coerceIn(0f, UiPreferences.MAX_WALLPAPER_BLUR_RADIUS)
    val fallbackAlpha = fallbackBackgroundAlpha.coerceIn(0f, 1f)
    val backgroundTransitionDuration = backgroundTransitionDurationMillis.coerceAtLeast(0)

    val wallpaperLayerAlpha by
        animateFloatAsState(
            targetValue = if (hasWallpaperLayer) 1f else 0f,
            animationSpec = tween(durationMillis = backgroundTransitionDuration, easing = AppMotion.EmphasizedEasing),
            label = "wallpaperLayerAlpha",
        )
    val fallbackLayerAlpha by
        animateFloatAsState(
            targetValue = if (hasWallpaperLayer) 0f else 1f,
            animationSpec = tween(durationMillis = backgroundTransitionDuration, easing = AppMotion.EmphasizedEasing),
            label = "fallbackLayerAlpha",
        )
    val wallpaperOverlayAlpha by
        animateFloatAsState(
            targetValue = if (hasWallpaperLayer) overlayAlpha else 0f,
            animationSpec = tween(durationMillis = backgroundTransitionDuration, easing = AppMotion.EmphasizedEasing),
            label = "wallpaperOverlayAlpha",
        )
    // The blur doesn't follow the layer's visibility: the wallpaper must appear already blurred, not
    // sharp and then blurring in. Only a change to the blur setting itself animates.
    val animatedBlurRadius by
        animateFloatAsState(
            targetValue = blurRadius,
            animationSpec = tween(durationMillis = backgroundTransitionDuration, easing = AppMotion.EmphasizedEasing),
            label = "wallpaperBlurRadius",
        )
    val effectiveBlurRadius = if (animateBlurRadius) animatedBlurRadius else blurRadius

    val frostedCardSource = if (publishFrostedCards) LocalFrostedCardSource.current else null
    if (publishFrostedCards) {
        PublishFrostedWallpaper(
            wallpaperBitmap = wallpaperBitmap,
            enabled = hasWallpaperLayer,
            tint = AppColors.WallpaperOverlayTint.copy(alpha = wallpaperOverlayAlpha),
            alpha = wallpaperLayerAlpha,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        val fallbackModifier =
            if (useGradientFallback) {
                if (amoledThemeEnabled && isDarkMode) {
                    Modifier.fillMaxSize().background(Color.Black)
                } else {
                    val fallbackGradientBrush =
                        Brush.linearGradient(
                            colors =
                                AppThemeColors(
                                    theme = appTheme,
                                    isDarkMode = isDarkMode,
                                    alpha = fallbackAlpha,
                                    intensity = overlayThemeIntensity,
                                ),
                            start = Offset.Zero,
                            end = Offset(1800f, 2200f),
                        )
                    Modifier
                        .fillMaxSize()
                        .background(fallbackGradientBrush)
                        .background(
                            Brush.verticalGradient(
                                colors = AppColors.ThemeFallbackGradientScrimColors,
                            )
                        )
                }
            } else {
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = fallbackAlpha))
            }

        Box(
            modifier = fallbackModifier.graphicsLayer(alpha = fallbackLayerAlpha),
        )

        wallpaperBitmap?.let { bitmap ->
            if (wallpaperLayerAlpha > 0f) {
                val wallpaperModifier =
                    if (wallpaperFixedHeight != null) {
                        Modifier.fillMaxWidth().height(wallpaperFixedHeight)
                    } else {
                        Modifier.fillMaxSize()
                    }
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier =
                        wallpaperModifier
                            .frostedWallpaperAnchor(frostedCardSource)
                            .blur(radius = effectiveBlurRadius.dp)
                            .graphicsLayer(alpha = wallpaperLayerAlpha),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                )

                // Tint overlay (dark mode: darken, light mode: lighten)
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(AppColors.WallpaperOverlayTint.copy(alpha = wallpaperOverlayAlpha))
                            .graphicsLayer(alpha = wallpaperLayerAlpha),
                )
            }
        }
    }
}
