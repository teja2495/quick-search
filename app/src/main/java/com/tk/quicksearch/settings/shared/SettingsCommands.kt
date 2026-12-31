package com.tk.quicksearch.settings.shared

import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.search.appSettings.AppSettingsToggleKey
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.core.AccentColorMode
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.search.core.AppThemeMode
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.app.LauncherAppIcon
import com.tk.quicksearch.search.core.HomeTextColor
import com.tk.quicksearch.search.core.SearchBarStyle
import com.tk.quicksearch.search.core.SearchSectionRegistry
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.core.setAutoOpenTopResultDelay
import com.tk.quicksearch.search.core.setBooleanSetting
import com.tk.quicksearch.search.core.setOverlayTransparency
import com.tk.quicksearch.search.models.SecondaryRankingSignal

sealed interface SettingsCommand {
    data class SetBoolean(
        val setting: BooleanSetting,
        val enabled: Boolean,
    ) : SettingsCommand

    data class Toggle(
        val key: AppSettingsToggleKey,
        val enabled: Boolean,
    ) : SettingsCommand

    data class WebSuggestionsCount(val count: Int) : SettingsCommand

    data class RecentQueriesDisplayCount(val count: Int) : SettingsCommand

    data class AppResultRowCount(val rowCount: Int) : SettingsCommand

    data class SecondaryRanking(val signal: SecondaryRankingSignal) : SettingsCommand

    data class AppSuggestionTabEnabled(
        val tab: AppSuggestionTabType,
        val enabled: Boolean,
    ) : SettingsCommand

    data class TopMatchesLimit(val limit: Int) : SettingsCommand

    data class AutoOpenTopResultDelay(val delayMs: Int) : SettingsCommand

    data class TopMatchesSectionOrder(val order: List<SearchSection>) : SettingsCommand

    data class HomePinnedSectionOrder(val order: List<SearchSection>) : SettingsCommand

    data class TopMatchesSectionEnabled(
        val section: SearchSection,
        val enabled: Boolean,
    ) : SettingsCommand

    data class AppGridColumns(val columns: AppColumns) : SettingsCommand

    data class AllAppsColumns(val columns: AppColumns) : SettingsCommand

    data class AppIconSizeStep(val step: Int) : SettingsCommand

    data class SearchEngineCompactRowCount(val rowCount: Int) : SettingsCommand

    data class FontScaleMultiplier(val multiplier: Float) : SettingsCommand

    data class UseSystemFont(val enabled: Boolean) : SettingsCommand

    data class HomeTextColorOverride(val color: HomeTextColor) : SettingsCommand

    data class SearchBarStyleSetting(val style: SearchBarStyle) : SettingsCommand

    data class ResultCardStyleSetting(val style: com.tk.quicksearch.search.core.ResultCardStyle) : SettingsCommand

    data class WallpaperBackgroundAlpha(val alpha: Float) : SettingsCommand

    data class WallpaperBlurRadius(val radius: Float) : SettingsCommand

    data class OverlayThemeIntensity(val intensity: Float) : SettingsCommand

    data class OverlayTransparency(val transparency: Float) : SettingsCommand

    data class AppThemeSetting(val theme: AppTheme) : SettingsCommand

    data class AppThemeModeSetting(val mode: AppThemeMode) : SettingsCommand

    data class BackgroundSourceSetting(val source: BackgroundSource) : SettingsCommand

    data class AccentColorModeSetting(val mode: AccentColorMode) : SettingsCommand

    data class CustomAccentColorSetting(val argb: Int) : SettingsCommand

    data class CustomImageUriSetting(val uri: String?) : SettingsCommand

    data class IconPackPackageSetting(val packageName: String?) : SettingsCommand

    data object ResetAllAppIcons : SettingsCommand

    data class AppIconShapeSetting(val shape: AppIconShape) : SettingsCommand

    data class AppIconCornerPercent(val percent: Int) : SettingsCommand

    /** Notification badges show the count (true) or a dot (false). */
    data class NotificationCountsSetting(val enabled: Boolean) : SettingsCommand

    data class LauncherAppIconSetting(val icon: LauncherAppIcon) : SettingsCommand
}

