package com.tk.quicksearch.settings.aiSettings

import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.SegmentedTileContent
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedToggleTile
import com.tk.quicksearch.tools.quickAnswer.LlmTextModel
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.rememberDecisionModelState
import com.tk.quicksearch.settings.shared.ModelFeatureSettingsCard
import com.tk.quicksearch.settings.shared.SettingsInlineTextCard
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import org.json.JSONObject

@Composable
fun AiProviderSettingsSection(
        personalContext: String,
        currentLocationEnabled: Boolean,
        quickAnswerLlmProviderId: QuickAnswerLlmProviderId,
        activeLlmModel: String,
        activeLlmGroundingEnabled: Boolean,
        activeLlmThinkingEnabled: Boolean,
        activeLlmAvailableModels: List<LlmTextModel>,
        availableLlmModelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>>,
        apiKeyLast4ByProvider: Map<QuickAnswerLlmProviderId, String>,
        customAdvancedPayloadByProvider: Map<QuickAnswerLlmProviderId, Pair<Boolean, String>>,
        onSetPersonalContext: (String?) -> Unit,
        onSetCurrentLocationEnabled: (Boolean) -> Unit,
        onSetActiveLlmModel: (String?) -> Unit,
        onSetLlmModel: (QuickAnswerLlmProviderId, String?) -> Unit,
        onSetCustomAdvancedPayload: (QuickAnswerLlmProviderId, String?, Boolean) -> Unit,
        onSetActiveLlmGroundingEnabled: (Boolean) -> Unit,
        onSetActiveLlmThinkingEnabled: (Boolean) -> Unit,
        onRefreshAvailableLlmModels: () -> Unit,
        onRequestScrollToBottom: (() -> Unit)? = null,
        showThinkingCheckbox: Boolean = true,
        modifier: Modifier = Modifier,
) {
        val context = LocalContext.current
        var personalContextInput by remember(personalContext) { mutableStateOf(personalContext) }
        var selectedModelInput by remember(activeLlmModel) { mutableStateOf(activeLlmModel) }
        var groundingEnabledInput by
                remember(activeLlmGroundingEnabled) { mutableStateOf(activeLlmGroundingEnabled) }
        var thinkingEnabledInput by
                remember(activeLlmThinkingEnabled) { mutableStateOf(activeLlmThinkingEnabled) }

        LaunchedEffect(Unit) { onRefreshAvailableLlmModels() }
        LaunchedEffect(personalContextInput) { onRequestScrollToBottom?.invoke() }

        Column(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        ) {
                val selectedModel = activeLlmAvailableModels.firstOrNull { it.id == selectedModelInput }
                val supportsInstructions = selectedModel?.supportsSystemInstructions == true

                ModelFeatureSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        selectedModelId = selectedModelInput,
                        selectedProviderId = quickAnswerLlmProviderId,
                        availableModels = activeLlmAvailableModels,
                        availableModelsByProvider = availableLlmModelsByProvider,
                        configuredProviderIds = apiKeyLast4ByProvider.keys,
                        thinkingLabel =
                                stringResource(R.string.settings_quick_answer_thinking_label),
                        webSearchLabel =
                                stringResource(R.string.settings_quick_answer_grounding_label),
                        thinkingEnabled = thinkingEnabledInput,
                        groundingEnabled = groundingEnabledInput,
                        onModelSelected = { modelId ->
                                selectedModelInput = modelId
                                onSetActiveLlmModel(modelId)
                        },
                        onProviderModelSelected = { providerId, modelId ->
                                selectedModelInput = modelId
                                onSetLlmModel(providerId, modelId)
                        },
                        onThinkingChange = { checked ->
                                thinkingEnabledInput = checked
                                onSetActiveLlmThinkingEnabled(checked)
                        },
                        onGroundingChange = { checked ->
                                groundingEnabledInput = checked
                                onSetActiveLlmGroundingEnabled(checked)
                        },
                        showThinkingCheckbox = showThinkingCheckbox,
                        decisionModel = rememberDecisionModelState(apiKeyLast4ByProvider.keys),
                )

                // Both are sent as instructions, so a model without them turns both off.
                Column(
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
                        modifier =
                                Modifier.fillMaxWidth().then(
                                        if (!supportsInstructions) {
                                                Modifier.clickable(role = Role.Button) {
                                                        AppMessages.show(context, context.getString(
                                                                                R.string
                                                                                        .settings_quick_answer_personal_context_unsupported
                                                                        ))
                                                }
                                        } else {
                                                Modifier
                                        }
                                ),
                ) {
                        if (BuildConfig.DEVICE_LOCATION) {
                                AiCurrentLocationTile(
                                        checked = currentLocationEnabled,
                                        onCheckedChange = onSetCurrentLocationEnabled,
                                        enabled = supportsInstructions,
                                )
                        }
                        SettingsInlineTextCard(
                                title = stringResource(R.string.settings_quick_answer_personal_context),
                                hint = stringResource(R.string.settings_quick_answer_personal_context_hint),
                                value = personalContextInput,
                                onValueChange = {
                                        personalContextInput = it
                                        val trimmed = it.trim()
                                        onSetPersonalContext(
                                                trimmed.takeIf { value -> value.isNotEmpty() }
                                        )
                                },
                                enabled = supportsInstructions,
                        )
                }

                if (quickAnswerLlmProviderId.isCustom) {
                        val savedPayload = customAdvancedPayloadByProvider[quickAnswerLlmProviderId]
                        AdvancedPayloadSettingsSection(
                                payload = savedPayload?.second.orEmpty(),
                                enabled = savedPayload?.first == true,
                                onSave = { payload, enabled ->
                                        onSetCustomAdvancedPayload(
                                                quickAnswerLlmProviderId,
                                                payload,
                                                enabled,
                                        )
                                },
                        )
                }
        }
}

