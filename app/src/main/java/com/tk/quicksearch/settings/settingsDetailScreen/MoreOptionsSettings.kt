package com.tk.quicksearch.settings.settingsDetailScreen

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.app.offersGitHubUpdates
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.AppSettingsToggleKey
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.apps.appLock.AppLockAccessibilityDisclosureHost
import com.tk.quicksearch.search.apps.appLock.AppLockOutsideQuickSearchToggleState
import com.tk.quicksearch.search.apps.appLock.rememberAppLockOutsideQuickSearchToggleState
import com.tk.quicksearch.search.apps.notificationDots.rememberNotificationDotsCheckedChange
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpAccessibilityDisclosureHost
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpOutsideQuickSearchToggleState
import com.tk.quicksearch.search.apps.speedBump.rememberSpeedBumpOutsideQuickSearchToggleState
import com.tk.quicksearch.search.pm.PMIntegrationSettingTile
import com.tk.quicksearch.search.pm.isPMSettingVisible
import com.tk.quicksearch.search.noted.NotedIntegrationSettingTile
import com.tk.quicksearch.search.noted.isNotedSettingVisible
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.ExpandableCardStack
import com.tk.quicksearch.shared.ui.components.ExpandableSegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.settings.shared.BooleanSettingTile
import com.tk.quicksearch.settings.shared.SettingsCommand
import com.tk.quicksearch.settings.shared.SettingsNestedCheckbox
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.SegmentedToggleTile
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import com.tk.quicksearch.shared.util.rememberPhysicalKeyboardConnected

