package com.tk.quicksearch.widgets.widgetConfigScreen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.CUSTOM_APP_THEME_PALETTES
import com.tk.quicksearch.settings.appearanceSettings.ThemePaletteDrawer
import com.tk.quicksearch.settings.appearanceSettings.colorfulPreviewColors
import com.tk.quicksearch.shared.ui.theme.LocalDeviceDynamicColorsActive
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.AppThemeColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.NEUTRAL_APP_THEME_INTENSITY
import com.tk.quicksearch.widgets.utils.BorderColorOption
import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.WidgetTheme

/**
 * Background theme tile shared by every widget's settings: Light / Dark / System, then Device
 * (Material You, Android 12+, while the app's Material You theme is on), Colorful (a palette from the drawer) and Custom (the color picker).
 * [onBackgroundChange] lets a widget adjust the new state, such as making its text automatic.
 */
@Composable
internal fun WidgetBackgroundThemeTile(
    state: WidgetPreferences,
    index: Int,
    count: Int,
    onStateChange: (WidgetPreferences) -> Unit,
    onBackgroundChange: (WidgetPreferences) -> WidgetPreferences = { it },
) {
    val context = LocalContext.current
    val isDarkMode = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // Offered while the app uses Material You, or while a widget still has it.
    val showDeviceOption =
        WidgetMaterialYou.isAvailable && (LocalDeviceDynamicColorsActive.current || state.useDeviceThemeBackground)
    val deviceBrush =
        remember(isDarkMode, showDeviceOption) {
            if (showDeviceOption) {
                val scheme = if (isDarkMode) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                Brush.linearGradient(listOf(scheme.primary, scheme.secondary))
            } else {
                null
            }
        }
    // A widget stores a palette as its first gradient color, picked in light or dark mode.
    val selectedPalette =
        remember(state.backgroundColor, state.useDeviceThemeBackground) {
            state.backgroundColor?.takeUnless { state.useDeviceThemeBackground }?.let { argb ->
                CUSTOM_APP_THEME_PALETTES.firstOrNull { palette ->
                    listOf(false, true).any { dark -> AppThemeColors(palette, isDarkMode = dark).first().toArgb() == argb }
                }
            }
        }
    val colorfulBrush =
        remember(selectedPalette, isDarkMode) {
            Brush.linearGradient(
                selectedPalette?.let { AppThemeColors(it, isDarkMode = isDarkMode) }
                    ?: colorfulPreviewColors(isDarkMode),
            )
        }
    val isCustomSelected = !state.useDeviceThemeBackground && state.backgroundColor != null && selectedPalette == null
    var showPaletteDrawer by rememberSaveable { mutableStateOf(false) }
    var showCustomColorDialog by rememberSaveable { mutableStateOf(false) }

    fun applyBackground(updated: WidgetPreferences) {
        // A Device border follows the Device background; it falls back to black without it. Custom
        // and Accent borders stay as they are.
        val borderColorOption =
            when {
                updated.useDeviceThemeBackground && !state.useDeviceThemeBackground &&
                    state.borderColorOption != BorderColorOption.CUSTOM &&
                    state.borderColorOption != BorderColorOption.ACCENT -> BorderColorOption.DEVICE_THEME
                !updated.useDeviceThemeBackground && updated.borderColorOption == BorderColorOption.DEVICE_THEME ->
                    BorderColorOption.BLACK
                else -> updated.borderColorOption
            }
        onStateChange(onBackgroundChange(updated.copy(borderColorOption = borderColorOption)))
    }

    WidgetSettingTile(title = stringResource(R.string.settings_app_theme_title), index = index, count = count) {
        ThemeChoiceSegmentedButtonRow(
            selectedTheme = if (state.backgroundColor == null && !state.useDeviceThemeBackground) state.theme else null,
            onSelectionChange = {
                applyBackground(state.copy(theme = it, backgroundColor = null, useDeviceThemeBackground = false))
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        ) {
            if (deviceBrush != null) {
                ThemeColorOptionChip(
                    modifier = Modifier.weight(1f),
                    brush = deviceBrush,
                    selected = state.useDeviceThemeBackground,
                    label = stringResource(R.string.common_theme_device),
                    onClick = {
                        // Light or dark with the system, on the wallpaper-tinted surface.
                        applyBackground(
                            state.copy(theme = WidgetTheme.SYSTEM, backgroundColor = null, useDeviceThemeBackground = true),
                        )
                    },
                )
            }
            ThemeColorOptionChip(
                modifier = Modifier.weight(1f),
                brush = colorfulBrush,
                selected = selectedPalette != null,
                label = stringResource(R.string.settings_app_theme_colorful),
                onClick = { showPaletteDrawer = true },
                icon = {
                    Icon(
                        imageVector = MaterialSymbols.Palette,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(DesignTokens.IconSizeSmall),
                    )
                },
            )
            ThemeColorOptionChip(
                modifier = Modifier.weight(1f),
                color = if (isCustomSelected) Color(state.backgroundColor) else null,
                selected = isCustomSelected,
                onClick = { showCustomColorDialog = true },
                label = stringResource(R.string.common_custom),
                icon = {
                    Icon(
                        imageVector = MaterialSymbols.PaletteOutlined,
                        contentDescription = null,
                        tint = AppColors.Accent,
                        modifier = Modifier.size(DesignTokens.IconSizeSmall),
                    )
                },
            )
        }
    }

    if (showPaletteDrawer) {
        // Stays open after a pick so palettes can be compared in the preview above.
        ThemePaletteDrawer(
            selectedTheme = selectedPalette,
            isDarkMode = isDarkMode,
            intensity = NEUTRAL_APP_THEME_INTENSITY,
            onPaletteSelected = { palette ->
                applyBackground(
                    state.copy(
                        backgroundColor = AppThemeColors(palette, isDarkMode = isDarkMode).first().toArgb(),
                        useDeviceThemeBackground = false,
                    ),
                )
            },
            onDismissRequest = { showPaletteDrawer = false },
        )
    }

    if (showCustomColorDialog) {
        WidgetColorPickerDialog(
            initialColor = state.backgroundColor?.let(::Color) ?: MaterialTheme.colorScheme.primary,
            onDismiss = { showCustomColorDialog = false },
            onConfirm = { color ->
                applyBackground(state.copy(backgroundColor = color.toArgb(), useDeviceThemeBackground = false))
                showCustomColorDialog = false
            },
        )
    }
}

@Composable
private fun ThemeColorOptionChip(
    modifier: Modifier = Modifier,
    color: Color? = null,
    brush: Brush? = null,
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    icon: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(AppShapes.large)
                    .then(
                        if (brush != null) {
                            Modifier.background(brush = brush)
                        } else {
                            Modifier.background(color ?: AppColors.AccentTintTonal)
                        },
                    )
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) AppColors.Accent else MaterialTheme.colorScheme.outlineVariant,
                        shape = AppShapes.large,
                    ).selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                    .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier =
                        Modifier
                            .size(DesignTokens.IconSize)
                            .clip(AppShapes.full)
                            .background(AppColors.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Check,
                        contentDescription = null,
                        tint = AppColors.OnAccent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                icon?.invoke()
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
