package com.tk.quicksearch.searchEngines.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuDivider
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem

/**
 * The Quick Answer button's long-press menu: Settings, a divider, then answering from the other
 * source or from multiple models. Text only, offset like the other long-press dropdowns.
 */
@Composable
internal fun QuickAnswerLongPressMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    actions: QuickAnswerMenuActions,
    query: () -> String,
) {
    AppDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(x = 0.dp, y = 8.dp),
    ) {
        AppDropdownMenuItem(
            text = stringResource(R.string.settings_gesture_settings),
            onClick = {
                onDismiss()
                actions.onOpenSettings()
            },
        )
        AppDropdownMenuDivider()
        actions.onSearchWithMultipleModels?.let { open ->
            AppDropdownMenuItem(
                text = stringResource(R.string.quick_answer_multi_model_action),
                onClick = {
                    onDismiss()
                    open()
                },
            )
        }
        actions.onSearchWithWikipedia?.let { search ->
            AppDropdownMenuItem(
                text = stringResource(R.string.quick_answer_search_with_wikipedia),
                onClick = {
                    onDismiss()
                    search(query())
                },
            )
        }
        actions.onSearchWithAiProvider?.let { search ->
            AppDropdownMenuItem(
                text = stringResource(R.string.quick_answer_search_with_ai_provider),
                onClick = {
                    onDismiss()
                    search(query())
                },
            )
        }
    }
}
