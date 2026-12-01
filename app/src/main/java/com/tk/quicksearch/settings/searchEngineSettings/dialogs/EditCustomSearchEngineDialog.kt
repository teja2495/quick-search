package com.tk.quicksearch.settings.searchEngineSettings.dialogs

import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.CustomSearchEngine
import com.tk.quicksearch.search.core.*
import com.tk.quicksearch.searchEngines.*
import com.tk.quicksearch.searchEngines.AliasValidator.hasExactAliasConflict
import com.tk.quicksearch.searchEngines.AliasValidator.isValidGeneralAliasCode
import com.tk.quicksearch.searchEngines.AliasValidator.normalizeShortcutCodeInput
import com.tk.quicksearch.search.utils.CommaListInput
import com.tk.quicksearch.shared.util.withoutWhitespaces
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.ui.components.AppTextButton

@Composable
fun EditCustomSearchEngineDialog(
    customEngine: CustomSearchEngine,
    existingShortcuts: Map<String, String>,
    currentShortcutCode: String,
    availableBrowsers: List<com.tk.quicksearch.search.core.BrowserApp> = emptyList(),
    onSave: (String, String, String, String?, String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showDeleteConfirm by remember(customEngine.id) { mutableStateOf(false) }
    val context = LocalContext.current
    var nameInput by remember(customEngine.id) {
        mutableStateOf(
            TextFieldValue(
                text = customEngine.name,
                selection = TextRange(customEngine.name.length),
            ),
        )
    }
    var iconBase64 by remember(customEngine.id) { mutableStateOf(customEngine.faviconBase64) }
    var selectedBrowserPackage by remember(customEngine.id) { mutableStateOf(customEngine.browserPackage) }

    val coroutineScope = rememberCoroutineScope()
    val pickIconLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            coroutineScope.launch {
                val encoded = withContext(Dispatchers.IO) {
                    loadCustomIconAsBase64(context, uri, maxSizePx = 256)
                } ?: return@launch
                iconBase64 = encoded
            }
        }
    var urlInput by remember(customEngine.id) {
        mutableStateOf(
            TextFieldValue(
                text = customEngine.urlTemplate,
                selection = TextRange(customEngine.urlTemplate.length),
            ),
        )
    }
    var shortcutInput by remember(customEngine.id, currentShortcutCode) {
        val initialShortcut = CommaListInput.formatStored(normalizeShortcutCodeInput(currentShortcutCode))
        mutableStateOf(
            TextFieldValue(
                text = initialShortcut,
                selection = TextRange(initialShortcut.length),
            ),
        )
    }

    val trimmedName = nameInput.text.trim()
    val isNameValid = trimmedName.isNotBlank()
    val validation = remember(urlInput.text) { validateCustomSearchTemplate(urlInput.text) }
    val validTemplate = (validation as? CustomSearchTemplateValidation.Valid)?.normalizedTemplate
    val showUrlError =
        urlInput.text.isNotBlank() && validation is CustomSearchTemplateValidation.Invalid
    val normalizedShortcut = remember(shortcutInput.text) { normalizeShortcutCodeInput(shortcutInput.text) }
    val isShortcutValid = remember(normalizedShortcut) { isValidGeneralAliasCode(normalizedShortcut) }
    val existingShortcutsForValidation =
        remember(customEngine.id, existingShortcuts) {
            existingShortcuts.filterKeys { it != "$CUSTOM_ID_PREFIX${customEngine.id}" }
        }
    val isShortcutPrefixValid =
        remember(normalizedShortcut, existingShortcutsForValidation) {
            !hasExactAliasConflict(normalizedShortcut, existingShortcutsForValidation)
        }
    val showShortcutError =
        shortcutInput.text.isNotBlank() && (!isShortcutValid || !isShortcutPrefixValid)
    val isShortcutAcceptable = normalizedShortcut.isBlank() || isShortcutValid

    val canSave = isNameValid && validTemplate != null && isShortcutAcceptable && isShortcutPrefixValid
    val iconBitmap =
        remember(iconBase64) {
            val encoded = iconBase64 ?: return@remember null
            val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull()
                ?: return@remember null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }

    val scrollState = rememberScrollState()

    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(0.95f),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_edit_search_engine_dialog_title),
                )
                AppIconButton(onClick = { showDeleteConfirm = true }, tooltip = stringResource(R.string.dialog_delete)) {
                    Icon(
                        imageVector = MaterialSymbols.DeleteOutline,
                        contentDescription = stringResource(R.string.dialog_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EditableIcon(
                        iconBitmap = iconBitmap,
                        contentDescription = customEngine.name,
                        modifier = Modifier.offset(y = (-2).dp),
                        onClick = { pickIconLauncher.launch(arrayOf("image/*")) },
                    )

                    AppOutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.settings_app_sort_name),
                        singleLine = true,
                        maxLines = 1,
                        isError = !isNameValid && nameInput.text.isNotBlank(),
                        supportingText = {
                            if (!isNameValid && nameInput.text.isNotBlank()) {
                                Text(text = stringResource(R.string.settings_add_search_engine_error_required))
                            }
                        },
                        shape = AppShapes.extraSmall,
                    )
                }

                AppOutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it.withoutWhitespaces() },
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.settings_app_shortcuts_url_label),
                    singleLine = true,
                    maxLines = 1,
                    isError = showUrlError,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions =
                        KeyboardActions(
                            onDone = {
                                if (canSave) {
                                    onSave(trimmedName, validTemplate, normalizedShortcut, iconBase64, selectedBrowserPackage)
                                }
                            },
                        ),
                    supportingText = {
                        if (showUrlError) {
                            Text(
                                text =
                                    when (validation.reason) {
                                        CustomSearchTemplateValidation.Reason.EMPTY ->
                                            stringResource(R.string.settings_add_search_engine_error_required)
                                        CustomSearchTemplateValidation.Reason.MISSING_QUERY_PLACEHOLDER ->
                                            stringResource(R.string.settings_add_search_engine_error_placeholder)
                                        CustomSearchTemplateValidation.Reason.MULTIPLE_QUERY_PLACEHOLDERS ->
                                            stringResource(R.string.settings_add_search_engine_error_multiple_placeholders)
                                    },
                            )
                        }
                    },
                    shape = AppShapes.extraSmall,
                )

                AppOutlinedTextField(
                    value = shortcutInput,
                    onValueChange = {
                        shortcutInput = CommaListInput.format(shortcutInput, it, lowercase = true)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.settings_alias_label),
                    singleLine = true,
                    maxLines = 1,
                    isError = showShortcutError,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions =
                        KeyboardActions(
                            onDone = {
                                if (canSave) {
                                    onSave(trimmedName, validTemplate, normalizedShortcut, iconBase64, selectedBrowserPackage)
                                }
                            },
                        ),
                    supportingText = {
                        if (showShortcutError) {
                            val errorMessage =
                                when {
                                    !isShortcutPrefixValid -> stringResource(R.string.dialog_edit_alias_error_prefix)
                                    !isShortcutValid -> stringResource(R.string.dialog_edit_alias_error_prefix)
                                    else -> ""
                                }
                            Text(text = errorMessage)
                        }
                    },
                    shape = AppShapes.extraSmall,
                )

                BrowserPickerField(
                    availableBrowsers = availableBrowsers,
                    selectedPackage = selectedBrowserPackage,
                    onSelect = { selectedBrowserPackage = it },
                )
            }
        },
        confirmButton = {
            AppTextButton(
                onClick = {
                    if (canSave) {
                        onSave(trimmedName, validTemplate, normalizedShortcut, iconBase64, selectedBrowserPackage)
                    }
                },
                enabled = canSave,
            ) {
                Text(text = stringResource(R.string.dialog_save))
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.dialog_cancel))
            }
        },
    )

    if (showDeleteConfirm) {
        AppAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.dialog_delete_item_title, customEngine.name)) },
            confirmLabel = stringResource(R.string.dialog_delete),
            onConfirm = {
                showDeleteConfirm = false
                onDelete()
            },
            dismissLabel = stringResource(R.string.dialog_cancel),
            destructive = true,
        )
    }
}
