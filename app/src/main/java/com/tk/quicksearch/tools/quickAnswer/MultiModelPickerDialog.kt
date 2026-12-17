package com.tk.quicksearch.tools.quickAnswer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerMessage
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRow
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRowSpacing
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerSearch
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * Bottom drawer for checking several AI models to ask the same question. Follows the Material 3
 * multi-select list pattern: each row is a checkbox, and the footer's filled Search button asks the
 * checked models. Once [MAX_MULTI_MODEL_SELECTIONS] are checked, the unchecked rows are disabled.
 *
 * @param savedSelections the models checked last time, or null while they're still loading.
 */
@Composable
fun MultiModelPickerDialog(
    savedSelections: List<LlmModelSelection>?,
    activeProviderId: QuickAnswerLlmProviderId,
    modelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>>,
    configuredProviderIds: Set<QuickAnswerLlmProviderId>,
    onSearch: (List<LlmModelSelection>) -> Unit,
    onDismiss: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf(TextFieldValue("")) }
    var checked by remember { mutableStateOf<Set<LlmModelSelection>>(emptySet()) }
    var restoredSavedSelections by remember { mutableStateOf(false) }
    LaunchedEffect(savedSelections) {
        if (!restoredSavedSelections && savedSelections != null) {
            checked = checked + savedSelections.take(MAX_MULTI_MODEL_SELECTIONS)
            restoredSavedSelections = true
        }
    }

    val pickerOptions =
        remember(modelsByProvider, configuredProviderIds, activeProviderId) {
            buildModelPickerOptions(
                selectedProviderId = activeProviderId,
                models = modelsByProvider[activeProviderId].orEmpty(),
                modelsByProvider = modelsByProvider,
                configuredProviderIds = configuredProviderIds,
            )
        }
    // Checked models stay listed even when they aren't among a provider's latest models.
    val featuredOptions =
        remember(pickerOptions, checked) {
            featuredModelPickerOptions(pickerOptions) { it.toSelection() in checked }
        }
    val hasHiddenModels = featuredOptions.size < pickerOptions.size
    val filteredOptions =
        remember(pickerOptions, featuredOptions, searchQuery) {
            filterModelPickerOptions(pickerOptions, featuredOptions, searchQuery.text)
        }
    // Saved models that no longer exist (or whose provider lost its key) are left out of the search.
    val checkedInOrder =
        remember(pickerOptions, checked) {
            pickerOptions.map { it.toSelection() }.filter { it in checked }
        }
    val showProviderLabels = configuredProviderIds.size > 1
    // At the limit, unchecked models are disabled; checked ones can still be unchecked.
    val atLimit = checkedInOrder.size >= MAX_MULTI_MODEL_SELECTIONS

    AppPickerDrawer(
        title = stringResource(R.string.quick_answer_multi_model_action),
        onDismiss = onDismiss,
        search =
            AppPickerDrawerSearch(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = stringResource(R.string.settings_model_picker_search_hint),
            ),
        footer = {
            AppButton(
                onClick = { onSearch(checkedInOrder) },
                enabled = checkedInOrder.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.quick_answer_multi_model_search))
            }
        },
    ) {
        if (filteredOptions.isEmpty()) {
            AppPickerDrawerMessage(text = stringResource(R.string.widget_custom_buttons_no_results))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(AppPickerDrawerRowSpacing)) {
                items(
                    filteredOptions,
                    key = { option -> "${option.providerId.storageValue}:${option.model.id}" },
                ) { option ->
                    val selection = option.toSelection()
                    AppPickerDrawerRow(
                        title = option.model.displayName,
                        checked = selection in checked,
                        enabled = selection in checked || !atLimit,
                        leading =
                            if (showProviderLabels) {
                                { AiProviderBadge(providerId = option.providerId) }
                            } else {
                                null
                            },
                        subtitle = if (showProviderLabels) aiProviderDisplayName(option.providerId) else null,
                        onClick = {
                            checked = if (selection in checked) checked - selection else checked + selection
                        },
                    )
                }
                if (hasHiddenModels && searchQuery.text.isBlank()) {
                    item {
                        Text(
                            text = stringResource(R.string.settings_model_picker_more_models_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = DesignTokens.SpacingMedium,
                                        vertical = DesignTokens.SpacingMedium,
                                    ),
                        )
                    }
                }
            }
        }
    }
}

private fun LlmModelPickerOption.toSelection(): LlmModelSelection = LlmModelSelection(providerId, model.id)
