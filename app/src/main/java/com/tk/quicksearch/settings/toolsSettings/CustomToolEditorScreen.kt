package com.tk.quicksearch.settings.toolsSettings

import com.tk.quicksearch.shared.ui.components.AppButtonSize
import com.tk.quicksearch.settings.shared.settingsScrollClip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.CustomTool
import com.tk.quicksearch.search.data.preferences.WeatherPreferences
import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import com.tk.quicksearch.settings.shared.ModelFeatureSettingsCard
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileContent
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.settings.aiSettings.AdvancedPayloadSettingsSection
import com.tk.quicksearch.shared.ui.components.CardTextField
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.LlmTextModel
import com.tk.quicksearch.tools.quickAnswer.supportsThinkingControl
import com.tk.quicksearch.shared.ui.components.AppButton

@Composable
fun CustomToolEditorScreen(
    existingTool: CustomTool?,
    existingAlias: String,
    existingLocation: String = "",
    existingTemperatureUnit: WeatherTemperatureUnit = WeatherTemperatureUnit.CELSIUS,
    existingWindSpeedUnit: WeatherWindSpeedUnit = WeatherWindSpeedUnit.KILOMETERS_PER_HOUR,
    selectedProviderId: QuickAnswerLlmProviderId,
    defaultModelId: String,
    defaultThinkingEnabled: Boolean,
    thinkingEnabledByProvider: Map<QuickAnswerLlmProviderId, Boolean>,
    availableModels: List<LlmTextModel>,
    availableModelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>>,
    configuredProviderIds: Set<QuickAnswerLlmProviderId>,
    onRefreshAvailableLlmModels: () -> Unit,
    onProviderModelSelected: (QuickAnswerLlmProviderId, String) -> Unit,
    onSave: (name: String, prompt: String, location: String, providerId: QuickAnswerLlmProviderId, modelId: String, groundingEnabled: Boolean, aliasCode: String, thinkingEnabled: Boolean, advancedPayload: String?, advancedPayloadEnabled: Boolean, temperatureUnit: WeatherTemperatureUnit, windSpeedUnit: WeatherWindSpeedUnit) -> Unit,
    showNameInput: Boolean = true,
    showPromptInput: Boolean = true,
    showAliasInput: Boolean = true,
    showLocationInput: Boolean = false,
    showWeatherUnitInputs: Boolean = false,
    webSearchAlwaysEnabled: Boolean = false,
    showModelSettings: Boolean = true,
    shouldAutoFocusTitle: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var nameInput by remember(existingTool?.id) {
        mutableStateOf(existingTool?.name.orEmpty())
    }
    var promptInput by remember(existingTool?.id) {
        mutableStateOf(existingTool?.prompt.orEmpty())
    }
    var selectedModelId by remember(existingTool?.id) {
        mutableStateOf(existingTool?.modelId ?: defaultModelId)
    }
    var selectedProviderInput by remember(existingTool?.id, selectedProviderId) {
        mutableStateOf(existingTool?.providerId ?: selectedProviderId)
    }
    var aliasInput by remember(existingTool?.id) {
        mutableStateOf(existingAlias)
    }
    var locationInput by remember(existingTool?.id) {
        mutableStateOf(existingLocation.takeIf { it != WeatherPreferences.CURRENT_LOCATION }.orEmpty())
    }
    var useCurrentLocation by remember(existingTool?.id) {
        mutableStateOf(existingLocation == WeatherPreferences.CURRENT_LOCATION)
    }
    var temperatureUnit by remember(existingTool?.id) {
        mutableStateOf(existingTemperatureUnit)
    }
    var windSpeedUnit by remember(existingTool?.id) {
        mutableStateOf(existingWindSpeedUnit)
    }
    var groundingEnabled by remember(existingTool?.id) {
        mutableStateOf(existingTool?.groundingEnabled ?: false)
    }
    var thinkingEnabled by remember(existingTool?.id) {
        mutableStateOf(existingTool?.thinkingEnabled ?: defaultThinkingEnabled)
    }
    var thinkingWasChanged by remember(existingTool?.id) { mutableStateOf(false) }
    var advancedPayloadInput by remember(existingTool?.id) {
        mutableStateOf(existingTool?.advancedPayload.orEmpty())
    }
    var advancedPayloadEnabled by remember(existingTool?.id) {
        mutableStateOf(existingTool?.advancedPayloadEnabled == true)
    }

    val focusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()

    LaunchedEffect(showModelSettings) { if (showModelSettings) onRefreshAvailableLlmModels() }

    LaunchedEffect(existingTool?.id, shouldAutoFocusTitle) {
        if (shouldAutoFocusTitle && nameInput.trim().isEmpty()) {
            focusRequester.requestFocus()
        }
    }

    val selectedProviderModels = remember(selectedProviderInput, availableModelsByProvider, availableModels) {
        availableModelsByProvider[selectedProviderInput]
            ?: if (selectedProviderInput == selectedProviderId) availableModels else emptyList()
    }

    LaunchedEffect(selectedModelId, selectedProviderInput, availableModelsByProvider) {
        val selectedProviderHasModel =
            availableModelsByProvider[selectedProviderInput]?.any { it.id == selectedModelId } == true
        if (selectedProviderInput.isCustom || selectedProviderHasModel) return@LaunchedEffect

        val customProviderForSelectedModel =
            availableModelsByProvider
                .filterKeys { it.isCustom }
                .filterValues { models -> models.any { it.id == selectedModelId } }
                .keys
                .singleOrNull()
        if (customProviderForSelectedModel != null) {
            selectedProviderInput = customProviderForSelectedModel
        }
    }

    LaunchedEffect(selectedProviderInput, selectedProviderModels, availableModelsByProvider) {
        val providerCatalogLoaded = selectedProviderInput in availableModelsByProvider
        if (providerCatalogLoaded &&
            selectedModelId.isNotBlank() &&
            selectedProviderModels.none { it.id == selectedModelId }
        ) {
            selectedModelId = ""
        }
    }

    val showThinkingToggle = supportsThinkingControl(selectedProviderInput, selectedModelId)
    val supportsAdvancedPayload = selectedProviderInput.isCustom

    val isNameValid = !showNameInput || nameInput.trim().isNotBlank()
    val isPromptValid = !showPromptInput || promptInput.trim().isNotBlank()
    val isAliasValid = !showAliasInput || aliasInput.trim().isNotBlank()
    val canSave =
        isNameValid && isPromptValid && isAliasValid &&
            (!showModelSettings || selectedModelId.isNotBlank())

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = DesignTokens.ContentHorizontalPadding)
                .settingsScrollClip(scrollState)
                .verticalScroll(scrollState)
                .padding(bottom = DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            if (showNameInput || showPromptInput || showLocationInput || showAliasInput) {
                CustomToolInputsCard(
                    showNameInput = showNameInput,
                    name = nameInput,
                    onNameChange = { nameInput = it },
                    nameFocusRequester = focusRequester,
                    showPromptInput = showPromptInput,
                    prompt = promptInput,
                    onPromptChange = { promptInput = it },
                    showLocationInput = showLocationInput,
                    location = locationInput,
                    onLocationChange = { locationInput = it },
                    useCurrentLocation = useCurrentLocation,
                    onUseCurrentLocationChange = { useCurrentLocation = it },
                    showAliasInput = showAliasInput,
                    alias = aliasInput,
                    onAliasChange = { aliasInput = it },
                )
            }

            if (showWeatherUnitInputs) {
                WeatherUnitSettingsSection(
                    temperatureUnit = temperatureUnit,
                    onTemperatureUnitSelected = { temperatureUnit = it },
                )
            }

            if (showModelSettings) ModelFeatureSettingsCard(
                modifier = Modifier.fillMaxWidth(),
                selectedModelId = selectedModelId,
                selectedProviderId = selectedProviderInput,
                availableModels = selectedProviderModels,
                availableModelsByProvider = availableModelsByProvider,
                configuredProviderIds = configuredProviderIds,
                thinkingLabel = stringResource(R.string.settings_quick_answer_thinking_label),
                webSearchLabel = stringResource(R.string.settings_quick_answer_grounding_label),
                thinkingEnabled = thinkingEnabled,
                groundingEnabled = if (webSearchAlwaysEnabled) true else groundingEnabled,
                onModelSelected = { selectedModelId = it },
                onProviderModelSelected = { providerId, modelId ->
                    selectedProviderInput = providerId
                    selectedModelId = modelId
                    if (!thinkingWasChanged) {
                        thinkingEnabled = thinkingEnabledByProvider[providerId] ?: false
                    }
                    onProviderModelSelected(providerId, modelId)
                },
                onThinkingChange = {
                    thinkingEnabled = it
                    thinkingWasChanged = true
                },
                onGroundingChange = { enabled ->
                    if (!webSearchAlwaysEnabled) groundingEnabled = enabled
                },
                showThinkingCheckbox = showThinkingToggle,
                groundingCheckboxEnabled = !webSearchAlwaysEnabled,
            )

            if (showModelSettings && supportsAdvancedPayload) {
                AdvancedPayloadSettingsSection(
                    payload = advancedPayloadInput,
                    enabled = advancedPayloadEnabled,
                    onSave = { payload, enabled ->
                        advancedPayloadInput = payload.orEmpty()
                        advancedPayloadEnabled = enabled
                    },
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(DesignTokens.ContentHorizontalPadding),
        ) {
            AppButton(
                onClick = {
                    if (canSave) {
                        onSave(
                            nameInput.trim(),
                            promptInput.trim(),
                            if (useCurrentLocation) WeatherPreferences.CURRENT_LOCATION else locationInput.trim(),
                            selectedProviderInput,
                            selectedModelId,
                            if (webSearchAlwaysEnabled) true else groundingEnabled,
                            aliasInput.trim(),
                            if (showThinkingToggle) thinkingEnabled else false,
                            advancedPayloadInput.trim().takeIf {
                                supportsAdvancedPayload && advancedPayloadEnabled && it.isNotEmpty()
                            },
                            supportsAdvancedPayload && advancedPayloadEnabled,
                            temperatureUnit,
                            windSpeedUnit,
                        )
                    }
                },
                enabled = canSave,
                size = AppButtonSize.Medium,
                modifier = Modifier
                    .fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.dialog_save))
            }
        }
    }

}

