package com.tk.quicksearch.widgets.widgetConfigScreen.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.widgets.utils.LocalWidgetAccent
import com.tk.quicksearch.widgets.utils.OuterLayerColor
import com.tk.quicksearch.widgets.utils.WidgetPreferences

/**
 * Color of the search bar's outer layer, the pill holding the bar and its side buttons: the theme
 * background, the app's accent (only while one can be read, see [LocalWidgetAccent]), or a custom
 * color. A tile at [index] of [count] in the caller's group.
 */
@Composable
fun WidgetOuterLayerColorSection(
    state: WidgetPreferences,
    index: Int,
    count: Int,
    onStateChange: (WidgetPreferences) -> Unit,
) {
    val accentColor = LocalWidgetAccent.current?.color(LocalContext.current, isSystemInDarkTheme())
    val customColor = state.customOuterLayerColor?.let(::Color)
    WidgetSettingTile(title = stringResource(R.string.widget_outer_layer_color), index = index, count = count) {
        WidgetColorChoiceGroup(
            options =
                listOfNotNull(
                    ChoiceOption(OuterLayerColor.THEME.value, stringResource(R.string.settings_app_theme_title)),
                    accentColor?.let {
                        ChoiceOption(
                            OuterLayerColor.ACCENT.value,
                            stringResource(R.string.settings_search_bar_color_accent),
                            swatch = it,
                        )
                    },
                ),
            selected = state.outerLayerColor.value,
            onSelect = { value ->
                OuterLayerColor.entries.find { it.value == value }?.let {
                    onStateChange(state.copy(outerLayerColor = it, customOuterLayerColor = null))
                }
            },
            customColor = customColor,
            pickerInitialColor = customColor ?: accentColor ?: MaterialTheme.colorScheme.primary,
            onCustomColorPicked = { onStateChange(state.copy(customOuterLayerColor = it.toArgb())) },
        )
    }
}
