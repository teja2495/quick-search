package com.tk.quicksearch.settings.toolsSettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.settings.searchEngineSettings.dialogs.AddEditAliasDialog
import com.tk.quicksearch.settings.searchEngineSettings.dialogs.AliasInfoType
import com.tk.quicksearch.searchEngines.AliasHandler

/**
 * Asks for the alias the tool or extension behind [setting] needs before it can be turned on. It
 * stays off when this is dismissed. The alias from the last time it was on, or its default, is
 * filled in. [onSave] gets the alias's ID and the alias.
 */
@Composable
internal fun RequiredAliasDialog(
    setting: BooleanSetting,
    shortcutCodes: Map<String, String>,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val aliasId = AliasHandler.requiredAliasIdFor(setting) ?: return
    val context = LocalContext.current
    val userPreferences = remember(context) { UserAppPreferences(context) }
    val existingTriggerWords =
        remember(userPreferences) { userPreferences.getAllTriggerWordsById().values.toList() }
    val isAliasSuffixEnabled = remember(userPreferences) { userPreferences.isAliasSuffixEnabled() }
    val title = stringResource(setting.titleRes)
    AddEditAliasDialog(
        currentCode = shortcutCodes[aliasId].orEmpty().ifEmpty { AliasHandler.defaultRequiredAlias(aliasId, shortcutCodes) },
        existingShortcuts = shortcutCodes,
        currentShortcutId = aliasId,
        onSave = { code -> onSave(aliasId, code) },
        aliasInfoType = AliasInfoType.TOOL,
        isAliasSuffixEnabled = isAliasSuffixEnabled,
        aliasTargetName = title,
        dialogTitle = stringResource(R.string.dialog_add_alias_for_search_type_title, title),
        existingTriggerWords = existingTriggerWords,
        allowEmptyAlias = false,
        onDismiss = onDismiss,
    )
}
