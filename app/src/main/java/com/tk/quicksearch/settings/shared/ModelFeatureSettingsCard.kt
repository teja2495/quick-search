package com.tk.quicksearch.settings.shared

import androidx.compose.material3.Icon
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import androidx.compose.foundation.layout.size
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.tools.quickAnswer.AiProviderBadge
import com.tk.quicksearch.tools.quickAnswer.DecisionModelPickerDialog
import com.tk.quicksearch.tools.quickAnswer.DecisionModelState
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.decisionModelSummary
import com.tk.quicksearch.tools.quickAnswer.aiProviderDisplayName
import com.tk.quicksearch.tools.quickAnswer.ModelPickerDialog
import com.tk.quicksearch.tools.quickAnswer.LlmTextModel
import com.tk.quicksearch.tools.quickAnswer.isWebSearchAvailable
import com.tk.quicksearch.tools.quickAnswer.modelSupportsGrounding
import com.tk.quicksearch.tools.quickAnswer.alwaysSearchesWeb
import com.tk.quicksearch.tools.quickAnswer.rememberLlmFastMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedToggleTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles

/** Whether a web search provider key is stored, with `Unknown` while the encrypted read is still in flight. */
enum class WebSearchKeyState {
    Unknown,
    Present,
    Absent,
    ;

    val isPresent: Boolean
        get() = this == Present
}

/**
 * Reads the stored web search keys off the main thread. Stays [WebSearchKeyState.Unknown] until the read
 * lands, so callers can avoid acting on a key that is merely not loaded yet.
 */
@Composable
fun rememberWebSearchKeyState(): WebSearchKeyState {
    val context = LocalContext.current
    val preferences = remember(context) { UserAppPreferences(context.applicationContext) }
    var state by remember(preferences) { mutableStateOf(WebSearchKeyState.Unknown) }
    LaunchedEffect(preferences) {
        val hasKey = withContext(Dispatchers.IO) { preferences.getActiveWebSearchCredentials() != null }
        state = if (hasKey) WebSearchKeyState.Present else WebSearchKeyState.Absent
    }
    return state
}

