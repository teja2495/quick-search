package com.tk.quicksearch.settings.searchEngineSettings

import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.settings.aiSettings.AiApiKeyRequiredDialog
import com.tk.quicksearch.settings.shared.SettingsCardItem
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.settings.shared.SettingsSegmentNavigationRow
import com.tk.quicksearch.shared.ui.components.SegmentedTileContent
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ExpandableSegmentedGroup
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.searchEngines.isInAppBrowserPackage
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * Main feature for configuring search engines.
 * Allows reordering, enabling/disabling, and managing aliases.
 */
@Composable
fun SearchEngines(
    searchEngineOrder: List<SearchTarget>,
    disabledSearchEngines: Set<String>,
    disabledSearchEnginesExpanded: Boolean = true,
    onToggleDisabledSearchEnginesExpanded: (() -> Unit)? = null,
    onToggleSearchEngine: (SearchTarget, Boolean) -> Unit,
    onReorderSearchEngines: (List<SearchTarget>) -> Unit,
    shortcutCodes: Map<String, String> = emptyMap(),
    setAliasCode: ((SearchTarget, String) -> Unit)? = null,
    shortcutEnabled: Map<String, Boolean> = emptyMap(),
    amazonDomain: String? = null,
    onSetAmazonDomain: ((String?) -> Unit)? = null,
    onOpenAiSearchConfigure: (() -> Unit)? = null,
    showTitle: Boolean = true,
    aiSearchAvailable: Boolean = false,
    showAddSearchEngineButton: Boolean = true,
    onAddCustomSearchEngine: ((String, String, String, String?) -> Unit)? = null,
    onUpdateCustomSearchEngine: ((String, String, String, String?, String?) -> Unit)? = null,
    onDeleteCustomSearchEngine: ((String) -> Unit)? = null,
    showAiSearchAtTop: Boolean = false,
    showDefaultEngineHint: Boolean = true,
    openResultsInAppBrowser: Boolean = true,
    onSetOpenResultsInAppBrowser: ((Boolean) -> Unit)? = null,
    optionsExpanded: Boolean = true,
    onOptionsExpandedChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val hasEnabledEngines =
        searchEngineOrder.any { searchTarget ->
            searchTarget.getId() !in disabledSearchEngines &&
                (aiSearchAvailable ||
                    searchTarget !is SearchTarget.Engine ||
                    searchTarget.engine != SearchEngine.DIRECT_SEARCH)
        }

    if (showTitle) {
        Text(
            text = stringResource(R.string.settings_app_shortcuts_filter_search_engines),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = modifier.padding(bottom = DesignTokens.SectionTitleBottomPadding).semantics { heading() },
        )

        if (hasEnabledEngines) {
            Text(
                text = stringResource(R.string.settings_search_engines_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = DesignTokens.SectionDescriptionBottomPadding),
            )
        }
    }

    if (showAiSearchAtTop && !aiSearchAvailable && onOpenAiSearchConfigure != null) {
        // Shown only while no API key is set; the row opens API key setup.
        SegmentedGroup(modifier = Modifier.padding(bottom = DesignTokens.SectionTopPadding)) {
            SettingsSegmentNavigationRow(
                item =
                    SettingsCardItem(
                        title = stringResource(R.string.settings_ai_search_setup_title),
                        description = stringResource(R.string.settings_ai_search_setup_desc),
                        icon = MaterialSymbols.AutoAwesome,
                        actionOnPress = onOpenAiSearchConfigure,
                    ),
                index = 0,
                count = 1,
            )
        }
    }

    if (showAiSearchAtTop && onSetOpenResultsInAppBrowser != null) {
        SearchEngineOptionsCard(
            expanded = optionsExpanded,
            onExpandedChange = { onOptionsExpandedChange?.invoke(it) },
            openResultsInAppBrowser = openResultsInAppBrowser,
            onSetOpenResultsInAppBrowser = onSetOpenResultsInAppBrowser,
            modifier = Modifier.padding(bottom = DesignTokens.SectionTopPadding),
        )
    }

    // AI Search always shows in the list. Without an API key it reads as off, and turning it on
    // asks the user to set up a key first, as custom tools do.
    var showApiKeyRequiredDialog by remember { mutableStateOf(false) }
    val aiSearchId = remember { SearchTarget.Engine(SearchEngine.DIRECT_SEARCH).getId() }
    val displayedDisabledEngines =
        remember(disabledSearchEngines, aiSearchAvailable, aiSearchId) {
            if (aiSearchAvailable) disabledSearchEngines else disabledSearchEngines + aiSearchId
        }
    val onToggleDisplayedEngine: (SearchTarget, Boolean) -> Unit = { target, enabled ->
        val isAiSearch = target is SearchTarget.Engine && target.engine == SearchEngine.DIRECT_SEARCH
        if (isAiSearch && enabled && !aiSearchAvailable) {
            showApiKeyRequiredDialog = true
        } else {
            onToggleSearchEngine(target, enabled)
        }
    }
    val enginesToDisplay =
        searchEngineOrder.filterNot {
            it is SearchTarget.Browser && isInAppBrowserPackage(it.app.packageName)
        }
    SearchEngineListCard(
        searchEngineOrder = enginesToDisplay,
        disabledSearchEngines = displayedDisabledEngines,
        disabledSearchEnginesExpanded = disabledSearchEnginesExpanded,
        onToggleDisabledSearchEnginesExpanded = onToggleDisabledSearchEnginesExpanded,
        onToggleSearchEngine = onToggleDisplayedEngine,
        onReorderSearchEngines = onReorderSearchEngines,
        shortcutCodes = shortcutCodes,
        setAliasCode = setAliasCode,
        shortcutEnabled = shortcutEnabled,
        amazonDomain = amazonDomain,
        onSetAmazonDomain = onSetAmazonDomain,
        showAddSearchEngineButton = showAddSearchEngineButton,
        onAddCustomSearchEngine = onAddCustomSearchEngine,
        onUpdateCustomSearchEngine = onUpdateCustomSearchEngine,
        onDeleteCustomSearchEngine = onDeleteCustomSearchEngine,
        showDefaultEngineHint = showDefaultEngineHint,
    )

    if (showApiKeyRequiredDialog) {
        AiApiKeyRequiredDialog(
            onDismiss = { showApiKeyRequiredDialog = false },
            onSetupKey = { onOpenAiSearchConfigure?.invoke() },
        )
    }
}

