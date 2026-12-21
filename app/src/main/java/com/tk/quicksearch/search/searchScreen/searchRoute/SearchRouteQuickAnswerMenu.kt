package com.tk.quicksearch.search.searchScreen.searchRoute

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.tk.quicksearch.searchEngines.shared.QuickAnswerMenuActions
import com.tk.quicksearch.settings.searchEngineSettings.QuickAnswerSourceExpandRequest
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource

/**
 * The Quick Answer button's long-press menu, or null while it is [enabled] false. With the AI provider
 * selected it offers multiple models and Wikipedia; with Wikipedia selected, the AI provider.
 */
@Composable
internal fun rememberQuickAnswerMenuActions(
    enabled: Boolean,
    aiProviderSelected: Boolean,
    openMultiModelPicker: () -> Unit,
    requestFromSource: (String, QuickAnswerSource) -> Unit,
    openSettings: () -> Unit,
): QuickAnswerMenuActions? {
    val currentRequestFromSource by rememberUpdatedState(requestFromSource)
    val currentOpenSettings by rememberUpdatedState(openSettings)
    return remember(enabled, aiProviderSelected, openMultiModelPicker) {
        if (!enabled) return@remember null
        QuickAnswerMenuActions(
            onSearchWithMultipleModels = openMultiModelPicker.takeIf { aiProviderSelected },
            onSearchWithWikipedia =
                { query: String -> currentRequestFromSource(query, QuickAnswerSource.WIKIPEDIA) }
                    .takeIf { aiProviderSelected },
            onSearchWithAiProvider =
                { query: String -> currentRequestFromSource(query, QuickAnswerSource.AI_PROVIDER) }
                    .takeIf { !aiProviderSelected },
            // Search Engines settings, with Quick Answer's Source card already open.
            onOpenSettings = {
                QuickAnswerSourceExpandRequest.request()
                currentOpenSettings()
            },
        )
    }
}
