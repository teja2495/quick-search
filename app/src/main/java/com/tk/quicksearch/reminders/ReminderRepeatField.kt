package com.tk.quicksearch.reminders

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.customInfo.CustomInfoRepeat
import com.tk.quicksearch.customInfo.CustomInfoRepeatUnit
import com.tk.quicksearch.customInfo.CustomRepeatDialog
import com.tk.quicksearch.shared.time.ScheduleRepeat
import com.tk.quicksearch.shared.time.ScheduleRepeatUnit
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuDivider
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.settings.remindersSettings.ReminderFormValueRow

private val repeatPresets: List<ScheduleRepeat?> =
    listOf(null) + ScheduleRepeatUnit.entries.map { ScheduleRepeat(1, it) }

/**
 * The reminder form's Repeat row: shows the current rule and opens the presets (including "Does Not
 * Repeat") and "Custom" (every N days, weeks, months or years).
 */
@Composable
internal fun ReminderRepeatField(
    repeat: ScheduleRepeat?,
    onRepeatChange: (ScheduleRepeat?) -> Unit,
) {
    val resources = LocalContext.current.resources
    var menuExpanded by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }

    Box {
        ReminderFormValueRow(
            icon = MaterialSymbols.Repeat,
            value = repeat?.let { ReminderRepeat.label(resources, it) }
                ?: stringResource(R.string.custom_info_repeat_never),
            onClick = { menuExpanded = true },
        )
        AppDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            focusable = true,
        ) {
            repeatPresets.forEachIndexed { index, preset ->
                if (index > 0) AppDropdownMenuDivider()
                AppDropdownMenuItem(
                    text = preset?.let { ReminderRepeat.label(resources, it) } ?: stringResource(R.string.custom_info_repeat_never),
                    onClick = {
                        onRepeatChange(preset)
                        menuExpanded = false
                    },
                )
            }
            AppDropdownMenuDivider()
            AppDropdownMenuItem(
                text = stringResource(R.string.common_custom),
                onClick = {
                    menuExpanded = false
                    showCustomDialog = true
                },
            )
        }
    }

    if (showCustomDialog) {
        CustomRepeatDialog(
            initial = repeat?.let { rule ->
                CustomInfoRepeatUnit.fromStorageValue(ReminderRepeat.unitName(rule.unit))
                    ?.let { CustomInfoRepeat(it, rule.interval.coerceAtLeast(1)) }
            },
            onDismiss = { showCustomDialog = false },
            onConfirm = { custom ->
                onRepeatChange(ReminderRepeat.repeat(custom.interval, custom.unit.storageValue))
                showCustomDialog = false
            },
        )
    }
}