internal fun SearchViewModel.applySettingsCommand(command: SettingsCommand) {
    when (command) {
        is SettingsCommand.SetBoolean -> setBooleanSetting(command.setting, command.enabled)
        is SettingsCommand.Toggle -> {
            val sectionToggle = SearchSectionRegistry.sectionForToggle(command.key)
            if (sectionToggle != null) {
                setSectionEnabled(sectionToggle, command.enabled)
                return
            }
            when (command.key) {
                AppSettingsToggleKey.OVERLAY_MODE -> setOverlayModeEnabled(command.enabled)
                AppSettingsToggleKey.ONE_HANDED_MODE -> setOneHandedMode(command.enabled)
                AppSettingsToggleKey.BOTTOM_SEARCHBAR -> setBottomSearchBarEnabled(command.enabled)
                AppSettingsToggleKey.COMPACT_LAYOUT -> setCardLayoutEnabled(!command.enabled)
                AppSettingsToggleKey.UNIFIED_PINNED_ITEMS ->
                    setUnifiedPinnedItemsEnabled(command.enabled)
                AppSettingsToggleKey.PINNED_APP_SHORTCUTS_IN_APP_GRID ->
                    setPinnedAppShortcutsInAppGridEnabled(command.enabled)
                AppSettingsToggleKey.SHOW_STATUS_BAR -> setStatusBarVisible(command.enabled)
                AppSettingsToggleKey.SEARCH_HINTS -> setSearchHintsEnabled(command.enabled)
                AppSettingsToggleKey.SETTINGS_ICON -> setSettingsIconEnabled(command.enabled)
                AppSettingsToggleKey.MIC_ICON ->
                    setSearchBarStyle(uiState.value.searchBarStyle.copy(showMicIcon = command.enabled))
                AppSettingsToggleKey.APP_LABELS -> setShowAppLabels(command.enabled)
                AppSettingsToggleKey.SEARCH_ENGINE_COMPACT_MODE ->
                    setSearchEngineCompactMode(command.enabled)
                AppSettingsToggleKey.SEARCH_ENGINE_ALIAS_SUFFIX ->
                    setAliasSuffixEnabled(command.enabled)
                AppSettingsToggleKey.ALIAS_TRIGGER_AFTER_SPACE ->
                    setAliasTriggerAfterSpaceEnabled(command.enabled)
                AppSettingsToggleKey.APP_SUGGESTIONS -> setAppSuggestionsEnabled(command.enabled)
                AppSettingsToggleKey.SHOW_ALL_APPS_BUTTON -> setShowAllAppsButton(command.enabled)
                AppSettingsToggleKey.INCLUDE_NON_LAUNCHABLE_APPS_IN_SEARCH ->
                    setIncludeNonLaunchableAppsInSearch(command.enabled)
                AppSettingsToggleKey.INCLUDE_ARCHIVED_APPS_IN_SEARCH ->
                    setIncludeArchivedAppsInSearch(command.enabled)
                AppSettingsToggleKey.SHOW_IN_RECENTS -> setShowInRecents(command.enabled)
                AppSettingsToggleKey.NOTIFICATION_DOTS -> setNotificationDotsEnabled(command.enabled)
                AppSettingsToggleKey.WEB_SUGGESTIONS -> setWebSuggestionsEnabled(command.enabled)
                AppSettingsToggleKey.RECENT_QUERIES -> setRecentQueriesEnabled(command.enabled)
                AppSettingsToggleKey.FUZZY_SEARCH -> setFuzzySearchEnabled(command.enabled)
                AppSettingsToggleKey.TOP_MATCHES -> setTopMatchesEnabled(command.enabled)
                AppSettingsToggleKey.TOP_RESULT_INDICATOR ->
                    setTopResultIndicatorEnabled(command.enabled)
                AppSettingsToggleKey.OPEN_TOP_RESULT_USING_KEYBOARD ->
                    setOpenTopResultUsingKeyboardEnabled(command.enabled)
                AppSettingsToggleKey.OPEN_KEYBOARD -> setOpenKeyboardOnLaunchEnabled(command.enabled)
                AppSettingsToggleKey.CLEAR_QUERY -> setClearQueryOnLaunchEnabled(command.enabled)
                AppSettingsToggleKey.AUTO_CLOSE_OVERLAY ->
                    setAutoCloseOverlayEnabled(command.enabled)
                AppSettingsToggleKey.CIRCULAR_APP_ICONS ->
                    setAppIconShape(
                        if (command.enabled) {
                            AppIconShape.CIRCLE
                        } else {
                            AppIconShape.DEFAULT
                        },
                    )
                AppSettingsToggleKey.SHOW_FOLDERS -> setShowFolders(command.enabled)
                AppSettingsToggleKey.SHOW_SYSTEM_FILES -> setShowSystemFiles(command.enabled)
                AppSettingsToggleKey.DIRECT_DIAL -> setDirectDialEnabled(command.enabled)
                AppSettingsToggleKey.NUMBER_SEARCH -> setNumberSearchEnabled(command.enabled)
                AppSettingsToggleKey.ASSISTANT_LAUNCH_VOICE_MODE ->
                    setAssistantLaunchVoiceModeEnabled(command.enabled)
                AppSettingsToggleKey.THEMED_ICONS -> setThemedIconsEnabled(command.enabled)
                AppSettingsToggleKey.DEVICE_THEME -> setDeviceThemeEnabled(command.enabled)
                AppSettingsToggleKey.AMOLED_THEME -> setAmoledThemeEnabled(command.enabled)
                AppSettingsToggleKey.SEARCH_CHROME_BLUR -> setSearchChromeBlurEnabled(command.enabled)
                AppSettingsToggleKey.USE_SYSTEM_FONT -> setUseSystemFont(command.enabled)
                AppSettingsToggleKey.CURRENCY_CONVERTER -> setCurrencyConverterEnabled(command.enabled)
                AppSettingsToggleKey.WORLD_CLOCK -> setWorldClockEnabled(command.enabled)
                AppSettingsToggleKey.DICTIONARY -> setDictionaryEnabled(command.enabled)
                AppSettingsToggleKey.WEATHER -> setWeatherEnabled(command.enabled)
                // Need a permission and live outside SearchUiState; see SearchRouteSettingActions.
                AppSettingsToggleKey.APP_NOTIFICATIONS,
                AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH,
                AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH,
                -> Unit
                AppSettingsToggleKey.APPS_PER_ROW,
                AppSettingsToggleKey.APP_RESULT_ROWS,
                AppSettingsToggleKey.FONT_SIZE,
                AppSettingsToggleKey.APP_ICON_SIZE,
                AppSettingsToggleKey.HOME_TEXT_COLOR,
                AppSettingsToggleKey.ACCENT_COLOR,
                AppSettingsToggleKey.OVERLAY_TRANSPARENCY -> Unit
                AppSettingsToggleKey.SEARCH_APPS,
                AppSettingsToggleKey.SEARCH_APP_SHORTCUTS,
                AppSettingsToggleKey.SEARCH_CONTACTS,
                AppSettingsToggleKey.SEARCH_FILES,
                AppSettingsToggleKey.SEARCH_DEVICE_SETTINGS,
                AppSettingsToggleKey.SEARCH_CALENDAR,
                AppSettingsToggleKey.SEARCH_REMINDERS,
                AppSettingsToggleKey.SEARCH_NOTES,
                AppSettingsToggleKey.SEARCH_BOOKMARKS,
                AppSettingsToggleKey.SEARCH_APP_SETTINGS,
                -> Unit
            }
        }

        is SettingsCommand.WebSuggestionsCount -> setWebSuggestionsCount(command.count)
        is SettingsCommand.RecentQueriesDisplayCount -> setRecentQueriesDisplayCount(command.count)
        is SettingsCommand.AppResultRowCount -> setAppResultRowCount(command.rowCount)
        is SettingsCommand.SecondaryRanking -> setSecondaryRankingSignal(command.signal)
        is SettingsCommand.AppSuggestionTabEnabled ->
            setAppSuggestionTabEnabled(command.tab, command.enabled)
        is SettingsCommand.TopMatchesLimit -> setTopMatchesLimit(command.limit)
        is SettingsCommand.AutoOpenTopResultDelay -> setAutoOpenTopResultDelay(command.delayMs)
        is SettingsCommand.TopMatchesSectionOrder -> setTopMatchesSectionOrder(command.order)
        is SettingsCommand.HomePinnedSectionOrder -> setHomePinnedSectionOrder(command.order)
        is SettingsCommand.TopMatchesSectionEnabled ->
            setTopMatchesSectionEnabled(command.section, command.enabled)
        is SettingsCommand.AppGridColumns -> setAppGridColumns(command.columns)
        is SettingsCommand.AllAppsColumns -> setAllAppsColumns(command.columns)
        is SettingsCommand.AppIconSizeStep -> setAppIconSizeStep(command.step)
        is SettingsCommand.SearchEngineCompactRowCount ->
            setSearchEngineCompactRowCount(command.rowCount)
        is SettingsCommand.FontScaleMultiplier -> setFontScaleMultiplier(command.multiplier)
        is SettingsCommand.UseSystemFont -> setUseSystemFont(command.enabled)
        is SettingsCommand.HomeTextColorOverride -> setHomeTextColorOverride(command.color)
        is SettingsCommand.SearchBarStyleSetting -> setSearchBarStyle(command.style)
        is SettingsCommand.ResultCardStyleSetting -> setResultCardStyle(command.style)
        is SettingsCommand.WallpaperBackgroundAlpha -> setWallpaperBackgroundAlpha(command.alpha)
        is SettingsCommand.WallpaperBlurRadius -> setWallpaperBlurRadius(command.radius)
        is SettingsCommand.OverlayThemeIntensity -> setOverlayThemeIntensity(command.intensity)
        is SettingsCommand.OverlayTransparency -> setOverlayTransparency(command.transparency)
        is SettingsCommand.AppThemeSetting -> setAppTheme(command.theme)
        is SettingsCommand.AppThemeModeSetting -> setAppThemeMode(command.mode)
        is SettingsCommand.BackgroundSourceSetting -> setBackgroundSource(command.source)
        is SettingsCommand.AccentColorModeSetting -> setAccentColorMode(command.mode)
        is SettingsCommand.CustomAccentColorSetting -> setCustomAccentColorArgb(command.argb)
        is SettingsCommand.CustomImageUriSetting -> setCustomImageUri(command.uri)
        is SettingsCommand.IconPackPackageSetting -> setIconPackPackage(command.packageName)
        is SettingsCommand.ResetAllAppIcons -> resetAllAppIconsToDefault()
        is SettingsCommand.AppIconShapeSetting -> setAppIconShape(command.shape)
        is SettingsCommand.AppIconCornerPercent -> setAppIconCornerPercent(command.percent)
        is SettingsCommand.NotificationCountsSetting -> setNotificationCountsEnabled(command.enabled)
        is SettingsCommand.LauncherAppIconSetting -> setLauncherAppIcon(command.icon)
    }
}

