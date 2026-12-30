package com.tk.quicksearch.search.appSettings

import com.tk.quicksearch.shared.ui.components.AppFilterChipStyle
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.AppFilterChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.R
import com.tk.quicksearch.tools.quickAnswer.aiProviderDisplayName
import com.tk.quicksearch.settings.shared.rememberWebSearchKeyState
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticToggle
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.LlmTextModel
import com.tk.quicksearch.tools.quickAnswer.isWebSearchAvailable
import com.tk.quicksearch.tools.quickAnswer.modelSupportsGrounding
import com.tk.quicksearch.tools.quickAnswer.alwaysSearchesWeb
import com.tk.quicksearch.tools.quickAnswer.decisionModelSummary
import com.tk.quicksearch.tools.quickAnswer.rememberDecisionModelState
import com.tk.quicksearch.tools.quickAnswer.rememberLlmFastMode
import com.tk.quicksearch.tools.quickAnswer.supportsThinkingControl

/** Active AI model state for the searchable model row; tapping the row opens the model picker. */
data class AiModelInlineState(
    val providerId: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.GEMINI,
    val selectedModelId: String = "",
    val availableModels: List<LlmTextModel> = emptyList(),
    val modelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>> = emptyMap(),
    val configuredProviderIds: Set<QuickAnswerLlmProviderId> = emptySet(),
    val thinkingEnabled: Boolean = false,
    val groundingEnabled: Boolean = false,
    val onThinkingChange: (Boolean) -> Unit = {},
    val onGroundingChange: (Boolean) -> Unit = {},
    val onRefreshModels: () -> Unit = {},
)

/** Mirrors the model card in AI provider settings: selected model and provider, then Thinking / Web Search / Fast Mode chips. */
@Composable
internal fun AiModelInlineContent(state: AiModelInlineState) {
    LaunchedEffect(Unit) { state.onRefreshModels() }
    val webSearchKeyState = rememberWebSearchKeyState()
    val selectedModel = state.availableModels.firstOrNull { it.id == state.selectedModelId }
    val isLoadingModels = state.configuredProviderIds.any { it !in state.modelsByProvider }
    if (selectedModel == null && isLoadingModels) {
        AppLoadingIndicator(
            modifier =
                Modifier
                    .padding(top = DesignTokens.SpacingXSmall)
                    .size(DesignTokens.InlineProgressSize),
        )
        return
    }
    Text(
        text =
            if (selectedModel != null) {
                stringResource(
                    R.string.common_dot_separated,
                    selectedModel.displayName,
                    aiProviderDisplayName(state.providerId),
                )
            } else {
                stringResource(R.string.settings_select_model)
            },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )

    if (selectedModel == null) return
    val showThinking = supportsThinkingControl(state.providerId, state.selectedModelId)
    val fastMode = rememberLlmFastMode(state.providerId)
    val showWebSearch =
        !alwaysSearchesWeb(state.providerId) && isWebSearchAvailable(
            providerId = state.providerId,
            modelSupportsGrounding =
                modelSupportsGrounding(state.selectedModelId, state.availableModels, state.providerId),
            hasWebSearchKey = webSearchKeyState.isPresent,
        )
    if (!showThinking && !showWebSearch && fastMode == null) return
    Row(
        modifier = Modifier.padding(top = DesignTokens.SpacingXSmall),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        if (showThinking) {
            CompactCheckChip(
                label = stringResource(R.string.settings_quick_answer_thinking_label),
                checked = state.thinkingEnabled,
                onCheckedChange = state.onThinkingChange,
            )
        }
        if (showWebSearch) {
            CompactCheckChip(
                label = stringResource(R.string.settings_quick_answer_grounding_label),
                checked = state.groundingEnabled,
                onCheckedChange = state.onGroundingChange,
            )
        }
        if (fastMode != null) {
            CompactCheckChip(
                label = stringResource(R.string.settings_quick_answer_fast_mode_label),
                checked = fastMode.enabled,
                onCheckedChange = fastMode.onChange,
            )
        }
    }
}

/** The decision model in use; tapping the row opens its picker. */
@Composable
internal fun DecisionModelInlineContent(configuredProviderIds: Set<QuickAnswerLlmProviderId>) {
    val state = rememberDecisionModelState(configuredProviderIds) ?: return
    if (state.isLoading) {
        AppLoadingIndicator(
            modifier =
                Modifier
                    .padding(top = DesignTokens.SpacingXSmall)
                    .size(DesignTokens.InlineProgressSize),
        )
        return
    }
    Text(
        text = decisionModelSummary(state),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Material 3 filter chip for an on/off model feature, small enough to sit under a result row's subtitle. */
@Composable
private fun CompactCheckChip(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val view = LocalView.current
    AppFilterChip(
        selected = checked,
        onClick = {
            hapticToggle(view)()
            onCheckedChange(!checked)
        },
        label = label,
        style = AppFilterChipStyle.Tonal,
        showSelectedCheck = true,
    )
}