@Composable
internal fun ModelFeatureSettingsCard(
    selectedModelId: String,
    selectedProviderId: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.GEMINI,
    availableModels: List<LlmTextModel>,
    availableModelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>> =
        mapOf(selectedProviderId to availableModels),
    configuredProviderIds: Set<QuickAnswerLlmProviderId> = setOf(selectedProviderId),
    thinkingLabel: String,
    webSearchLabel: String,
    thinkingEnabled: Boolean,
    groundingEnabled: Boolean,
    onModelSelected: (String) -> Unit,
    onThinkingChange: (Boolean) -> Unit,
    onGroundingChange: (Boolean) -> Unit,
    onProviderModelSelected: (QuickAnswerLlmProviderId, String) -> Unit = { _, modelId ->
        onModelSelected(modelId)
    },
    modifier: Modifier = Modifier,
    showThinkingCheckbox: Boolean = true,
    showGroundingCheckbox: Boolean = true,
    groundingCheckboxEnabled: Boolean = true,
    webSearchKeyState: WebSearchKeyState = rememberWebSearchKeyState(),
    isLoading: Boolean = false,
    /** Adds a row to pick the decision model, where the feature lets the user choose one. */
    decisionModel: DecisionModelState? = null,
) {
    var showModelDialog by remember { mutableStateOf(false) }
    var showDecisionModelDialog by remember { mutableStateOf(false) }

    val modelOptions =
        remember(availableModels) {
            availableModels.distinctBy { it.id }.sortedBy { it.displayName.lowercase() }
        }

    val selectedModel = modelOptions.firstOrNull { it.id == selectedModelId }
    val isLoadingModels =
        isLoading ||
            configuredProviderIds.isNotEmpty() &&
            configuredProviderIds.any { it !in availableModelsByProvider }
    val selectedModelLabel =
        when {
            isLoadingModels -> aiProviderDisplayName(selectedProviderId)
            selectedModel != null -> selectedModel.displayName
            else -> stringResource(R.string.settings_select_model)
        }
    val webSearchAvailable =
        isWebSearchAvailable(
            providerId = selectedProviderId,
            modelSupportsGrounding =
                modelSupportsGrounding(selectedModelId, availableModels, selectedProviderId),
            hasWebSearchKey = webSearchKeyState.isPresent,
        )

    val showFeatures = !isLoadingModels && selectedModel != null
    val showThinking = showFeatures && showThinkingCheckbox
    val showGrounding = showFeatures && showGroundingCheckbox && webSearchAvailable && !alwaysSearchesWeb(selectedProviderId)
    val fastMode = rememberLlmFastMode(selectedProviderId)

    // The model, then each on/off feature as its own switch tile, as Material 3 lists settings.
    SegmentedGroup(modifier = modifier) {
        AnimatedSegmentedTiles {
            tile(onClick = if (isLoadingModels) null else ({ showModelDialog = true })) {
                SegmentedTileRow(
                    title = selectedModelLabel,
                    description = if (isLoadingModels) null else aiProviderDisplayName(selectedProviderId),
                    leading = { AiProviderBadge(providerId = selectedProviderId) },
                    trailing = {
                        if (isLoadingModels) {
                            AppLoadingIndicator(modifier = Modifier.size(DesignTokens.InlineProgressSize))
                        } else {
                            Icon(
                                imageVector = MaterialSymbols.UnfoldMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            }
            item(visible = showThinking) { index, count ->
                SegmentedToggleTile(
                    title = thinkingLabel,
                    icon = MaterialSymbols.Lightbulb,
                    checked = thinkingEnabled,
                    onCheckedChange = onThinkingChange,
                    index = index,
                    count = count,
                )
            }
            item(visible = showGrounding) { index, count ->
                SegmentedToggleTile(
                    title = webSearchLabel,
                    icon = MaterialSymbols.Public,
                    checked = groundingEnabled,
                    onCheckedChange = onGroundingChange,
                    index = index,
                    count = count,
                    enabled = groundingCheckboxEnabled,
                )
            }
            item(visible = showFeatures && fastMode != null) { index, count ->
                SegmentedToggleTile(
                    title = stringResource(R.string.settings_quick_answer_fast_mode_label),
                    icon = MaterialSymbols.Bolt,
                    checked = fastMode?.enabled == true,
                    onCheckedChange = { fastMode?.onChange?.invoke(it) },
                    index = index,
                    count = count,
                )
            }
            tile(
                visible = decisionModel != null,
                onClick = if (decisionModel?.isLoading == false) ({ showDecisionModelDialog = true }) else null,
            ) {
                decisionModel?.let { DecisionModelRow(it) }
            }
        }
    }

    if (showModelDialog) {
        ModelPickerDialog(
            selectedModelId = selectedModelId,
            models = modelOptions,
            groundingEnabled = groundingEnabled,
            onGroundingChange = { checked ->
                onGroundingChange(checked)
            },
            onModelSelected = { modelId ->
                onModelSelected(modelId)
            },
            onProviderModelSelected = { providerId, modelId ->
                onProviderModelSelected(providerId, modelId)
            },
            onDismiss = { showModelDialog = false },
            showGroundingToggle = false,
            selectedProviderId = selectedProviderId,
            modelsByProvider = availableModelsByProvider,
            configuredProviderIds = configuredProviderIds,
        )
    }

    if (showDecisionModelDialog && decisionModel != null) {
        DecisionModelPickerDialog(state = decisionModel, onDismiss = { showDecisionModelDialog = false })
    }
}

@Composable
private fun DecisionModelRow(state: DecisionModelState) {
    SegmentedTileRow(
        title = stringResource(R.string.settings_decision_model_label),
        description = if (state.isLoading) null else decisionModelSummary(state),
        leading = { AiProviderBadge(providerId = state.selection?.providerId ?: state.providerIds.first()) },
        trailing = {
            if (state.isLoading) {
                AppLoadingIndicator(modifier = Modifier.size(DesignTokens.InlineProgressSize))
            } else {
                Icon(
                    imageVector = MaterialSymbols.UnfoldMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