internal fun SearchUiState.isAppSettingToggleEnabled(toggleKey: AppSettingsToggleKey): Boolean {
    SearchSectionRegistry.sectionForToggle(toggleKey)?.let { section ->
        return !disabledSections.contains(section)
    }

    return when (toggleKey) {
        AppSettingsToggleKey.OVERLAY_MODE -> overlayModeEnabled
        AppSettingsToggleKey.ONE_HANDED_MODE -> oneHandedMode
        AppSettingsToggleKey.BOTTOM_SEARCHBAR -> bottomSearchBarEnabled
        AppSettingsToggleKey.COMPACT_LAYOUT -> !cardLayoutEnabled
        AppSettingsToggleKey.UNIFIED_PINNED_ITEMS -> unifiedPinnedItemsEnabled
        AppSettingsToggleKey.PINNED_APP_SHORTCUTS_IN_APP_GRID -> pinnedAppShortcutsInAppGrid
        AppSettingsToggleKey.SHOW_STATUS_BAR -> showStatusBar
        AppSettingsToggleKey.SEARCH_HINTS -> searchHintsEnabled
        AppSettingsToggleKey.SETTINGS_ICON -> settingsIconEnabled
        AppSettingsToggleKey.MIC_ICON -> searchBarStyle.showMicIcon
        AppSettingsToggleKey.APP_LABELS -> showAppLabels
        AppSettingsToggleKey.SEARCH_ENGINE_COMPACT_MODE -> isSearchEngineCompactMode
        AppSettingsToggleKey.SEARCH_ENGINE_ALIAS_SUFFIX -> isAliasSuffixEnabled
        AppSettingsToggleKey.ALIAS_TRIGGER_AFTER_SPACE -> isAliasTriggerAfterSpaceEnabled
        AppSettingsToggleKey.APP_SUGGESTIONS -> appSuggestionsEnabled
        AppSettingsToggleKey.SHOW_ALL_APPS_BUTTON -> showAllAppsButton
        AppSettingsToggleKey.INCLUDE_NON_LAUNCHABLE_APPS_IN_SEARCH ->
            includeNonLaunchableAppsInSearch
        AppSettingsToggleKey.INCLUDE_ARCHIVED_APPS_IN_SEARCH -> includeArchivedAppsInSearch
        AppSettingsToggleKey.SHOW_IN_RECENTS -> showInRecents
        AppSettingsToggleKey.NOTIFICATION_DOTS -> notificationDotsEnabled
        AppSettingsToggleKey.WEB_SUGGESTIONS -> webSuggestionsEnabled
        AppSettingsToggleKey.RECENT_QUERIES -> recentQueriesEnabled
        AppSettingsToggleKey.FUZZY_SEARCH -> fuzzySearchEnabled
        AppSettingsToggleKey.TOP_MATCHES -> topMatchesEnabled
        AppSettingsToggleKey.TOP_RESULT_INDICATOR -> topResultIndicatorEnabled
        AppSettingsToggleKey.OPEN_TOP_RESULT_USING_KEYBOARD -> openTopResultUsingKeyboardEnabled
        AppSettingsToggleKey.OPEN_KEYBOARD -> openKeyboardOnLaunch
        AppSettingsToggleKey.CLEAR_QUERY -> clearQueryOnLaunch
        AppSettingsToggleKey.AUTO_CLOSE_OVERLAY -> autoCloseOverlay
        AppSettingsToggleKey.CIRCULAR_APP_ICONS -> appIconShape == AppIconShape.CIRCLE
        AppSettingsToggleKey.SHOW_FOLDERS -> showFolders
        AppSettingsToggleKey.SHOW_SYSTEM_FILES -> showSystemFiles
        AppSettingsToggleKey.DIRECT_DIAL -> directDialEnabled
        AppSettingsToggleKey.NUMBER_SEARCH -> numberSearchEnabled
        AppSettingsToggleKey.ASSISTANT_LAUNCH_VOICE_MODE -> assistantLaunchVoiceModeEnabled
        AppSettingsToggleKey.THEMED_ICONS -> themedIconsEnabled
        AppSettingsToggleKey.DEVICE_THEME -> deviceThemeEnabled
        AppSettingsToggleKey.AMOLED_THEME -> amoledThemeEnabled
        AppSettingsToggleKey.SEARCH_CHROME_BLUR -> searchChromeBlurEnabled
        AppSettingsToggleKey.USE_SYSTEM_FONT -> useSystemFont
        AppSettingsToggleKey.CURRENCY_CONVERTER -> currencyConverterEnabled
        AppSettingsToggleKey.WORLD_CLOCK -> worldClockEnabled
        AppSettingsToggleKey.DICTIONARY -> dictionaryEnabled
        AppSettingsToggleKey.WEATHER -> weatherEnabled
        // Read by rememberAppSettingToggleChecked, which follows their own stores.
        AppSettingsToggleKey.APP_NOTIFICATIONS,
        AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH,
        AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH,
        -> false
        AppSettingsToggleKey.APPS_PER_ROW,
        AppSettingsToggleKey.APP_RESULT_ROWS,
        AppSettingsToggleKey.FONT_SIZE,
        AppSettingsToggleKey.APP_ICON_SIZE,
        AppSettingsToggleKey.HOME_TEXT_COLOR,
        AppSettingsToggleKey.ACCENT_COLOR,
        AppSettingsToggleKey.OVERLAY_TRANSPARENCY -> false
        AppSettingsToggleKey.SEARCH_APPS,
        AppSettingsToggleKey.SEARCH_APP_SHORTCUTS,
        AppSettingsToggleKey.SEARCH_CONTACTS,
        AppSettingsToggleKey.SEARCH_FILES,
        AppSettingsToggleKey.SEARCH_DEVICE_SETTINGS,
        AppSettingsToggleKey.SEARCH_CALENDAR,
        AppSettingsToggleKey.SEARCH_REMINDERS,
        AppSettingsToggleKey.SEARCH_NOTES,
        AppSettingsToggleKey.SEARCH_BOOKMARKS,
        AppSettingsToggleKey.SEARCH_APP_SETTINGS,
        -> false
    }
}
