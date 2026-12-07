package com.tk.quicksearch.settings.aiSettings

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.SegmentedToggleTile
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.tools.aiSearch.AiProviderBadge
import com.tk.quicksearch.tools.aiSearch.AiSearchLlmProviderId
import com.tk.quicksearch.tools.aiSearch.LlmModelSelection
import com.tk.quicksearch.tools.aiSearch.LlmTextModel
import com.tk.quicksearch.tools.aiSearch.ModelPickerDialog
import com.tk.quicksearch.tools.aiSearch.VoiceTranscriptionModelCatalog
import com.tk.quicksearch.tools.aiSearch.aiProviderDisplayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Voice typing for the search bar's mic: a titled Material 3 list group with a switch that sends
 * speech to an AI model, and, while on, a model tile like the AI search one that opens the same
 * picker limited to speech-to-text models. Hidden when no configured provider offers one.
 */
@Composable
internal fun VoiceTypingModelCard(
    configuredProviderIds: Set<AiSearchLlmProviderId>,
    textModelsByProvider: Map<AiSearchLlmProviderId, List<LlmTextModel>>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    var savedSelection by remember { mutableStateOf<LlmModelSelection?>(null) }
    var enabled by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }

    LaunchedEffect(appContext) {
        val (saved, isEnabled) =
            withContext(Dispatchers.IO) {
                VoiceSearchPreferences.getAiTranscriptionModel(appContext) to
                    VoiceSearchPreferences.isAiTranscriptionEnabled(appContext)
            }
        savedSelection = saved
        enabled = isEnabled
        loaded = true
    }

    fun save(selection: LlmModelSelection) {
        savedSelection = selection
        scope.launch(Dispatchers.IO) { VoiceSearchPreferences.setAiTranscriptionModel(appContext, selection) }
    }

    val modelsByProvider =
        remember(configuredProviderIds, textModelsByProvider) {
            VoiceTranscriptionModelCatalog.modelsByProvider(configuredProviderIds, textModelsByProvider)
        }
    if (!loaded || modelsByProvider.isEmpty()) return

    val selection = VoiceTranscriptionModelCatalog.resolve(savedSelection, modelsByProvider) ?: return
    val selectedModel = modelsByProvider[selection.providerId]?.firstOrNull { it.id == selection.modelId }

    SegmentedGroup(
        modifier = modifier,
        title = stringResource(R.string.settings_voice_typing_model_title),
    ) {
        AnimatedSegmentedTiles {
            item { index, count ->
                SegmentedToggleTile(
                    title = stringResource(R.string.settings_voice_typing_use_ai_title),
                    description = stringResource(R.string.settings_voice_typing_model_desc),
                    icon = MaterialSymbols.Mic,
                    checked = enabled,
                    onCheckedChange = { checked ->
                        enabled = checked
                        // Saves the shown model too, so the mic uses what this card displays.
                        if (checked && selection != savedSelection) save(selection)
                        scope.launch(Dispatchers.IO) {
                            VoiceSearchPreferences.setAiTranscriptionEnabled(appContext, checked)
                        }
                    },
                    index = index,
                    count = count,
                )
            }
            tile(visible = enabled, onClick = { showPicker = true }) {
                SegmentedTileRow(
                    title = selectedModel?.displayName ?: stringResource(R.string.settings_select_model),
                    description = aiProviderDisplayName(selection.providerId),
                    leading = { AiProviderBadge(providerId = selection.providerId) },
                    trailing = {
                        Icon(
                            imageVector = MaterialSymbols.UnfoldMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
        }
    }

    if (showPicker) {
        ModelPickerDialog(
            selectedModelId = selection.modelId,
            models = modelsByProvider[selection.providerId].orEmpty(),
            groundingEnabled = false,
            onGroundingChange = {},
            onModelSelected = {},
            onProviderModelSelected = { providerId, modelId -> save(LlmModelSelection(providerId, modelId)) },
            onDismiss = { showPicker = false },
            showGroundingToggle = false,
            selectedProviderId = selection.providerId,
            modelsByProvider = modelsByProvider,
            configuredProviderIds = modelsByProvider.keys,
            featureLatestModels = false,
        )
    }
}
