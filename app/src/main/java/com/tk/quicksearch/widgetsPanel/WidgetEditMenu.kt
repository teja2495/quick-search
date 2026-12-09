package com.tk.quicksearch.widgetsPanel

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols

/** One row of the edit badges' More menu. */
internal data class WidgetEditMenuAction(
    val icon: ImageVector,
    @StringRes val label: Int,
    val onClick: () -> Unit,
)

/** The More badge among a widget's edit badges and its menu of [actions]; hidden when there are none. */
@Composable
internal fun WidgetEditMoreMenu(
    actions: List<WidgetEditMenuAction>,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        WidgetActionButton(
            icon = MaterialSymbols.MoreVert,
            contentDescription = stringResource(R.string.settings_more_options_title),
            tint = MaterialTheme.colorScheme.onPrimary,
            background = MaterialTheme.colorScheme.primary,
            onClick = { expanded = true },
        )
        AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { action ->
                AppDropdownMenuItem(
                    text = stringResource(action.label),
                    icon = action.icon,
                    onClick = {
                        expanded = false
                        action.onClick()
                    },
                )
            }
        }
    }
}