@Composable
fun MoreOptionsSettings(
    isToggleEnabled: (AppSettingsToggleKey) -> Boolean,
    notificationCountsEnabled: Boolean,
    booleanSettings: Map<String, Boolean>,
    bottomSearchBarEnabled: Boolean,
    hasUsagePermission: Boolean,
    onRequestUsagePermission: () -> Unit,
    onApplySettingsCommand: (SettingsCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDefaultLauncher = context.cachedDefaultHomeAppStatus()
    val isPhysicalKeyboardConnected = rememberPhysicalKeyboardConnected()

    val onNotificationDotsCheckedChange =
        rememberNotificationDotsCheckedChange { enabled ->
            onApplySettingsCommand(
                SettingsCommand.Toggle(
                    key = AppSettingsToggleKey.NOTIFICATION_DOTS,
                    enabled = enabled,
                ),
            )
        }
    val speedBumpToggle = rememberSpeedBumpOutsideQuickSearchToggleState()
    SpeedBumpAccessibilityDisclosureHost(speedBumpToggle)
    val appLockToggle = rememberAppLockOutsideQuickSearchToggleState()
    AppLockAccessibilityDisclosureHost(appLockToggle)
    val isMoreOptionEnabled: (AppSettingsToggleKey) -> Boolean = { key ->
        when (key) {
            AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH -> speedBumpToggle.isOn
            AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH -> appLockToggle.isOn
            else -> isToggleEnabled(key)
        }
    }
    val appToggleItems =
        listOfNotNull(
            ToggleItem(
                key = AppSettingsToggleKey.NOTIFICATION_DOTS,
                titleRes = R.string.notification_dots_toggle_title,
                subtitleRes = R.string.notification_dots_toggle_desc,
                leadingIcon = MaterialSymbols.Notifications,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH,
                titleRes = R.string.app_lock_outside_quick_search_title,
                subtitleRes = R.string.app_lock_outside_quick_search_desc,
                leadingIcon = MaterialSymbols.Lock,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH,
                titleRes = R.string.speed_bump_outside_quick_search_title,
                subtitleRes = R.string.speed_bump_outside_quick_search_desc,
                leadingIcon = MaterialSymbols.Spa,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.INCLUDE_NON_LAUNCHABLE_APPS_IN_SEARCH,
                titleRes = R.string.include_non_launchable_apps_toggle_title,
                subtitleRes = R.string.include_non_launchable_apps_toggle_desc,
                leadingIcon = MaterialSymbols.Apps,
            ),
            // Android archives apps starting with Android 15.
            ToggleItem(
                key = AppSettingsToggleKey.INCLUDE_ARCHIVED_APPS_IN_SEARCH,
                titleRes = R.string.include_archived_apps_toggle_title,
                subtitleRes = R.string.include_archived_apps_toggle_desc,
                leadingIcon = MaterialSymbols.Archive,
            ).takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM },
        )
    val searchToggleItems =
        listOf(
            ToggleItem(
                key = AppSettingsToggleKey.SEARCH_HINTS,
                titleRes = R.string.settings_search_hints_title,
                subtitleRes = R.string.settings_search_hints_desc,
                leadingIcon = MaterialSymbols.Lightbulb,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.OPEN_TOP_RESULT_USING_KEYBOARD,
                titleRes = R.string.open_top_result_using_keyboard_toggle_title,
                subtitleRes = R.string.open_top_result_using_keyboard_toggle_desc,
                leadingIcon = MaterialSymbols.Keyboard,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.TOP_RESULT_INDICATOR,
                titleRes = R.string.top_result_indicator_toggle_title,
                subtitleRes = R.string.top_result_indicator_toggle_desc,
                leadingIcon = MaterialSymbols.CheckCircle,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.OPEN_KEYBOARD,
                titleRes = R.string.open_keyboard_toggle_title,
                subtitleRes = R.string.open_keyboard_toggle_desc,
                leadingIcon = MaterialSymbols.Keyboard,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.CLEAR_QUERY,
                titleRes = R.string.clear_query_toggle_title,
                subtitleRes = R.string.clear_query_toggle_desc,
                leadingIcon = MaterialSymbols.SearchOff,
            ),
        )
            .filterNot {
                isPhysicalKeyboardConnected &&
                    it.key == AppSettingsToggleKey.TOP_RESULT_INDICATOR
            }
            .filterNot {
                it.key == AppSettingsToggleKey.TOP_RESULT_INDICATOR &&
                    !isToggleEnabled(AppSettingsToggleKey.OPEN_TOP_RESULT_USING_KEYBOARD)
            }

    val otherToggleItems =
        listOf(
            ToggleItem(
                key = AppSettingsToggleKey.SHOW_IN_RECENTS,
                titleRes = R.string.show_in_recents_toggle_title,
                subtitleRes = R.string.show_in_recents_toggle_desc,
                leadingIcon = MaterialSymbols.Apps,
            ),
            ToggleItem(
                key = AppSettingsToggleKey.AUTO_CLOSE_OVERLAY,
                titleRes = R.string.auto_close_overlay_toggle_title,
                subtitleRes = R.string.auto_close_overlay_toggle_desc,
                leadingIcon = MaterialSymbols.Close,
            ),
        )
    val cardPreferences = remember(context) { UserAppPreferences(context.applicationContext) }
    var appsCardExpanded by remember {
        mutableStateOf(cardPreferences.isAppearanceCardExpanded(CARD_MORE_OPTIONS_APPS))
    }
    var searchCardExpanded by remember {
        mutableStateOf(cardPreferences.isAppearanceCardExpanded(CARD_MORE_OPTIONS_SEARCH))
    }

    Column(modifier = modifier.fillMaxWidth()) {
        MoreOptionsToggleGroup(
            items = otherToggleItems,
            isDefaultLauncher = isDefaultLauncher,
            isToggleEnabled = isMoreOptionEnabled,
            onApplySettingsCommand = onApplySettingsCommand,
            onNotificationDotsCheckedChange = onNotificationDotsCheckedChange,
            notificationCountsEnabled = notificationCountsEnabled,
            speedBumpToggle = speedBumpToggle,
            appLockToggle = appLockToggle,
            showInAppBrowserStyle = true,
            // The bottom search bar never shows the open keyboard button.
            trailingBooleanSettings =
                listOfNotNull(
                    (BooleanSettings.OPEN_KEYBOARD_BUTTON.setting to MaterialSymbols.Keyboard)
                        .takeUnless { bottomSearchBarEnabled },
                    (BooleanSettings.GITHUB_UPDATES.setting to MaterialSymbols.Download)
                        .takeIf { offersGitHubUpdates },
                ),
            booleanSettings = booleanSettings,
        )
        ExpandableCardStack(modifier = Modifier.padding(top = DesignTokens.SpacingLarge)) {
            card(expanded = appsCardExpanded) {
                MoreOptionsToggleGroup(
                    title = stringResource(R.string.section_apps),
                    icon = MaterialSymbols.Apps,
                    description = stringResource(R.string.settings_more_options_apps_card_desc),
                    expanded = appsCardExpanded,
                    onExpandedChange = { expanded ->
                        appsCardExpanded = expanded
                        cardPreferences.setAppearanceCardExpanded(CARD_MORE_OPTIONS_APPS, expanded)
                    },
                    items = appToggleItems,
                    appUsageSourceTile = { index, count ->
                        AppUsageSourceTile(
                            fromSystem = BooleanSettings.APP_USAGE_FROM_SYSTEM.setting.valueIn(booleanSettings),
                            hasUsagePermission = hasUsagePermission,
                            onSelect = { fromSystem ->
                                onApplySettingsCommand(
                                    SettingsCommand.SetBoolean(BooleanSettings.APP_USAGE_FROM_SYSTEM.setting, fromSystem),
                                )
                                if (fromSystem && !hasUsagePermission) onRequestUsagePermission()
                            },
                            index = index,
                            count = count,
                        )
                    },
                    isDefaultLauncher = isDefaultLauncher,
                    isToggleEnabled = isMoreOptionEnabled,
                    onApplySettingsCommand = onApplySettingsCommand,
                    onNotificationDotsCheckedChange = onNotificationDotsCheckedChange,
                    notificationCountsEnabled = notificationCountsEnabled,
                    speedBumpToggle = speedBumpToggle,
                    appLockToggle = appLockToggle,
                )
            }
            card(expanded = searchCardExpanded) {
                MoreOptionsToggleGroup(
                    title = stringResource(R.string.settings_search_options_title),
                    icon = MaterialSymbols.ManageSearch,
                    description = stringResource(R.string.settings_more_options_search_card_desc),
                    expanded = searchCardExpanded,
                    onExpandedChange = { expanded ->
                        searchCardExpanded = expanded
                        cardPreferences.setAppearanceCardExpanded(CARD_MORE_OPTIONS_SEARCH, expanded)
                    },
                    items = searchToggleItems,
                    trailingBooleanSettings =
                        if (isDefaultLauncher && !isToggleEnabled(AppSettingsToggleKey.OPEN_KEYBOARD)) {
                            listOf(BooleanSettings.KEYBOARD_RECENT_APPS_ONLY.setting to MaterialSymbols.Apps)
                        } else {
                            emptyList()
                        },
                    // Below Top Result Indicator, or below Enter Opens Top Result while that one is hidden.
                    autoOpenTopResultIndex =
                        searchToggleItems.indexOfLast {
                            it.key == AppSettingsToggleKey.OPEN_TOP_RESULT_USING_KEYBOARD ||
                                it.key == AppSettingsToggleKey.TOP_RESULT_INDICATOR
                        } + 1,
                    booleanSettings = booleanSettings,
                    isDefaultLauncher = isDefaultLauncher,
                    isToggleEnabled = isMoreOptionEnabled,
                    onApplySettingsCommand = onApplySettingsCommand,
                    onNotificationDotsCheckedChange = onNotificationDotsCheckedChange,
                    notificationCountsEnabled = notificationCountsEnabled,
                    speedBumpToggle = speedBumpToggle,
                    appLockToggle = appLockToggle,
                )
            }
        }
        SpeechToTextModelCard(
            usesTinyAsr = BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting.valueIn(booleanSettings),
            onSelect = { usesTinyAsr ->
                onApplySettingsCommand(
                    SettingsCommand.SetBoolean(BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting, usesTinyAsr),
                )
            },
            modifier = Modifier.padding(top = DesignTokens.SpacingLarge),
        )
        IntegrationSettings()
    }
}

