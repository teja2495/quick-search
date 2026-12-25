package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.app.LauncherAppIcon
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.data.userAppPreferences.StartupPreferencesFacade
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import java.util.concurrent.atomic.AtomicBoolean

internal data class SearchRuntimeState(
    var cachedAllSearchableApps: List<AppInfo> = emptyList(),
    @Volatile var startupConfig: StartupPreferencesFacade.StartupConfig? = null,
    val hasStartedStartupPhases: AtomicBoolean = AtomicBoolean(false),
    @Volatile var resumeNeedsStaticDataRefresh: Boolean = false,
    @Volatile var lastBrowserTargetRefreshMs: Long = 0L,
    var prefCache: SearchPreferenceCache,
    var enabledFileTypes: Set<FileType> = emptySet(),
    var showFolders: Boolean = false,
    var showSystemFiles: Boolean = false,
    var folderWhitelistPatterns: Set<String> = emptySet(),
    var folderBlacklistPatterns: Set<String> = emptySet(),
    var excludedFileExtensions: Set<String> = emptySet(),
    var oneHandedMode: Boolean = false,
    var bottomSearchBarEnabled: Boolean = false,
    var unifiedPinnedItemsEnabled: Boolean = false,
    var searchHintsEnabled: Boolean = true,
    var settingsIconEnabled: Boolean = true,
    var topResultIndicatorEnabled: Boolean = false,
    var openTopResultUsingKeyboardEnabled: Boolean = true,
    var accentColorMode: AccentColorMode = AccentColorMode.FROM_WALLPAPER,
    var customAccentColorArgb: Int = UiPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_ARGB,
    var openKeyboardOnLaunch: Boolean = true,
    var overlayModeEnabled: Boolean = false,
    var autoCloseOverlay: Boolean = true,
    var directDialEnabled: Boolean = false,
    var assistantLaunchVoiceModeEnabled: Boolean = false,
    var hasSeenDirectDialChoice: Boolean = false,
    var appSuggestionsEnabled: Boolean = true,
    var showAppLabels: Boolean = true,
    var appGridColumns: AppColumns,
    var appIconSizeStep: Int = UiPreferences.DEFAULT_APP_ICON_SIZE_STEP,
    var appIconShape: AppIconShape = AppIconShape.DEFAULT,
    var launcherAppIcon: LauncherAppIcon = LauncherAppIcon.DEFAULT,
    var themedIconsEnabled: Boolean = false,
    var deviceThemeEnabled: Boolean = false,
    var amoledThemeEnabled: Boolean = false,
    var searchChromeBlurEnabled: Boolean = true,
    var wallpaperBackgroundAlpha: Float,
    var wallpaperBlurRadius: Float,
    var appTheme: AppTheme = AppTheme.MONOCHROME,
    var overlayThemeIntensity: Float,
    var fontScaleMultiplier: Float,
    var useSystemFont: Boolean = false,
    var backgroundSource: BackgroundSource = BackgroundSource.THEME,
    var customImageUri: String? = null,
    var lockedShortcutTarget: SearchTarget? = null,
    var lockedAliasSearchSection: SearchSection? = null,
    var lockedToolMode: SearchToolType? = null,
    var lockedCurrencyConverterAlias: Boolean = false,
    var lockedWorldClockAlias: Boolean = false,
    var lockedDictionaryAlias: Boolean = false,
    var lockedWeatherAlias: Boolean = false,
    var lockedPlaceFinderAlias: Boolean = false,
    var lockedCustomToolId: String? = null,
    var clearQueryOnLaunch: Boolean = false,
    var amazonDomain: String? = null,
    var pendingNavigationClear: Boolean = false,
    var isStartupComplete: Boolean = false,
    var wallpaperAvailable: Boolean = false,
    @Volatile var shouldRecordPendingQuickAnswerQueryInHistory: Boolean = true,
)
