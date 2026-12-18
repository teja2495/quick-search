package com.tk.quicksearch.widgets.widgetConfigScreen.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.widgets.utils.LocalWidgetAccent
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.widgets.utils.BorderColorOption
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetPreferences

@Composable
fun WidgetThemeSection(
    state: WidgetPreferences,
    onStateChange: (WidgetPreferences) -> Unit,
) {
    var showCustomBorderColorDialog by rememberSaveable { mutableStateOf(false) }

    // Resolve the custom border color, shown as a dot in the segmented button
    val customBorderColor: Color? =
        if (state.borderColorOption == BorderColorOption.CUSTOM) Color(state.borderColor) else null

    SegmentedGroup {
        WidgetBackgroundThemeTile(
            state = state,
            index = 0,
            count = 2,
            onStateChange = onStateChange,
            // Picking a background makes text and icons follow it again, so a white override can't
            // leave them invisible on a light background; they can still be overridden afterwards.
            // Accent already picks the shade that reads on the new background, so it stays.
            onBackgroundChange = {
                if (it.textIconColorOverride == TextIconColorOverride.ACCENT) {
                    it
                } else {
                    it.copy(textIconColorOverride = TextIconColorOverride.THEME)
                }
            },
        )
        WidgetSettingTile(title = stringResource(R.string.widget_border_color), index = 1, count = 2) {
            BorderColorChoiceSegmentedButtonRow(
                selectedOption = state.borderColorOption,
                customColor = customBorderColor,
                useDeviceTheme = state.useDeviceThemeBackground,
                onDeviceThemeClick = {
                    onStateChange(state.copy(borderColorOption = BorderColorOption.DEVICE_THEME))
                },
                onWhiteClick = {
                    onStateChange(state.copy(borderColorOption = BorderColorOption.WHITE))
                },
                onBlackClick = {
                    onStateChange(state.copy(borderColorOption = BorderColorOption.BLACK))
                },
                onCustomClick = {
                    showCustomBorderColorDialog = true
                },
                onAccentClick = {
                    onStateChange(state.copy(borderColorOption = BorderColorOption.ACCENT))
                },
            )
        }
    }

    if (showCustomBorderColorDialog) {
        WidgetColorPickerDialog(
            initialColor =
                when (state.borderColorOption) {
                    BorderColorOption.WHITE -> Color.White
                    BorderColorOption.BLACK -> Color.Black
                    BorderColorOption.CUSTOM -> Color(state.borderColor)
                    BorderColorOption.DEVICE_THEME -> MaterialTheme.colorScheme.primary
                    BorderColorOption.ACCENT ->
                        LocalWidgetAccent.current?.color(LocalContext.current, isSystemInDarkTheme())
                            ?: MaterialTheme.colorScheme.primary
                },
            onDismiss = { showCustomBorderColorDialog = false },
            onConfirm = { color ->
                onStateChange(
                    state.copy(
                        borderColor = color.toArgb(),
                        borderColorOption = BorderColorOption.CUSTOM,
                    ),
                )
                showCustomBorderColorDialog = false
            },
        )
    }
}
