package com.tk.quicksearch.search.apps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppCheckboxDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.SortRowIconButtonSize
import com.tk.quicksearch.shared.ui.components.sortRowIconButtonColors
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols

/**
 * The All Apps sort row's three-dot menu, styled like the row's other tonal buttons. Shown only
 * with a Private Space; it then holds the uninstall action that otherwise sits in the row.
 */
@Composable
internal fun AllAppsHeaderMenu(
    uninstallEnabled: Boolean,
    onUninstallClick: () -> Unit,
    showPrivateSpaceApps: Boolean,
    onShowPrivateSpaceAppsChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.settings_more_options_title)
    Box {
        AppIconButton(
            onClick = {
                onOpen()
                expanded = true
            },
            tooltip = label,
            style = AppIconButtonStyle.Tonal,
            colors = sortRowIconButtonColors(),
            modifier = Modifier.size(SortRowIconButtonSize),
        ) {
            Icon(imageVector = MaterialSymbols.MoreVert, contentDescription = label)
        }
        AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AppDropdownMenuItem(
                text = stringResource(R.string.all_apps_uninstall_apps),
                onClick = {
                    expanded = false
                    onUninstallClick()
                },
                icon = MaterialSymbols.DeleteOutline,
                enabled = uninstallEnabled,
            )
            AppCheckboxDropdownMenuItem(
                text = stringResource(R.string.all_apps_private_space_apps),
                checked = showPrivateSpaceApps,
                onCheckedChange = onShowPrivateSpaceAppsChange,
                leadingCheckbox = true,
            )
        }
    }
}