/** Collapsible group: Open search results in. */
@Composable
private fun SearchEngineOptionsCard(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    openResultsInAppBrowser: Boolean,
    onSetOpenResultsInAppBrowser: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    ExpandableSegmentedGroup(
        title = stringResource(R.string.settings_search_engine_options_title),
        icon = MaterialSymbols.Tune,
        description = stringResource(R.string.settings_search_engine_options_card_desc),
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        tileCount = 2,
        modifier = modifier,
        firstTileContent = null,
        remainingTiles = {
            OpenSearchResultsInTile(
                inAppBrowser = openResultsInAppBrowser,
                onSelect = onSetOpenResultsInAppBrowser,
                index = 1,
                count = 2,
            )
        },
    )
}

@Composable
private fun OpenSearchResultsInTile(
    inAppBrowser: Boolean,
    onSelect: (Boolean) -> Unit,
    index: Int,
    count: Int,
) {
    SegmentedTile(index = index, count = count) {
        SegmentedTileContent {
            Text(
                text = stringResource(R.string.settings_open_search_results_in_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ConnectedChoiceGroup(
                options =
                    listOf(
                        ChoiceOption(true, stringResource(R.string.browser_in_app_name)),
                        ChoiceOption(false, stringResource(R.string.settings_search_engine_browser_default)),
                    ),
                selected = inAppBrowser,
                onSelect = onSelect,
            )
        }
    }
}