/** The author's own integrations, in one card; published builds have none (see src/public). */
@Composable
private fun IntegrationSettings() {
    val showPM = isPMSettingVisible()
    val showNoted = isNotedSettingVisible()
    val count = listOf(showPM, showNoted).count { it }
    if (count == 0) return
    SegmentedGroup(modifier = Modifier.padding(top = DesignTokens.SpacingLarge)) {
        if (showPM) PMIntegrationSettingTile(index = 0, count = count)
        if (showNoted) NotedIntegrationSettingTile(index = count - 1, count = count)
    }
}

/** The checkboxes under Automatically Open Top Result, in Settings and in its app-setting search result. */
@Composable
internal fun AutoOpenTopResultCheckboxes(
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

/** A card of toggles; with a [title] it is a collapsible card whose header is that title. */
@Composable
private fun MoreOptionsToggleGroup(
    items: List<ToggleItem>,
    isDefaultLauncher: Boolean,
    isToggleEnabled: (AppSettingsToggleKey) -> Boolean,
    onApplySettingsCommand: (SettingsCommand) -> Unit,
    onNotificationDotsCheckedChange: (Boolean) -> Unit,
    notificationCountsEnabled: Boolean,
    speedBumpToggle: SpeedBumpOutsideQuickSearchToggleState,
    appLockToggle: AppLockOutsideQuickSearchToggleState,
    trailingBooleanSettings: List<Pair<BooleanSetting, ImageVector>> = emptyList(),
    booleanSettings: Map<String, Boolean> = emptyMap(),
    /** Goes above [items], given its index and the group's tile count. */
    appUsageSourceTile: (@Composable (index: Int, count: Int) -> Unit)? = null,
    /** Adds the In-App Browser choice right after [items]. */
    showInAppBrowserStyle: Boolean = false,
    /** Where among [items] the Automatically Open Top Result tile goes; null leaves it out. */
    autoOpenTopResultIndex: Int? = null,
    title: String? = null,
    icon: ImageVector? = null,
    description: String? = null,
    expanded: Boolean = true,
    onExpandedChange: (Boolean) -> Unit = {},
) {
    val inAppBrowserTileCount = if (showInAppBrowserStyle) 1 else 0
    val leadingTileCount = if (appUsageSourceTile != null) 1 else 0
    val extraTileCount =
        leadingTileCount + trailingBooleanSettings.size + inAppBrowserTileCount +
            if (autoOpenTopResultIndex != null) 1 else 0
    val tiles: @Composable () -> Unit = {
        val headerTileCount = if (title != null) 1 else 0
        val firstIndex = headerTileCount + leadingTileCount
        val count = items.size + extraTileCount + headerTileCount
        appUsageSourceTile?.invoke(headerTileCount, count)
        items.forEachIndexed { itemIndex, item ->
            if (itemIndex == autoOpenTopResultIndex) {
                BooleanSettingTile(
                    setting = BooleanSettings.AUTO_OPEN_TOP_RESULT.setting,
                    values = booleanSettings,
                    onCommand = onApplySettingsCommand,
                    icon = MaterialSymbols.OpenInNew,
                    index = itemIndex + firstIndex,
                    count = count,
                    expandedContent = {
                        val voiceOnly = BooleanSettings.AUTO_OPEN_TOP_RESULT_VOICE_ONLY.setting
                        val appsOnly = BooleanSettings.AUTO_OPEN_TOP_RESULT_APPS_ONLY.setting
                        val searchEngine = BooleanSettings.AUTO_OPEN_TOP_RESULT_SEARCH_ENGINE.setting
                        AutoOpenTopResultCheckboxes(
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
            val isAfterAutoOpen = autoOpenTopResultIndex != null && itemIndex >= autoOpenTopResultIndex
            val index = itemIndex + firstIndex + if (isAfterAutoOpen) 1 else 0
            val isItemEnabled = if (item.key == AppSettingsToggleKey.AUTO_CLOSE_OVERLAY) !isDefaultLauncher else true
            val itemSubtitle = when {
                item.key == AppSettingsToggleKey.AUTO_CLOSE_OVERLAY && isDefaultLauncher ->
                    stringResource(R.string.settings_overlay_mode_desc_launcher_blocked)
                item.key == AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH &&
                    !speedBumpToggle.hasAccessibility ->
                    stringResource(R.string.settings_notch_accessibility_needed)
                item.key == AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH &&
                    !appLockToggle.hasAccessibility ->
                    stringResource(R.string.settings_notch_accessibility_needed)
                else -> stringResource(item.subtitleRes)
            }
            SegmentedToggleTile(
                title = stringResource(item.titleRes),
                description = itemSubtitle,
                checked = isToggleEnabled(item.key),
                enabled = isItemEnabled,
                onCheckedChange = { enabled ->
                    if (item.key == AppSettingsToggleKey.NOTIFICATION_DOTS) {
                        onNotificationDotsCheckedChange(enabled)
                    } else if (item.key == AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH) {
                        speedBumpToggle.setEnabled(enabled)
                    } else if (item.key == AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH) {
                        appLockToggle.setEnabled(enabled)
                    } else {
                        onApplySettingsCommand(
                            SettingsCommand.Toggle(
                                key = item.key,
                                enabled = enabled,
                            ),
                        )
                    }
                },
                icon = item.leadingIcon,
                index = index,
                count = count,
                expandedContent =
                    if (item.key == AppSettingsToggleKey.NOTIFICATION_DOTS) {
                        {
                            NotificationBadgeStyleChoice(
                                showCount = notificationCountsEnabled,
                                onSelect = { onApplySettingsCommand(SettingsCommand.NotificationCountsSetting(it)) },
                            )
                        }
                    } else {
                        null
                    },
            )
        }
        if (showInAppBrowserStyle) {
            val setting = BooleanSettings.IN_APP_BROWSER_FULL_SCREEN.setting
            SegmentedTile(index = firstIndex + items.size, count = count) {
                Column {
                    SegmentedTileRow(
                        title = stringResource(setting.titleRes),
                        description = setting.descriptionRes?.let { stringResource(it) },
                        leading = { TonalIconBadge(MaterialSymbols.Public) },
                    )
                    InAppBrowserStyleChoice(
                        fullScreen = setting.valueIn(booleanSettings),
                        onSelect = { onApplySettingsCommand(SettingsCommand.SetBoolean(setting, it)) },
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
        trailingBooleanSettings.forEachIndexed { settingIndex, (setting, settingIcon) ->
            BooleanSettingTile(
                setting = setting,
                values = booleanSettings,
                onCommand = onApplySettingsCommand,
                icon = settingIcon,
                index = firstIndex + items.size + inAppBrowserTileCount + settingIndex,
                count = count,
            )
        }
    }
    if (title != null) {
        ExpandableSegmentedGroup(
            title = title,
            icon = icon,
            description = description,
            expanded = expanded,
            onExpandedChange = onExpandedChange,
            tileCount = items.size + extraTileCount + 1,
            modifier = Modifier.fillMaxWidth(),
            firstTileContent = null,
        ) {
            tiles()
        }
    } else {
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            tiles()
        }
    }
}

private const val CARD_MORE_OPTIONS_APPS = "more_options_apps"
private const val CARD_MORE_OPTIONS_SEARCH = "more_options_search"

/** Dots or Count for the notification badge on app icons. */
@Composable
private fun NotificationBadgeStyleChoice(
    showCount: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    val options =
        listOf(
            ChoiceOption(false, stringResource(R.string.notification_dots_style_dots)),
            ChoiceOption(true, stringResource(R.string.notification_dots_style_count)),
        )
    ConnectedChoiceGroup(options = options, selected = showCount, onSelect = onSelect)
}

/** Drawer or Full Screen for the In-App Browser, in Settings and in its app-setting search result. */
@Composable
internal fun InAppBrowserStyleChoice(
    fullScreen: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(false, stringResource(R.string.in_app_browser_style_drawer)),
                ChoiceOption(true, stringResource(R.string.in_app_browser_style_full_screen)),
            ),
        selected = fullScreen,
        onSelect = { if (it != fullScreen) onSelect(it) },
        modifier = modifier,
    )
}

/** Where Recents and Most Used come from, with the System / Quick Search choice below the title. */
@Composable
private fun AppUsageSourceTile(
    fromSystem: Boolean,
    hasUsagePermission: Boolean,
    onSelect: (Boolean) -> Unit,
    index: Int,
    count: Int,
) {
    val setting = BooleanSettings.APP_USAGE_FROM_SYSTEM.setting
    SegmentedTile(index = index, count = count) {
        Column {
            SegmentedTileRow(
                title = stringResource(setting.titleRes),
                description = setting.descriptionRes?.let { stringResource(it) },
                leading = { TonalIconBadge(MaterialSymbols.History) },
            )
            AppUsageSourceChoice(
                fromSystem = fromSystem,
                hasUsagePermission = hasUsagePermission,
                onSelect = onSelect,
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

/**
 * System or Quick Search as the source of Recents and Most Used, in Settings and in its app-setting
 * search result. Quick Search stays selected until Usage Access is granted, since it is what ranks them.
 */
@Composable
internal fun AppUsageSourceChoice(
    fromSystem: Boolean,
    hasUsagePermission: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = fromSystem && hasUsagePermission
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(true, stringResource(R.string.app_usage_source_system)),
                ChoiceOption(false, stringResource(R.string.app_name)),
            ),
        selected = selected,
        // Tapping Quick Search while System is chosen but not granted withdraws that choice.
        onSelect = { if (it != selected || it != fromSystem) onSelect(it) },
        modifier = modifier,
    )
}

private data class ToggleItem(
    val key: AppSettingsToggleKey,
    val titleRes: Int,
    val subtitleRes: Int,
    val leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
)
