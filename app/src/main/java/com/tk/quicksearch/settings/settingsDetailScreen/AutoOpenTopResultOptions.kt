package com.tk.quicksearch.settings.settingsDetailScreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.settings.shared.BooleanSettingTile
import com.tk.quicksearch.settings.shared.SettingsCommand
import com.tk.quicksearch.settings.shared.SettingsNestedCheckbox
import com.tk.quicksearch.shared.ui.components.AppSlider
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SliderWithValue
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticToggle
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Automatically Open Top Result with its delay and sub-options, in its own card. */
@Composable
internal fun AutoOpenTopResultCard(
    booleanSettings: Map<String, Boolean>,
    delayMs: Int,
    onApplySettingsCommand: (SettingsCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedGroup(modifier = modifier) {
        BooleanSettingTile(
            setting = BooleanSettings.AUTO_OPEN_TOP_RESULT.setting,
            values = booleanSettings,
            onCommand = onApplySettingsCommand,
            icon = MaterialSymbols.OpenInNew,
            index = 0,
            count = 1,
            expandedContent = {
                val voiceOnly = BooleanSettings.AUTO_OPEN_TOP_RESULT_VOICE_ONLY.setting
                val appsOnly = BooleanSettings.AUTO_OPEN_TOP_RESULT_APPS_ONLY.setting
                val searchEngine = BooleanSettings.AUTO_OPEN_TOP_RESULT_SEARCH_ENGINE.setting
                AutoOpenTopResultOptions(
                    delayMs = delayMs,
                    onDelayChange = { onApplySettingsCommand(SettingsCommand.AutoOpenTopResultDelay(it)) },
                    voiceOnly = voiceOnly.valueIn(booleanSettings),
                    onVoiceOnlyChange = { onApplySettingsCommand(SettingsCommand.SetBoolean(voiceOnly, it)) },
                    appsOnly = appsOnly.valueIn(booleanSettings),
                    onAppsOnlyChange = { onApplySettingsCommand(SettingsCommand.SetBoolean(appsOnly, it)) },
                    searchEngine = searchEngine.valueIn(booleanSettings),
                    onSearchEngineChange = { onApplySettingsCommand(SettingsCommand.SetBoolean(searchEngine, it)) },
                )
            },
        )
    }
}

/** The delay slider and checkboxes under Automatically Open Top Result, in Settings and in its app-setting search result. */
@Composable
internal fun AutoOpenTopResultOptions(
    delayMs: Int,
    onDelayChange: (Int) -> Unit,
    voiceOnly: Boolean,
    onVoiceOnlyChange: (Boolean) -> Unit,
    appsOnly: Boolean,
    onAppsOnlyChange: (Boolean) -> Unit,
    searchEngine: Boolean,
    onSearchEngineChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SegmentedListGap),
    ) {
        // Voice search has its own short pause, so the delay has nothing to change there.
        AutoOpenDelaySlider(delayMs = delayMs, onDelayChange = onDelayChange, enabled = !voiceOnly)
        SettingsNestedCheckbox(
            label = stringResource(R.string.auto_open_top_result_apps_only),
            checked = appsOnly,
            onCheckedChange = onAppsOnlyChange,
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.segment(index = 0, count = 3, outer = DesignTokens.CornerLarge),
        )
        SettingsNestedCheckbox(
            label = stringResource(R.string.auto_open_top_result_search_engine),
            checked = searchEngine,
            onCheckedChange = onSearchEngineChange,
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.segment(index = 1, count = 3, outer = DesignTokens.CornerLarge),
        )
        SettingsNestedCheckbox(
            label = stringResource(R.string.auto_open_top_result_voice_only),
            checked = voiceOnly,
            onCheckedChange = onVoiceOnlyChange,
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.segment(index = 2, count = 3, outer = DesignTokens.CornerLarge),
        )
    }
}

/** How long typing must pause before the top result opens. Saves when the drag ends. */
@Composable
private fun AutoOpenDelaySlider(
    delayMs: Int,
    onDelayChange: (Int) -> Unit,
    enabled: Boolean,
) {
    val view = LocalView.current
    val locale = LocalConfiguration.current.locales[0]
    val secondsFormat = remember(locale) { NumberFormat.getNumberInstance(locale) }
    var selectedDelayMs by remember(delayMs) { mutableIntStateOf(delayMs) }
    val title = stringResource(R.string.auto_open_top_result_delay_title)
    val valueText =
        stringResource(R.string.auto_open_top_result_delay_seconds, secondsFormat.format(selectedDelayMs / 1_000.0))
    SliderWithValue(
        modifier = Modifier.fillMaxWidth().padding(bottom = DesignTokens.SpacingSmall),
        headerLabel = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        valueLabel = {
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) { sliderModifier ->
        AppSlider(
            value = selectedDelayMs.toFloat(),
            onValueChange = { value ->
                val newDelayMs = UiPreferences.normalizeAutoOpenTopResultDelayMs(value.roundToInt())
                if (newDelayMs != selectedDelayMs) {
                    selectedDelayMs = newDelayMs
                    hapticToggle(view)()
                }
            },
            onValueChangeFinished = { if (selectedDelayMs != delayMs) onDelayChange(selectedDelayMs) },
            enabled = enabled,
            valueRange =
                UiPreferences.MIN_AUTO_OPEN_TOP_RESULT_DELAY_MS.toFloat()..
                    UiPreferences.MAX_AUTO_OPEN_TOP_RESULT_DELAY_MS.toFloat(),
            steps =
                (UiPreferences.MAX_AUTO_OPEN_TOP_RESULT_DELAY_MS - UiPreferences.MIN_AUTO_OPEN_TOP_RESULT_DELAY_MS) /
                    UiPreferences.AUTO_OPEN_TOP_RESULT_DELAY_STEP_MS - 1,
            modifier =
                sliderModifier
                    .heightIn(min = DesignTokens.MinTouchTarget)
                    .semantics {
                        contentDescription = title
                        stateDescription = valueText
                    },
        )
    }
}
