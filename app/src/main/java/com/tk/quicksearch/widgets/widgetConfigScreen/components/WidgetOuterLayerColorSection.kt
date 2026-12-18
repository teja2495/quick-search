package com.tk.quicksearch.widgets.widgetConfigScreen.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.widgets.utils.LocalWidgetAccent
import com.tk.quicksearch.widgets.utils.OuterLayerColor
import com.tk.quicksearch.widgets.utils.WidgetPreferences

/**
 * Color of the search bar's outer layer, the pill holding the bar and its side buttons: the theme
 * background or the app's accent. A tile at [index] of [count] in the caller's group; the caller
 * shows it only while an accent can be read ([LocalWidgetAccent]).
 */
@Composable
fun WidgetOuterLayerColorSection(
    state: WidgetPreferences,
    index: Int,
    count: Int,
    onStateChange: (WidgetPreferences) -> Unit,
) {
    val accent = LocalWidgetAccent.current
    WidgetSettingTile(title = stringResource(R.string.widget_outer_layer_color), index = index, count = count) {
        ConnectedChoiceGroup(
            options =
                listOf(
                    ChoiceOption(OuterLayerColor.THEME, stringResource(R.string.settings_app_theme_title)),
                    ChoiceOption(
                        OuterLayerColor.ACCENT,
                        stringResource(R.string.settings_search_bar_color_accent),
                        swatch = accent?.color(LocalContext.current, isSystemInDarkTheme()),
                    ),
                ),
            selected = state.outerLayerColor,
            onSelect = { onStateChange(state.copy(outerLayerColor = it)) },
        )
    }
}