@Composable
fun AdvancedPayloadSettingsSection(
        payload: String,
        enabled: Boolean,
        onSave: (String?, Boolean) -> Unit,
) {
        var payloadInput by remember(payload) { mutableStateOf(payload) }
        var enabledInput by remember(enabled) { mutableStateOf(enabled) }
        var hasJsonError by remember(payload) {
                mutableStateOf(payload.isNotBlank() && !isValidJsonObject(payload))
        }

        fun saveIfValid(
                nextPayload: String,
                nextEnabled: Boolean,
        ): Boolean {
                val trimmed = nextPayload.trim()
                if (trimmed.isBlank()) {
                        hasJsonError = false
                        onSave(null, false)
                        return true
                }
                if (!isValidJsonObject(trimmed)) {
                        hasJsonError = true
                        return false
                }
                hasJsonError = false
                enabledInput = nextEnabled
                onSave(trimmed, nextEnabled)
                return true
        }

        SegmentedGroup {
            AnimatedSegmentedTiles {
              item { index, count ->
                SegmentedToggleTile(
                        title = stringResource(R.string.settings_custom_provider_advanced_payload_title),
                        description =
                                stringResource(R.string.settings_custom_provider_advanced_payload_desc),
                        icon = MaterialSymbols.Tune,
                        checked = enabledInput,
                        onCheckedChange = { checked ->
                                enabledInput = checked
                                if (checked) {
                                        val trimmed = payloadInput.trim()
                                        if (trimmed.isNotBlank()) {
                                                saveIfValid(trimmed, true)
                                        }
                                } else {
                                        saveIfValid(payloadInput, false)
                                }
                        },
                        index = index,
                        count = count,
                )
              }
              tile(visible = enabledInput) {
                                SegmentedTileContent {
                                        AppOutlinedTextField(
                                                value = payloadInput,
                                                onValueChange = { next ->
                                                        payloadInput = next
                                                        saveIfValid(next, true)
                                                },
                                                modifier = Modifier.fillMaxWidth().height(160.dp),
                                                placeholder = {
                                                        Text(
                                                                text =
                                                                        stringResource(
                                                                                R.string
                                                                                        .settings_custom_provider_advanced_payload_hint
                                                                        ),
                                                                style = MaterialTheme.typography.bodyMedium,
                                                        )
                                                },
                                                supportingText =
                                                        if (hasJsonError) {
                                                                {
                                                                        Text(
                                                                                text =
                                                                                        stringResource(
                                                                                                R.string
                                                                                                        .settings_custom_provider_advanced_payload_error
                                                                                        )
                                                                        )
                                                                }
                                                        } else {
                                                                null
                                                        },
                                                isError = hasJsonError,
                                                shape = AppShapes.large,
                                                singleLine = false,
                                                minLines = 4,
                                                maxLines = 8,
                                            label = null,
                                        )
                                }
              }
            }
        }
}

private fun isValidJsonObject(value: String): Boolean =
        runCatching { JSONObject(value) }.isSuccess
