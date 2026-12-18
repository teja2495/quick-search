package com.tk.quicksearch.widgets.widgetConfigScreen.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.widgets.searchWidget.MicAction
import com.tk.quicksearch.widgets.utils.BorderColorOption
import com.tk.quicksearch.widgets.utils.SearchIconDisplay
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.LocalWidgetAccent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.widgets.utils.WidgetTheme

/** Light, Dark or System; nothing is selected while a background color overrides the theme. */
@Composable
fun ThemeChoiceSegmentedButtonRow(
    selectedTheme: WidgetTheme?,
    onSelectionChange: (WidgetTheme) -> Unit,
) {
    ConnectedChoiceGroup<WidgetTheme?>(
        options =
            listOf(
                ChoiceOption(WidgetTheme.LIGHT, stringResource(R.string.common_theme_light)),
                ChoiceOption(WidgetTheme.DARK, stringResource(R.string.common_theme_dark)),
                ChoiceOption(WidgetTheme.SYSTEM, stringResource(R.string.common_theme_system)),
            ),
        selected = selectedTheme,
        onSelect = { it?.let(onSelectionChange) },
    )
}

@Composable
fun SearchIconChoiceSegmentedButtonRow(
    selectedDisplay: SearchIconDisplay,
    onSelectionChange: (SearchIconDisplay) -> Unit,
) {
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(SearchIconDisplay.LEFT, stringResource(R.string.widget_icon_left)),
                ChoiceOption(SearchIconDisplay.CENTER, stringResource(R.string.widget_icon_center)),
                ChoiceOption(SearchIconDisplay.OFF, stringResource(R.string.widget_icon_off)),
            ),
        selected = selectedDisplay,
        onSelect = onSelectionChange,
    )
}

@Composable
fun MicActionChoiceSegmentedButtonRow(
    selectedAction: MicAction,
    onSelectionChange: (MicAction) -> Unit,
) {
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(MicAction.DEFAULT_VOICE_SEARCH, stringResource(R.string.widget_mic_action_default)),
                ChoiceOption(MicAction.DIGITAL_ASSISTANT, stringResource(R.string.widget_mic_action_digital_assistant)),
                ChoiceOption(MicAction.OFF, stringResource(R.string.widget_icon_off)),
            ),
        selected = selectedAction,
        onSelect = onSelectionChange,
    )
}

@Composable
fun TextIconColorChoiceSegmentedButtonRow(
    selectedOverride: TextIconColorOverride,
    onSelectionChange: (TextIconColorOverride) -> Unit,
) {
    val accent =
        if (LocalWidgetAccent.current != null) listOf(accentChoiceOption(TextIconColorOverride.ACCENT)) else emptyList()
    ConnectedChoiceGroup(
        options =
            listOf(ChoiceOption(TextIconColorOverride.THEME, stringResource(R.string.settings_app_theme_title))) +
                accent +
                ChoiceOption(
                    TextIconColorOverride.WHITE,
                    stringResource(R.string.widget_text_icon_color_white),
                    icon = MaterialSymbols.LightMode,
                ) +
                ChoiceOption(
                    TextIconColorOverride.BLACK,
                    stringResource(R.string.widget_text_icon_color_black),
                    icon = MaterialSymbols.DarkMode,
                ),
        selected = selectedOverride,
        onSelect = onSelectionChange,
    )
}

/** The wallpaper accent choice, shown with the accent as its swatch. */
@Composable
private fun <T> accentChoiceOption(value: T): ChoiceOption<T> =
    ChoiceOption(
        value,
        stringResource(R.string.settings_search_bar_color_accent),
        swatch = LocalWidgetAccent.current?.color(LocalContext.current, isSystemInDarkTheme()),
    )

/**
 * Border color choice: Accent where the wallpaper accent can be read, White, Black (or Device with
 * the device theme background) and Custom. Custom shows a palette icon until a color is saved, then
 * that color as a swatch.
 */
@Composable
fun BorderColorChoiceSegmentedButtonRow(
    selectedOption: BorderColorOption,
    customColor: Color?,
    useDeviceTheme: Boolean,
    onDeviceThemeClick: () -> Unit,
    onWhiteClick: () -> Unit,
    onBlackClick: () -> Unit,
    onCustomClick: () -> Unit,
    onAccentClick: () -> Unit,
) {
    val accent =
        if (LocalWidgetAccent.current != null) listOf(accentChoiceOption(BorderColorOption.ACCENT)) else emptyList()
    val fixed =
        if (useDeviceTheme) {
            listOf(ChoiceOption(BorderColorOption.DEVICE_THEME, stringResource(R.string.common_theme_device)))
        } else {
            listOf(
                ChoiceOption(
                    BorderColorOption.WHITE,
                    stringResource(R.string.widget_text_icon_color_white),
                    icon = MaterialSymbols.LightMode,
                ),
                ChoiceOption(
                    BorderColorOption.BLACK,
                    stringResource(R.string.widget_text_icon_color_black),
                    icon = MaterialSymbols.DarkMode,
                ),
            )
        }
    ConnectedChoiceGroup(
        options =
            accent + fixed +
                ChoiceOption(
                    BorderColorOption.CUSTOM,
                    stringResource(R.string.common_custom),
                    icon = if (customColor == null) MaterialSymbols.PaletteOutlined else null,
                    swatch = customColor,
                ),
        selected = selectedOption,
        onSelect = { option ->
            when (option) {
                BorderColorOption.DEVICE_THEME -> onDeviceThemeClick()
                BorderColorOption.WHITE -> onWhiteClick()
                BorderColorOption.BLACK -> onBlackClick()
                BorderColorOption.CUSTOM -> onCustomClick()
                BorderColorOption.ACCENT -> onAccentClick()
            }
        },
    )
}
