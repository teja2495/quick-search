package com.tk.quicksearch.widgets.worldClockWidget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.components.TonalIconBadgeContainer
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonIcon
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonPickerDialog

/**
 * What a tap on the widget opens: the clock app by default, or anything the custom buttons picker
 * offers (an app, shortcut, contact, file, setting, note, ...).
 */
@Composable
internal fun WorldClockTapActionSection(
    tapAction: CustomWidgetButtonAction?,
    searchViewModel: SearchViewModel,
    onTapActionChange: (CustomWidgetButtonAction?) -> Unit,
) {
    val searchState by searchViewModel.uiState.collectAsState()
    val iconPackPackage = searchState.selectedIconPackPackage
    var showPicker by rememberSaveable { mutableStateOf(false) }

    SegmentedGroup {
        SegmentedTile(index = 0, count = 1, onClick = { showPicker = true }) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .padding(horizontal = DesignTokens.SpacingLarge, vertical = DesignTokens.SpacingSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            ) {
                if (tapAction == null) {
                    TonalIconBadge(icon = MaterialSymbols.Schedule)
                } else {
                    TonalIconBadgeContainer {
                        CustomWidgetButtonIcon(
                            action = tapAction,
                            iconSize = DesignTokens.IconSize,
                            iconPackPackage = iconPackPackage,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.widget_world_clock_tap_action),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = tapAction?.displayLabel() ?: stringResource(R.string.widget_world_clock_tap_action_clock),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = MaterialSymbols.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(DesignTokens.IconSize),
                )
            }
        }
    }

    if (showPicker) {
        val close = {
            showPicker = false
            searchViewModel.onQueryChange("")
        }
        CustomWidgetButtonPickerDialog(
            title = stringResource(R.string.widget_world_clock_tap_action),
            tipText = stringResource(R.string.widget_world_clock_tap_action_tip),
            currentAction = tapAction,
            searchState = searchState,
            iconPackPackage = iconPackPackage,
            onQueryChange = searchViewModel::onQueryChange,
            onDismiss = close,
            // Keeps the picker open; the card gives way to the tip once the clock app is back.
            onReset = { onTapActionChange(null) },
            onSelect = { action ->
                onTapActionChange(action)
                close()
            },
        )
    }
}
