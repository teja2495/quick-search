package com.tk.quicksearch.settings.notificationSummarySettings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.search.data.preferences.NotificationSummaryPreferences
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.settings.shared.ModelFeatureSettingsCard
import com.tk.quicksearch.settings.shared.SettingsCardItem
import com.tk.quicksearch.settings.shared.SettingsInlineTextCard
import com.tk.quicksearch.settings.shared.SettingsSegmentNavigationRow
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.quickAnswer.LlmModelSelection
import com.tk.quicksearch.tools.quickAnswer.LlmTextModel
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class SavedSettings(
    val systemPrompt: String?,
    val apps: Set<String>,
    val model: LlmModelSelection?,
)

/**
 * Notification Summary: the model, the apps to read and the system prompt, laid out like the AI
 * provider page. [quickAnswerModel] is used until another model is picked here.
 */
@Composable
internal fun NotificationSummarySettingsSection(
    hasApiKey: Boolean,
    quickAnswerModel: LlmModelSelection,
    availableModelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>>,
    configuredProviderIds: Set<QuickAnswerLlmProviderId>,
    onRefreshAvailableModels: () -> Unit,
    onSetUpApiKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val saved by produceState<Pair<NotificationSummaryPreferences, SavedSettings>?>(null, context) {
        value =
            withContext(Dispatchers.IO) {
                val preferences = NotificationSummaryPreferences(context)
                preferences to
                    SavedSettings(preferences.getSystemPrompt(), preferences.getApps(), preferences.getModel())
            }
    }
    LaunchedEffect(Unit) { onRefreshAvailableModels() }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge)) {
        val (preferences, settings) = saved ?: return@Column
        if (hasApiKey) {
            SummaryModelCard(
                savedModel = settings.model,
                quickAnswerModel = quickAnswerModel,
                availableModelsByProvider = availableModelsByProvider,
                configuredProviderIds = configuredProviderIds,
                onModelPicked = preferences::setModel,
            )
        } else {
            SegmentedGroup {
                SettingsSegmentNavigationRow(
                    item =
                        SettingsCardItem(
                            title = stringResource(R.string.settings_configure_api_key_title),
                            description = stringResource(R.string.currency_converter_requires_gemini_key),
                            icon = MaterialSymbols.Key,
                            actionOnPress = onSetUpApiKey,
                        ),
                    index = 0,
                    count = 1,
                )
            }
        }
        SummarySourceRows(context = context, savedApps = settings.apps, onAppsChange = preferences::setApps)
        SummaryPromptCard(savedPrompt = settings.systemPrompt, onPromptChange = preferences::setSystemPrompt)
        Text(
            text = stringResource(R.string.notification_summary_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
        )
    }
}

@Composable
private fun SummaryModelCard(
    savedModel: LlmModelSelection?,
    quickAnswerModel: LlmModelSelection,
    availableModelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>>,
    configuredProviderIds: Set<QuickAnswerLlmProviderId>,
    onModelPicked: (LlmModelSelection) -> Unit,
) {
    var picked by remember { mutableStateOf(savedModel) }
    // The picked model's key may have been removed since; summaries fall back the same way.
    val model = picked?.takeIf { it.providerId in configuredProviderIds } ?: quickAnswerModel

    fun pick(selection: LlmModelSelection) {
        picked = selection
        onModelPicked(selection)
    }
    // Web search and thinking are always off for summaries, so neither is offered.
    ModelFeatureSettingsCard(
        modifier = Modifier.fillMaxWidth(),
        selectedModelId = model.modelId,
        selectedProviderId = model.providerId,
        availableModels = availableModelsByProvider[model.providerId].orEmpty(),
        availableModelsByProvider = availableModelsByProvider,
        configuredProviderIds = configuredProviderIds,
        thinkingLabel = stringResource(R.string.settings_quick_answer_thinking_label),
        webSearchLabel = stringResource(R.string.settings_quick_answer_grounding_label),
        thinkingEnabled = false,
        groundingEnabled = false,
        onModelSelected = { pick(LlmModelSelection(model.providerId, it)) },
        onProviderModelSelected = { providerId, modelId -> pick(LlmModelSelection(providerId, modelId)) },
        onThinkingChange = {},
        onGroundingChange = {},
        showThinkingCheckbox = false,
        showGroundingCheckbox = false,
    )
}

/** Notification access, while it's off, and the apps to read. */
@Composable
private fun SummarySourceRows(
    context: Context,
    savedApps: Set<String>,
    onAppsChange: (Set<String>) -> Unit,
) {
    var apps by remember { mutableStateOf(savedApps) }
    var showAppPicker by remember { mutableStateOf(false) }
    val resumeKey = rememberResumeRefreshKey()
    val hasAccess by produceState(NotificationDotsPermission.peekNotificationListenerAccess() ?: true, resumeKey) {
        value = withContext(Dispatchers.IO) { NotificationDotsPermission.hasNotificationListenerAccess(context) }
    }
    val appNames by produceState("", apps) {
        value =
            withContext(Dispatchers.IO) {
                val packageManager = context.packageManager
                apps
                    .map { app ->
                        runCatching { packageManager.getApplicationInfo(app, 0).loadLabel(packageManager).toString() }
                            .getOrDefault(app)
                    }.sortedBy { it.lowercase() }
                    .joinToString()
            }
    }
    val rowCount = if (hasAccess) 1 else 2

    SegmentedGroup {
        if (!hasAccess) {
            SettingsSegmentNavigationRow(
                item =
                    SettingsCardItem(
                        title = stringResource(R.string.notification_summary_allow_access),
                        description = stringResource(R.string.notification_summary_needs_access),
                        icon = MaterialSymbols.Notifications,
                        actionOnPress = { NotificationDotsPermission.openNotificationListenerSettings(context) },
                    ),
                index = 0,
                count = rowCount,
            )
        }
        SettingsSegmentNavigationRow(
            item =
                SettingsCardItem(
                    title = stringResource(R.string.notification_summary_apps_title),
                    description =
                        if (apps.isEmpty()) stringResource(R.string.settings_app_shortcuts_filter_all_apps) else appNames,
                    icon = MaterialSymbols.Apps,
                    actionOnPress = { showAppPicker = true },
                ),
            index = rowCount - 1,
            count = rowCount,
        )
    }

    if (showAppPicker) {
        NotificationSummaryAppPicker(
            selected = apps,
            onSelectedChange = {
                apps = it
                onAppsChange(it)
            },
            onDismiss = { showAppPicker = false },
        )
    }
}

/** Shows the default prompt until the user edits it; clearing the field goes back to it. */
@Composable
private fun SummaryPromptCard(
    savedPrompt: String?,
    onPromptChange: (String?) -> Unit,
) {
    val defaultPrompt = stringResource(R.string.notification_summary_default_prompt)
    var prompt by remember { mutableStateOf(savedPrompt ?: defaultPrompt) }
    SettingsInlineTextCard(
        title = stringResource(R.string.settings_custom_tool_prompt_label),
        hint = defaultPrompt,
        value = prompt,
        onValueChange = {
            prompt = it
            onPromptChange(it.takeUnless { text -> text.trim() == defaultPrompt })
        },
    )
}
