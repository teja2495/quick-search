package com.tk.quicksearch.settings.searchEngineSettings

import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Box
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
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.settings.shared.SettingsCommand
import com.tk.quicksearch.settings.aiSettings.AiApiKeyRequiredDialog
import com.tk.quicksearch.settings.shared.SettingsCardItem
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.settings.shared.SettingsSegmentNavigationRow
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppSelectableDropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.ui.components.TipBanner
import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.DpOffset
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.searchEngines.isInAppBrowserPackage
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource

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
    onOpenQuickAnswerConfigure: (() -> Unit)? = null,
    showTitle: Boolean = true,
    quickAnswerAvailable: Boolean = false,
    hasApiKey: Boolean = false,
    quickAnswerSource: QuickAnswerSource? = null,
    onSetQuickAnswerSource: ((QuickAnswerSource) -> Unit)? = null,
    aiProviderName: String? = null,
    showAddSearchEngineButton: Boolean = true,
    onAddCustomSearchEngine: ((String, String, String, String?) -> Unit)? = null,
    onUpdateCustomSearchEngine: ((String, String, String, String?, String?) -> Unit)? = null,
    onDeleteCustomSearchEngine: ((String) -> Unit)? = null,
    showQuickAnswerAtTop: Boolean = false,
    showDefaultEngineHint: Boolean = true,
    openResultsOptions: OpenSearchResultsOptions = OpenSearchResultsOptions(),
    onSetOpenResultsOptions: ((OpenSearchResultsOptions) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val hasEnabledEngines =
        searchEngineOrder.any { searchTarget ->
            searchTarget.getId() !in disabledSearchEngines &&
                (quickAnswerAvailable ||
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

    if (showQuickAnswerAtTop && !quickAnswerAvailable && onOpenQuickAnswerConfigure != null) {
        // Shown only while no API key is set; the row opens API key setup.
        SegmentedGroup(modifier = Modifier.padding(bottom = DesignTokens.SectionTopPadding)) {
            SettingsSegmentNavigationRow(
                item =
                    SettingsCardItem(
                        title = stringResource(R.string.settings_quick_answer_setup_title),
                        description = stringResource(R.string.settings_quick_answer_setup_desc),
                        icon = MaterialSymbols.AutoAwesome,
                        actionOnPress = onOpenQuickAnswerConfigure,
                    ),
                index = 0,
                count = 1,
            )
        }
    }

    if (showQuickAnswerAtTop && onSetOpenResultsOptions != null) {
        SearchEngineOptionsCard(
            openResultsOptions = openResultsOptions,
            onSetOpenResultsOptions = onSetOpenResultsOptions,
            modifier = Modifier.padding(bottom = DesignTokens.SectionTopPadding),
        )
    }

    // Quick Answer always shows in the list. Without an API key it reads as off, and turning it on
    // asks the user to set up a key first, as custom tools do.
    var showApiKeyRequiredDialog by remember { mutableStateOf(false) }
    val quickAnswerId = remember { SearchTarget.Engine(SearchEngine.DIRECT_SEARCH).getId() }
    val displayedDisabledEngines =
        remember(disabledSearchEngines, quickAnswerAvailable, quickAnswerId) {
            if (quickAnswerAvailable) disabledSearchEngines else disabledSearchEngines + quickAnswerId
        }
    val onToggleDisplayedEngine: (SearchTarget, Boolean) -> Unit = { target, enabled ->
        val isQuickAnswer = target is SearchTarget.Engine && target.engine == SearchEngine.DIRECT_SEARCH
        if (isQuickAnswer && enabled && !quickAnswerAvailable) {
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
        quickAnswerSource = quickAnswerSource,
        onSetQuickAnswerSource =
            onSetQuickAnswerSource?.let { setSource ->
                { source ->
                    // The AI provider can't answer without a key, so ask for one first.
                    if (source == QuickAnswerSource.AI_PROVIDER && !hasApiKey) {
                        showApiKeyRequiredDialog = true
                    } else {
                        setSource(source)
                    }
                }
            },
        onOpenAiProviderSettings = onOpenQuickAnswerConfigure,
        aiProviderName = aiProviderName,
        showAddSearchEngineButton = showAddSearchEngineButton,
        onAddCustomSearchEngine = onAddCustomSearchEngine,
        onUpdateCustomSearchEngine = onUpdateCustomSearchEngine,
        onDeleteCustomSearchEngine = onDeleteCustomSearchEngine,
        showDefaultEngineHint = showDefaultEngineHint,
    )

    if (showApiKeyRequiredDialog) {
        AiApiKeyRequiredDialog(
            onDismiss = { showApiKeyRequiredDialog = false },
            onSetupKey = { onOpenQuickAnswerConfigure?.invoke() },
        )
    }
}

/**
 * Where search engine results open: the engine's app when installed (or never), and which browser
 * otherwise. App-only engines always open their app.
 */
data class OpenSearchResultsOptions(
    val useApp: Boolean = true,
    val inAppBrowser: Boolean = true,
)

fun openSearchResultsOptions(booleanSettings: Map<String, Boolean>): OpenSearchResultsOptions =
    OpenSearchResultsOptions(
        useApp = BooleanSettings.SEARCH_RESULTS_USE_APP.setting.valueIn(booleanSettings),
        inAppBrowser = BooleanSettings.SEARCH_RESULTS_IN_APP_BROWSER.setting.valueIn(booleanSettings),
    )

fun setOpenSearchResultsOptions(
    options: OpenSearchResultsOptions,
    applySettingsCommand: (SettingsCommand) -> Unit,
) {
    applySettingsCommand(SettingsCommand.SetBoolean(BooleanSettings.SEARCH_RESULTS_USE_APP.setting, options.useApp))
    applySettingsCommand(
        SettingsCommand.SetBoolean(BooleanSettings.SEARCH_RESULTS_IN_APP_BROWSER.setting, options.inAppBrowser),
    )
}

/** Where search results open: two rows, each showing its value and opening a menu of choices. */
@Composable
private fun SearchEngineOptionsCard(
    openResultsOptions: OpenSearchResultsOptions,
    onSetOpenResultsOptions: (OpenSearchResultsOptions) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = openResultsOptions
    val context = LocalContext.current
    // Shown right after choosing "Never" until it has been dismissed NeverHintMaxDismissals times.
    var showNeverHint by remember { mutableStateOf(false) }
    SegmentedGroup(modifier = modifier) {
        OpenResultsMenuTile(
            title = stringResource(R.string.settings_open_search_results_use_app_title),
            icon = MaterialSymbols.Apps,
            choices =
                listOf(
                    ChoiceOption(true, stringResource(R.string.settings_open_search_results_use_app_when_installed)),
                    ChoiceOption(false, stringResource(R.string.settings_open_search_results_use_app_never)),
                ),
            selected = options.useApp,
            onSelect = { useApp ->
                onSetOpenResultsOptions(options.copy(useApp = useApp))
                showNeverHint =
                    if (useApp) {
                        false
                    } else {
                        UserAppPreferences(context).getOpenResultsNeverHintDismissCount() < NeverHintMaxDismissals
                    }
            },
            // App-only engines (installOnly / alwaysOpensApp) ignore "Never".
            hint = stringResource(R.string.settings_open_search_results_use_app_never_desc),
            hintVisible = showNeverHint && !options.useApp,
            onDismissHint = {
                showNeverHint = false
                val preferences = UserAppPreferences(context)
                preferences.setOpenResultsNeverHintDismissCount(preferences.getOpenResultsNeverHintDismissCount() + 1)
            },
            index = 0,
            count = 2,
        )
        OpenResultsMenuTile(
            // The browser is a fallback only while the app is used when installed.
            title =
                stringResource(
                    if (options.useApp) {
                        R.string.settings_open_search_results_otherwise_title
                    } else {
                        R.string.settings_open_search_results_open_in_title
                    },
                ),
            icon = MaterialSymbols.Public,
            choices =
                listOf(
                    ChoiceOption(true, stringResource(R.string.browser_in_app_name)),
                    ChoiceOption(false, stringResource(R.string.settings_search_engine_browser_default)),
                ),
            selected = options.inAppBrowser,
            onSelect = { onSetOpenResultsOptions(options.copy(inAppBrowser = it)) },
            index = 1,
            count = 2,
        )
    }
}

private const val NeverHintMaxDismissals = 2

/**
 * A tappable list row whose supporting text is the current choice; tapping it opens a
 * single-choice menu anchored to the row (Material 3 list item + menu). An optional dismissible
 * [hint] expands inside the tile, below the row; only the row opens the menu.
 */
@Composable
private fun OpenResultsMenuTile(
    title: String,
    icon: ImageVector,
    choices: List<ChoiceOption<Boolean>>,
    selected: Boolean,
    onSelect: (Boolean) -> Unit,
    index: Int,
    count: Int,
    hint: String? = null,
    hintVisible: Boolean = false,
    onDismissHint: () -> Unit = {},
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val value = choices.firstOrNull { it.value == selected }?.label.orEmpty()
    val interactionSource = remember { MutableInteractionSource() }
    SegmentedTile(index = index, count = count, interactionSource = interactionSource) {
        Column {
            Box {
                SegmentedTileRow(
                    title = title,
                    description = value,
                    modifier =
                        Modifier.clickable(
                            role = Role.Button,
                            interactionSource = interactionSource,
                            indication = ripple(),
                            onClick = { menuExpanded = true },
                        ),
                    leading = { TonalIconBadge(icon = icon) },
                    trailing = {
                        Icon(
                            imageVector = MaterialSymbols.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
                AppDropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    offset = DpOffset(DesignTokens.SpacingLarge, 0.dp),
                ) {
                    choices.forEach { choice ->
                        AppSelectableDropdownMenuItem(
                            text = choice.label,
                            selected = choice.value == selected,
                            onClick = {
                                menuExpanded = false
                                if (choice.value != selected) onSelect(choice.value)
                            },
                        )
                    }
                }
            }
            if (hint != null) {
                AnimatedVisibility(
                    visible = hintVisible,
                    enter = expandVertically(AppMotion.fastSpatial()) + fadeIn(tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)),
                    exit = shrinkVertically(AppMotion.fastSpatial()) + fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)),
                ) {
                    TipBanner(
                        text = hint,
                        onDismiss = onDismissHint,
                        modifier =
                            Modifier.padding(
                                start = DesignTokens.SpacingLarge,
                                end = DesignTokens.SpacingLarge,
                                bottom = DesignTokens.SpacingLarge,
                            ),
                    )
                }
            }
        }
    }
}
