package com.tk.quicksearch.shared.util

import android.app.Activity
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.luminance
import androidx.core.view.WindowCompat
import com.tk.quicksearch.search.core.AppThemeMode
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Switches light/dark system bar icons on an activity that already called enableEdgeToEdge in
 * onCreate. Don't call enableEdgeToEdge again for this: on API 35+ every call adds another
 * full-screen ProtectionLayout to the decor view, and repeated calls from composition pile them up
 * until touch, insets and drawing slow down. Bar colors stay transparent, so only icons change.
 */
fun Activity.setSystemBarsDark(dark: Boolean) {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    if (controller.isAppearanceLightStatusBars == dark) controller.isAppearanceLightStatusBars = !dark
    if (controller.isAppearanceLightNavigationBars == dark) controller.isAppearanceLightNavigationBars = !dark
}

/** Whether the app's light/dark theme is dark, resolved the same way as QuickSearchTheme. */
@Composable
fun AppThemeMode.isDarkTheme(): Boolean {
    val isSystemDarkTheme = isSystemInDarkTheme()
    return when (this) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> isSystemDarkTheme
    }
}

/**
 * Whether the wallpaper or custom image background is dark, for picking system bar icon colors.
 * Null for the theme background, or while the image's brightness is unknown, so callers fall back
 * to the theme. Rechecked on resume because the system wallpaper can change while the app is away.
 *
 * [systemWallpaperShown] says the window shows the system wallpaper behind it, so its system color
 * hints can stand in when the wallpaper itself can't be read (no permission, live wallpaper).
 */
@Composable
fun rememberBackgroundIsDark(
    backgroundSource: BackgroundSource,
    customImageUri: String?,
    systemWallpaperShown: Boolean,
): Boolean? {
    val context = LocalContext.current
    val resumeKey = rememberResumeRefreshKey()
    val isDark by
        produceState(
            initialValue = StartupBackgroundAppearance.peek(backgroundSource, customImageUri)?.isDark,
            backgroundSource,
            customImageUri,
            systemWallpaperShown,
            resumeKey,
        ) {
            value =
                if (backgroundSource == BackgroundSource.THEME) {
                    null
                } else {
                    WallpaperUtils.getBackgroundAppearance(context, backgroundSource, customImageUri)
                        ?.also { appearance ->
                            StartupBackgroundAppearance.record(context, backgroundSource, customImageUri, appearance)
                        }?.isDark
                        ?: if (backgroundSource == BackgroundSource.SYSTEM_WALLPAPER && systemWallpaperShown) {
                            systemWallpaperColorsAreDark(context)
                        } else {
                            null
                        }
                }
        }
    return isDark
}

private suspend fun systemWallpaperColorsAreDark(context: Context): Boolean? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    val colors =
        withContext(Dispatchers.IO) {
            runCatching {
                WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            }.getOrNull()
        } ?: return null
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) == 0
    } else {
        colors.primaryColor.toArgb().luminance < 0.5f
    }
}
