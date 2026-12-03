package com.tk.quicksearch.widgets.widgetConfigScreen.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.widgets.mediaControlsWidget.mediaControlsColors
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetPreferences

/**
 * Background choice for the Media Controls widget, the same tile the search widget uses. A new
 * background makes the text and icons automatic, white or black to read on it, until one is picked.
 */
@Composable
fun MediaControlsThemeSection(
    state: WidgetPreferences,
    index: Int = 0,
    count: Int = 1,
    onStateChange: (WidgetPreferences) -> Unit,
) {
    WidgetBackgroundThemeTile(
        state = state,
        index = index,
        count = count,
        onStateChange = onStateChange,
        onBackgroundChange = { it.copy(textIconColorOverride = TextIconColorOverride.THEME, customTextIconColor = null) },
    )
}

/** Text and icon color for the Media Controls widget: white, black, or a custom color. */
@Composable
fun MediaControlsTextColorSection(
    state: WidgetPreferences,
    index: Int = 0,
    count: Int = 1,
    onStateChange: (WidgetPreferences) -> Unit,
) {
    val customColor = state.customTextIconColor?.let(::Color)
    // Automatic (Material You) text shows the option it currently resolves to.
    val isWhite = state.mediaControlsColors(LocalContext.current, isSystemInDarkTheme()).content == Color.White
    ColorChoiceSection(
        title = stringResource(R.string.widget_text_icon_color),
        index = index,
        count = count,
        firstLabel = stringResource(R.string.widget_text_icon_color_white),
        firstIcon = MaterialSymbols.LightMode,
        firstSelected = customColor == null && isWhite,
        onFirstClick = {
            onStateChange(state.copy(textIconColorOverride = TextIconColorOverride.WHITE, customTextIconColor = null))
        },
        secondLabel = stringResource(R.string.widget_text_icon_color_black),
        secondIcon = MaterialSymbols.DarkMode,
        secondSelected = customColor == null && !isWhite,
        onSecondClick = {
            onStateChange(state.copy(textIconColorOverride = TextIconColorOverride.BLACK, customTextIconColor = null))
        },
        customColor = customColor,
        pickerInitialColor =
            customColor
                ?: if (state.textIconColorOverride == TextIconColorOverride.BLACK) Color.Black else Color.White,
        onCustomColorPicked = { onStateChange(state.copy(customTextIconColor = it.toArgb())) },
    )
}

/** Two fixed choices plus Custom, which opens the color picker and shows the picked color. */
@Composable
private fun ColorChoiceSection(
    title: String,
    index: Int,
    count: Int,
    firstLabel: String,
    firstIcon: ImageVector? = null,
    firstSelected: Boolean,
    onFirstClick: () -> Unit,
    secondLabel: String,
    secondIcon: ImageVector? = null,
    secondSelected: Boolean,
    onSecondClick: () -> Unit,
    customColor: Color?,
    pickerInitialColor: Color,
    onCustomColorPicked: (Color) -> Unit,
) {
    WidgetSettingTile(title = title, index = index, count = count) {
        WidgetColorChoiceGroup(
            options =
                listOf(
                    ChoiceOption(FIRST_CHOICE, firstLabel, icon = firstIcon),
                    ChoiceOption(SECOND_CHOICE, secondLabel, icon = secondIcon),
                ),
            selected =
                when {
                    firstSelected -> FIRST_CHOICE
                    secondSelected -> SECOND_CHOICE
                    else -> null
                },
            onSelect = { if (it == FIRST_CHOICE) onFirstClick() else onSecondClick() },
            customColor = customColor,
            pickerInitialColor = pickerInitialColor,
            onCustomColorPicked = onCustomColorPicked,
        )
    }
}

private const val FIRST_CHOICE = "first"
private const val SECOND_CHOICE = "second"
