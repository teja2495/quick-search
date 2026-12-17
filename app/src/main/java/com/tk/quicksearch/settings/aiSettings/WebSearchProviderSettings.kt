package com.tk.quicksearch.settings.aiSettings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.ExpandableSegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTileContent
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.tools.quickAnswer.WebSearchMode
import com.tk.quicksearch.tools.quickAnswer.WebSearchProviderBadge
import com.tk.quicksearch.tools.quickAnswer.WebSearchProviderId
import com.tk.quicksearch.tools.quickAnswer.resolveActiveWebSearchProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Web search providers for Quick Answer, laid out like the AI provider keys: one [ApiKeyTile] per
 * provider, in an expandable card whose header holds the title and description. Keys for every
 * provider can be saved, but only one is used: with two or more saved, a choice tile picks it. The
 * mode tile (always / as fallback) appears once any key is saved.
 */
@Composable
internal fun WebSearchProvidersSection() {
    val context = LocalContext.current
    val preferences = remember(context) { UserAppPreferences(context.applicationContext) }
    val coroutineScope = rememberCoroutineScope()
    var apiKeyLast4ByProvider by remember { mutableStateOf<Map<WebSearchProviderId, String>>(emptyMap()) }
    var selectedProvider by remember { mutableStateOf<WebSearchProviderId?>(null) }
    var mode by remember { mutableStateOf(WebSearchMode.DEFAULT) }
    var isSaving by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(preferences) {
        withContext(Dispatchers.IO) {
            Triple(
                WebSearchProviderId.entries
                    .mapNotNull { id -> preferences.getWebSearchApiKey(id)?.trim()?.takeLast(4)?.let { id to it } }
                    .toMap(),
                preferences.getSelectedWebSearchProvider(),
                preferences.getWebSearchMode(),
            )
        }.let { (keys, selected, savedMode) ->
            apiKeyLast4ByProvider = keys
            selectedProvider = selected
            mode = savedMode
        }
    }

    fun saveApiKey(
        providerId: WebSearchProviderId,
        key: String?,
    ) {
        coroutineScope.launch {
            isSaving = true
            withContext(Dispatchers.IO) { preferences.setWebSearchApiKey(providerId, key) }
            val last4 = key?.trim()?.takeIf { it.isNotEmpty() }?.takeLast(4)
            apiKeyLast4ByProvider =
                if (last4 == null) apiKeyLast4ByProvider - providerId else apiKeyLast4ByProvider + (providerId to last4)
            isSaving = false
        }
    }

    val providersWithKeys = apiKeyLast4ByProvider.keys
    val activeProvider = resolveActiveWebSearchProvider(selectedProvider, providersWithKeys)

    val showProviderChoice = providersWithKeys.size > 1
    val showMode = activeProvider != null
    // The header, a tile per provider, then the provider choice and mode tiles while they show.
    val tileCount =
        1 + WebSearchProviderId.entries.size + (if (showProviderChoice) 1 else 0) + (if (showMode) 1 else 0)

    ExpandableSegmentedGroup(
        title = stringResource(R.string.settings_quick_answer_grounding_label),
        icon = MaterialSymbols.Public,
        description = stringResource(R.string.settings_web_search_providers_desc),
        descriptionMaxLines = Int.MAX_VALUE,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        tileCount = tileCount,
        firstTileContent = null,
    ) {
        AnimatedSegmentedTiles(firstIndex = 1) {
            WebSearchProviderId.entries.forEach { providerId ->
                item(key = providerId) { index, count ->
                    ApiKeyTile(
                        title = stringResource(providerId.nameRes),
                        leading = { WebSearchProviderBadge(providerId = providerId) },
                        savedLast4 = apiKeyLast4ByProvider[providerId],
                        isSaving = isSaving,
                        onSave = { key -> saveApiKey(providerId, key) },
                        onDelete = { saveApiKey(providerId, null) },
                        index = index,
                        count = count,
                    )
                }
            }
            tile(visible = showProviderChoice, key = "active_provider") {
                SegmentedTileContent {
                    ChoiceTileLabel(stringResource(R.string.settings_web_search_provider_in_use))
                    ConnectedChoiceGroup(
                        options =
                            WebSearchProviderId.entries
                                .filter { it in providersWithKeys }
                                .map { option -> ChoiceOption(option, stringResource(option.nameRes)) },
                        selected = activeProvider ?: WebSearchProviderId.entries.first(),
                        onSelect = { selected ->
                            if (selected != activeProvider) {
                                selectedProvider = selected
                                coroutineScope.launch(Dispatchers.IO) {
                                    preferences.setSelectedWebSearchProvider(selected)
                                }
                            }
                        },
                    )
                }
            }
            tile(visible = showMode, key = "mode") {
                SegmentedTileContent {
                    ChoiceTileLabel(stringResource(R.string.settings_web_search_mode_title))
                    ConnectedChoiceGroup(
                        options =
                            WebSearchMode.entries.map { option ->
                                ChoiceOption(option, stringResource(option.labelResId()))
                            },
                        selected = mode,
                        onSelect = { selected ->
                            if (selected != mode) {
                                mode = selected
                                coroutineScope.launch(Dispatchers.IO) {
                                    preferences.setWebSearchMode(selected)
                                }
                                AppMessages.show(context, selected.descriptionResId())
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceTileLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

private fun WebSearchMode.labelResId(): Int =
    when (this) {
        WebSearchMode.ALWAYS -> R.string.settings_tavily_mode_always
        WebSearchMode.WHEN_MODEL_UNSUPPORTED -> R.string.settings_tavily_mode_when_unsupported
    }

private fun WebSearchMode.descriptionResId(): Int =
    when (this) {
        WebSearchMode.ALWAYS -> R.string.settings_tavily_mode_always_desc
        WebSearchMode.WHEN_MODEL_UNSUPPORTED -> R.string.settings_tavily_mode_when_unsupported_desc
    }
