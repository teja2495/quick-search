package com.tk.quicksearch.settings.toolsSettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.settings.searchEngineSettings.dialogs.AddEditAliasDialog
import com.tk.quicksearch.settings.searchEngineSettings.dialogs.AliasInfoType
import com.tk.quicksearch.tools.extensions.ExtensionType

/**
 * Asks for the alias an extension needs before it can be turned on. The extension stays off when
 * this is dismissed. The alias from the last time it was on is filled in.
 */
@Composable
internal fun ExtensionAliasDialog(
    type: ExtensionType,
    shortcutCodes: Map<String, String>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val userPreferences = remember(context) { UserAppPreferences(context) }
    val existingTriggerWords =
        remember(userPreferences) { userPreferences.getAllTriggerWordsById().values.toList() }
    val isAliasSuffixEnabled = remember(userPreferences) { userPreferences.isAliasSuffixEnabled() }
    val title = stringResource(type.titleRes)
    AddEditAliasDialog(
        currentCode = shortcutCodes[type.aliasFeatureId].orEmpty(),
        existingShortcuts = shortcutCodes,
        currentShortcutId = type.aliasFeatureId,
        onSave = onSave,
        aliasInfoType = AliasInfoType.TOOL,
        isAliasSuffixEnabled = isAliasSuffixEnabled,
        aliasTargetName = title,
        dialogTitle = stringResource(R.string.dialog_add_alias_for_search_type_title, title),
        existingTriggerWords = existingTriggerWords,
        allowEmptyAlias = false,
        onDismiss = onDismiss,
    )
}
