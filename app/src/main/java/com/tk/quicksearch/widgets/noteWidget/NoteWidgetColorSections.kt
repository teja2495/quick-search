package com.tk.quicksearch.widgets.noteWidget

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetBackgroundThemeTile
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetSettingTile

/**
 * Background choice for the Note-style widgets (Note, At a Glance, Reminders, Countdown, World
 * Clock), the same tile the search widget uses. A new background makes the text automatic again
 * so it reads on it. A tile at [index] of [count] in the caller's group.
 */
@Composable
fun NoteWidgetBackgroundSection(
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
        onBackgroundChange = { it.copy(textIconColorOverride = TextIconColorOverride.THEME) },
    )
}

/**
 * Text color for the Note widget: white or black. Until one is picked the text is automatic, and
 * the option matching the color it currently resolves to is shown as selected.
 */
@Composable
fun NoteWidgetTextColorSection(
    state: WidgetPreferences,
    index: Int = 0,
    count: Int = 1,
    onStateChange: (WidgetPreferences) -> Unit,
) {
    val isWhite =
        NoteWidgetColors.forWidget(state, isSystemDark = isSystemInDarkTheme()).title == AppColors.WidgetTextLight

    WidgetSettingTile(title = stringResource(R.string.widget_text_color), index = index, count = count) {
        ConnectedChoiceGroup(
            options =
                listOf(
                    ChoiceOption(
                        TextIconColorOverride.WHITE,
                        stringResource(R.string.widget_text_icon_color_white),
                        icon = MaterialSymbols.LightMode,
                    ),
                    ChoiceOption(
                        TextIconColorOverride.BLACK,
                        stringResource(R.string.widget_text_icon_color_black),
                        icon = MaterialSymbols.DarkMode,
                    ),
                ),
            selected = if (isWhite) TextIconColorOverride.WHITE else TextIconColorOverride.BLACK,
            onSelect = { onStateChange(state.copy(textIconColorOverride = it)) },
        )
    }
}
