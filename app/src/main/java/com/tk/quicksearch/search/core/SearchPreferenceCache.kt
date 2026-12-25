package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.app.LauncherAppIcon
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.data.userAppPreferences.StartupPreferencesFacade
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.tools.inlineSearch.SearchToolType

internal data class SearchPreferenceCache(
    val enabledFileTypes: Set<FileType> = emptySet(),
    val showFolders: Boolean = false,
    val showSystemFiles: Boolean = false,
    val folderWhitelistPatterns: Set<String> = emptySet(),
    val folderBlacklistPatterns: Set<String> = emptySet(),
    val excludedFileExtensions: Set<String> = emptySet(),
    val oneHandedMode: Boolean = false,
    val bottomSearchBarEnabled: Boolean = false,
    val unifiedPinnedItemsEnabled: Boolean = false,
    val searchHintsEnabled: Boolean = true,
    val settingsIconEnabled: Boolean = true,
    val topResultIndicatorEnabled: Boolean = false,
    val openTopResultUsingKeyboardEnabled: Boolean = true,
    val accentColorMode: AccentColorMode = AccentColorMode.FROM_WALLPAPER,
    val customAccentColorArgb: Int = UiPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_ARGB,
    val openKeyboardOnLaunch: Boolean = true,
    val overlayModeEnabled: Boolean = false,
    val autoCloseOverlay: Boolean = true,
    val directDialEnabled: Boolean = false,
    val assistantLaunchVoiceModeEnabled: Boolean = false,
    val hasSeenDirectDialChoice: Boolean = false,
    val appSuggestionsEnabled: Boolean = true,
    val showAllAppsButton: Boolean = false,
    val selectedAppSuggestionTab: AppSuggestionTabType = AppSuggestionTabType.RECENTS,
    val enabledAppSuggestionTabs: Set<AppSuggestionTabType> = AppSuggestionTabType.DefaultEnabledTabs,
    val showAppLabels: Boolean = true,
    val appGridColumns: AppColumns = AppColumns.Default,
    val appIconSizeStep: Int = UiPreferences.DEFAULT_APP_ICON_SIZE_STEP,
    val appIconShape: AppIconShape = AppIconShape.DEFAULT,
    val launcherAppIcon: LauncherAppIcon = LauncherAppIcon.DEFAULT,
    val themedIconsEnabled: Boolean = false,
    val deviceThemeEnabled: Boolean = false,
    val amoledThemeEnabled: Boolean = false,
    val searchChromeBlurEnabled: Boolean = true,
    val maskUnsupportedIconPackIcons: Boolean = true,
    val wallpaperBackgroundAlpha: Float = UiPreferences.DEFAULT_WALLPAPER_BACKGROUND_ALPHA,
    val wallpaperBlurRadius: Float = UiPreferences.DEFAULT_WALLPAPER_BLUR_RADIUS,
    val appTheme: AppTheme = AppTheme.MONOCHROME,
    val overlayThemeIntensity: Float = UiPreferences.DEFAULT_OVERLAY_THEME_INTENSITY,
    val fontScaleMultiplier: Float = UiPreferences.DEFAULT_FONT_SCALE_MULTIPLIER,
    val useSystemFont: Boolean = false,
    val backgroundSource: BackgroundSource = BackgroundSource.THEME,
    val customImageUri: String? = null,
    val lockedShortcutTarget: SearchTarget? = null,
    val lockedAliasSearchSection: SearchSection? = null,
    val lockedToolMode: SearchToolType? = null,
    val lockedCurrencyConverterAlias: Boolean = false,
    val lockedWorldClockAlias: Boolean = false,
    val lockedDictionaryAlias: Boolean = false,
    val lockedWeatherAlias: Boolean = false,
    val lockedPlaceFinderAlias: Boolean = false,
    val clearQueryOnLaunch: Boolean = false,
    val amazonDomain: String? = null,
) {
    companion object {
        fun from(
            config: StartupPreferencesFacade.StartupConfig,
            assistantLaunchVoiceModeEnabled: Boolean,
        ): SearchPreferenceCache {
            return from(
                prefs = config.startupPreferences,
                assistantLaunchVoiceModeEnabled = assistantLaunchVoiceModeEnabled,
            ).copy(oneHandedMode = config.oneHandedMode)
        }

        fun from(
            prefs: StartupPreferencesFacade.StartupPreferences,
            assistantLaunchVoiceModeEnabled: Boolean,
        ): SearchPreferenceCache {
            return SearchPreferenceCache(
                enabledFileTypes = prefs.enabledFileTypes,
                showFolders = prefs.showFolders,
                showSystemFiles = prefs.showSystemFiles,
                folderWhitelistPatterns = prefs.folderWhitelistPatterns,
                folderBlacklistPatterns = prefs.folderBlacklistPatterns,
                excludedFileExtensions = prefs.excludedFileExtensions,
                oneHandedMode = prefs.oneHandedMode,
                bottomSearchBarEnabled = prefs.bottomSearchBarEnabled,
                unifiedPinnedItemsEnabled = prefs.unifiedPinnedItemsEnabled,
                searchHintsEnabled = prefs.searchHintsEnabled,
                settingsIconEnabled = prefs.settingsIconEnabled,
                topResultIndicatorEnabled = prefs.topResultIndicatorEnabled,
                openTopResultUsingKeyboardEnabled = prefs.openTopResultUsingKeyboardEnabled,
                accentColorMode = prefs.accentColorMode,
                customAccentColorArgb = prefs.customAccentColorArgb,
                openKeyboardOnLaunch = prefs.openKeyboardOnLaunch,
                overlayModeEnabled = prefs.overlayModeEnabled,
                autoCloseOverlay = prefs.autoCloseOverlay,
                directDialEnabled = prefs.directDialEnabled,
                assistantLaunchVoiceModeEnabled = assistantLaunchVoiceModeEnabled,
                hasSeenDirectDialChoice = prefs.hasSeenDirectDialChoice,
                appSuggestionsEnabled = prefs.appSuggestionsEnabled,
                showAllAppsButton = prefs.showAllAppsButton,
                selectedAppSuggestionTab = prefs.selectedAppSuggestionTab,
                enabledAppSuggestionTabs = prefs.enabledAppSuggestionTabs,
                showAppLabels = prefs.showAppLabels,
                appGridColumns = prefs.appGridColumns,
                appIconSizeStep = prefs.appIconSizeStep,
                appIconShape = prefs.appIconShape,
                launcherAppIcon = prefs.launcherAppIcon,
                themedIconsEnabled = prefs.themedIconsEnabled,
                deviceThemeEnabled = prefs.deviceThemeEnabled,
                amoledThemeEnabled = prefs.amoledThemeEnabled,
                searchChromeBlurEnabled = prefs.searchChromeBlurEnabled,
                maskUnsupportedIconPackIcons = prefs.maskUnsupportedIconPackIcons,
                wallpaperBackgroundAlpha = prefs.wallpaperBackgroundAlpha,
                wallpaperBlurRadius = prefs.wallpaperBlurRadius,
                appTheme = prefs.appTheme,
                overlayThemeIntensity = prefs.overlayThemeIntensity.coerceIn(
                    UiPreferences.MIN_OVERLAY_THEME_INTENSITY,
                    UiPreferences.MAX_OVERLAY_THEME_INTENSITY,
                ),
                fontScaleMultiplier = prefs.fontScaleMultiplier.coerceIn(
                    UiPreferences.MIN_FONT_SCALE_MULTIPLIER,
                    UiPreferences.MAX_FONT_SCALE_MULTIPLIER,
                ),
                useSystemFont = prefs.useSystemFont,
                backgroundSource = prefs.backgroundSource,
                customImageUri = prefs.customImageUri,
                clearQueryOnLaunch = prefs.clearQueryOnLaunch,
                amazonDomain = prefs.amazonDomain,
            )
        }
    }
}