/** Name, prompt, location, and alias as segmented tiles, one field per tile. */
@Composable
private fun CustomToolInputsCard(
    showNameInput: Boolean,
    name: String,
    onNameChange: (String) -> Unit,
    nameFocusRequester: FocusRequester,
    showPromptInput: Boolean,
    prompt: String,
    onPromptChange: (String) -> Unit,
    showLocationInput: Boolean,
    location: String,
    onLocationChange: (String) -> Unit,
    useCurrentLocation: Boolean,
    onUseCurrentLocationChange: (Boolean) -> Unit,
    showAliasInput: Boolean,
    alias: String,
    onAliasChange: (String) -> Unit,
) {
    val rowModifier =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = DesignTokens.SpacingSmall, vertical = DesignTokens.SpacingXSmall)
    SegmentedGroup {
        AnimatedSegmentedTiles {
            tile(visible = showNameInput) {
                CardTextField(
                    value = name,
                    onValueChange = onNameChange,
                    label = stringResource(R.string.settings_custom_tool_name_label),
                    singleLine = true,
                    modifier = rowModifier.focusRequester(nameFocusRequester),
                )
            }
            tile(visible = showPromptInput) {
                CardTextField(
                    value = prompt,
                    onValueChange = onPromptChange,
                    label = stringResource(R.string.settings_custom_tool_prompt_label),
                    placeholder = stringResource(R.string.settings_custom_tool_prompt_hint),
                    minLines = 3,
                    maxLines = 10,
                    modifier = rowModifier.heightIn(min = 120.dp),
                )
            }
            item(visible = showLocationInput && BuildConfig.DEVICE_LOCATION) { index, count ->
                WeatherLocationChoiceTile(
                    useCurrentLocation = useCurrentLocation,
                    onUseCurrentLocationChange = onUseCurrentLocationChange,
                    index = index,
                    count = count,
                )
            }
            tile(visible = showLocationInput && !useCurrentLocation) {
                CardTextField(
                    value = location,
                    onValueChange = onLocationChange,
                    // The choice above already carries the full title.
                    label =
                        stringResource(
                            if (BuildConfig.DEVICE_LOCATION) {
                                R.string.settings_shortcut_location
                            } else {
                                R.string.weather_location_label
                            },
                        ),
                    placeholder = stringResource(R.string.weather_location_hint),
                    singleLine = true,
                    modifier = rowModifier,
                )
            }
            tile(visible = showAliasInput) {
                CardTextField(
                    value = alias,
                    onValueChange = onAliasChange,
                    label = stringResource(R.string.settings_custom_tool_alias_label),
                    placeholder = stringResource(R.string.settings_custom_tool_alias_hint),
                    singleLine = true,
                    modifier = rowModifier,
                )
            }
        }
    }
}

@Composable
internal fun WeatherUnitSettingsSection(
    temperatureUnit: WeatherTemperatureUnit,
    onTemperatureUnitSelected: (WeatherTemperatureUnit) -> Unit,
    index: Int = 0,
    count: Int = 1,
) {
    SegmentedTile(index = index, count = count) {
        SegmentedTileContent {
            Text(
                text = stringResource(R.string.weather_temperature_unit_label),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ConnectedChoiceGroup(
                options =
                    WeatherTemperatureUnit.entries.map { unit ->
                        ChoiceOption(value = unit, label = stringResource(unit.labelRes))
                    },
                selected = temperatureUnit,
                onSelect = onTemperatureUnitSelected,
            )
        }
    }
}

private val WeatherTemperatureUnit.labelRes: Int
    get() =
        when (this) {
            WeatherTemperatureUnit.CELSIUS -> R.string.weather_temperature_unit_celsius
            WeatherTemperatureUnit.FAHRENHEIT -> R.string.weather_temperature_unit_fahrenheit
        }
