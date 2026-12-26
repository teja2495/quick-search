package com.tk.quicksearch.search.noted

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.data.preferences.ReminderPreferences
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.settings.searchEngineSettings.dialogs.AddEditAliasDialog
import com.tk.quicksearch.settings.shared.AliasPill
import com.tk.quicksearch.settings.shared.pullUnderTitle
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileToggleHorizontalPadding
import com.tk.quicksearch.settings.shared.SettingsToggleRow
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens

private const val PILLS_PER_ROW = 3

/** Whether [NotedIntegrationSettingTile] has anything to show: only while Noted is connected. */
@Composable
internal fun isNotedSettingVisible(): Boolean {
    val context = LocalContext.current
    return remember(context) { NotedIntegration.ensureChecked(context) }
}

/**
 * The Noted tile in More Options' integrations group. The toggle
 * sends new reminders to Noted, lists Noted's reminders in Reminders settings, hides Quick Search's
 * Quick Note from search, and turns on the Quick Note, To Do task, To Do list, and shopping list aliases shown
 * under it.
 */
@Composable
internal fun NotedIntegrationSettingTile(index: Int, count: Int) {
    val context = LocalContext.current
    val reminderPreferences = remember(context) { ReminderPreferences(context) }
    var enabled by remember { mutableStateOf(reminderPreferences.isUseNotedEnabled()) }
    var aliasCodes by remember { mutableStateOf(NotedEndAlias.all.associateWith { it.get(context) }) }
    var editingAlias by remember { mutableStateOf<NotedAlias?>(null) }

    fun saveAlias(alias: NotedAlias, code: String) {
        alias.set(context, code)
        aliasCodes = aliasCodes + (alias to alias.get(context))
    }

    SegmentedTile(index = index, count = count) {
        Column {
            SettingsToggleRow(
                title = stringResource(R.string.noted_integration_title),
                subtitle = stringResource(R.string.noted_integration_desc),
                checked = enabled,
                onCheckedChange = { checked ->
                    enabled = checked
                    reminderPreferences.setUseNotedEnabled(checked)
                    // The Reminders list shows Noted tasks only while this is on; reload it.
                    ReminderRepository.notifyChanged()
                },
                leadingIcon = MaterialSymbols.EditNote,
                isFirstItem = true,
                isLastItem = true,
            )
            // Under the toggle row rather than inside it, so three pills get the tile's full width.
            Column(
                modifier =
                    Modifier.padding(
                        start = SegmentedTileToggleHorizontalPadding,
                        end = SegmentedTileToggleHorizontalPadding,
                        // The last row's touch inset supplies the rest of the tile's padding.
                        bottom = DesignTokens.SpacingSmall,
                    ),
            ) {
                aliasCodes.entries.chunked(PILLS_PER_ROW).forEach { rowAliases ->
                    // Each row trims its top touch inset, which leaves an 8dp gap between stacked chips.
                    Row(
                        modifier = Modifier.fillMaxWidth().pullUnderTitle(),
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                    ) {
                        rowAliases.forEach { (alias, code) ->
                            NotedAliasPill(
                                alias = code,
                                icon = alias.pillIcon,
                                onEdit = { editingAlias = alias },
                                onClear = { saveAlias(alias, "") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(PILLS_PER_ROW - rowAliases.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    editingAlias?.let { target ->
        val currentAlias = aliasCodes[target].orEmpty()
        val preferences = remember(context) { UserAppPreferences(context) }
        val existingAliases = remember { preferences.getAllAliasWordsById() }
        val triggerWords = remember { preferences.getAllTriggerWordsById().values.toList() }
        val targetName = stringResource(target.targetNameRes)
        AddEditAliasDialog(
            currentCode = currentAlias,
            existingShortcuts = existingAliases,
            currentShortcutId = target.aliasTargetId,
            onSave = { code -> saveAlias(target, code) },
            aliasTargetName = targetName,
            dialogTitle =
                stringResource(
                    if (currentAlias.isBlank()) {
                        R.string.dialog_add_alias_for_search_type_title
                    } else {
                        R.string.dialog_edit_alias_for_search_type_title
                    },
                    targetName,
                ),
            existingTriggerWords = triggerWords,
            infoText = stringResource(target.infoTextRes),
            onDismiss = { editingAlias = null },
        )
    }
}

private val NotedAlias.pillIcon: ImageVector
    get() =
        when (this) {
            NotedQuickNoteAlias -> MaterialSymbols.EditNote
            NotedToDoListAlias -> MaterialSymbols.RadioButtonUnchecked
            ShoppingListTrigger -> MaterialSymbols.FormatListBulleted
            else -> MaterialSymbols.CheckCircle
        }

private val NotedAlias.targetNameRes: Int
    get() =
        when (this) {
            NotedQuickNoteAlias -> R.string.notes_quick_note_title
            NotedToDoListAlias -> R.string.noted_to_do_list_alias_target
            ShoppingListTrigger -> R.string.shopping_list_alias_target
            else -> R.string.noted_task_alias_target
        }

private val NotedAlias.infoTextRes: Int
    get() =
        when (this) {
            NotedQuickNoteAlias -> R.string.noted_quick_note_alias_info
            NotedToDoListAlias -> R.string.noted_to_do_list_alias_info
            ShoppingListTrigger -> R.string.shopping_list_alias_info
            else -> R.string.noted_task_alias_info
        }

/**
 * An alias pill, styled like search engine aliases: the code with a clear button, or "Setup Alias".
 * [icon] tells the pills apart.
 */
@Composable
private fun NotedAliasPill(
    alias: String,
    icon: ImageVector,
    onEdit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (alias.isNotBlank()) {
        AliasPill(
            text = AnnotatedString(alias),
            leadingIcon = icon,
            onClick = onEdit,
            onClearClick = onClear,
            modifier = modifier,
            fillWidth = true,
        )
    } else {
        AliasPill(
            text = AnnotatedString(stringResource(R.string.settings_add_alias)),
            leadingIcon = icon,
            onClick = onEdit,
            modifier = modifier,
            fillWidth = true,
        )
    }
}
