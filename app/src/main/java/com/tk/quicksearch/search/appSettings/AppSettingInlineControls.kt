package com.tk.quicksearch.search.appSettings

import androidx.compose.foundation.layout.heightIn
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.shared.ui.components.SliderWithValue
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.AppColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import com.tk.quicksearch.shared.ui.components.AppSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.overlay.overlayBlurUnsupportedNote
import com.tk.quicksearch.overlay.overlayTransparencySteps
import com.tk.quicksearch.overlay.rememberMaxOverlayTransparency
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.core.AccentColorMode
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.settings.settingsDetailScreen.AppSuggestionTabCheckboxes
import com.tk.quicksearch.settings.settingsDetailScreen.SecondaryRankingChoices
import com.tk.quicksearch.settings.settingsDetailScreen.AppUsageSourceChoice
import com.tk.quicksearch.settings.settingsDetailScreen.InAppBrowserStyleChoice
import com.tk.quicksearch.settings.settingsDetailScreen.AutoOpenTopResultOptions
import com.tk.quicksearch.settings.settingsDetailScreen.VoiceFloatingIconInlineToggle
import com.tk.quicksearch.settings.shared.SettingsNestedCheckbox
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.search.core.AppThemeMode
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.core.HomeTextColor
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.settings.appearanceSettings.AccentColorChoices
import com.tk.quicksearch.settings.appearanceSettings.AppIconCornerSlider
import com.tk.quicksearch.settings.appearanceSettings.FONT_SIZE_STEPS
import com.tk.quicksearch.settings.appearanceSettings.SteppedTransparency
import com.tk.quicksearch.settings.searchEngineSettings.SearchEngineCompactRowChoices
import com.tk.quicksearch.settings.searchEngineSettings.SearchEngineStyleChoices
import com.tk.quicksearch.settings.toolsSettings.PlaceFinderLocationCheckbox
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.util.WallpaperUtils
import com.tk.quicksearch.shared.util.hapticToggle
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val THEME_MODE_SETTING_ID = "app_settings_theme_mode"
internal const val TOP_MATCHES_COUNT_SETTING_ID = "app_settings_top_matches_count"
internal const val SEARCH_RESULT_RANKING_SETTING_ID = "app_settings_search_result_ranking"
internal const val APP_SUGGESTION_TABS_SETTING_ID = "app_settings_app_suggestion_tabs"
internal const val ALL_APPS_SETTING_ID = "app_settings_all_apps"

/** State and callbacks for app-setting rows that edit their value inline instead of toggling. */
data class AppSettingInlineControls(
    val fontScaleMultiplier: Float = UiPreferences.DEFAULT_FONT_SCALE_MULTIPLIER,
    val onFontScaleMultiplierChange: (Float) -> Unit = {},
    val overlayTransparency: Float = UiPreferences.DEFAULT_OVERLAY_TRANSPARENCY,
    val onOverlayTransparencyChange: (Float) -> Unit = {},
    val appIconSizeStep: Int = UiPreferences.DEFAULT_APP_ICON_SIZE_STEP,
    val onAppIconSizeStepChange: (Int) -> Unit = {},
    val allAppsColumns: AppColumns = AppColumns.Default,
    val onAllAppsColumnsChange: (AppColumns) -> Unit = {},
    val homeTextColorOverride: HomeTextColor? = null,
    val onHomeTextColorChange: (HomeTextColor) -> Unit = {},
    val backgroundSource: BackgroundSource = BackgroundSource.THEME,
    val customImageUri: String? = null,
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val onAppThemeModeChange: (AppThemeMode) -> Unit = {},
    val topMatchesLimit: Int = UiPreferences.DEFAULT_TOP_MATCHES_LIMIT,
    val onTopMatchesLimitChange: (Int) -> Unit = {},
    val hasEnabledSearchEngines: Boolean = false,
    val searchEngineCompactMode: Boolean = false,
    val onSearchEngineCompactModeChange: (Boolean) -> Unit = {},
    val searchEngineCompactRowCount: Int = 1,
    val onSearchEngineCompactRowCountChange: (Int) -> Unit = {},
    val recentQueriesDisplayCount: Int = UiPreferences.DEFAULT_RECENT_QUERIES_DISPLAY_COUNT,
    val onRecentQueriesDisplayCountChange: (Int) -> Unit = {},
    val notificationCountsEnabled: Boolean = false,
    val onNotificationCountsEnabledChange: (Boolean) -> Unit = {},
    val onAppIconCornerPercentChange: (Int) -> Unit = {},
    val appTheme: AppTheme = AppTheme.MONOCHROME,
    val deviceThemeEnabled: Boolean = false,
    val wallpaperAccentAvailable: Boolean = false,
    val accentColorMode: AccentColorMode = AccentColorMode.NONE,
    val customAccentColorArgb: Int = UiPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_ARGB,
    val onAccentColorModeChange: (AccentColorMode) -> Unit = {},
    val onCustomAccentColorChange: (Int) -> Unit = {},
    val aiModel: AiModelInlineState = AiModelInlineState(),
    val secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
    val onSecondaryRankingSignalChange: (SecondaryRankingSignal) -> Unit = {},
    val enabledAppSuggestionTabs: Set<AppSuggestionTabType> = AppSuggestionTabType.DefaultEnabledTabs,
    val onAppSuggestionTabEnabledChange: (AppSuggestionTabType, Boolean) -> Unit = { _, _ -> },
    val showAllAppsButton: Boolean = false,
    val onShowAllAppsButtonChange: (Boolean) -> Unit = {},
    val compactPinnedContactLabels: Boolean = true,
    val onCompactPinnedContactLabelsChange: (Boolean) -> Unit = {},
    val voiceFloatingIcon: Boolean = false,
    val onVoiceFloatingIconChange: (Boolean) -> Unit = {},
    val fullAppNames: Boolean = false,
    val onFullAppNamesChange: (Boolean) -> Unit = {},
    val homeSectionTitles: Boolean = true,
    val onHomeSectionTitlesChange: (Boolean) -> Unit = {},
    val autoOpenVoiceOnly: Boolean = false,
    val onAutoOpenVoiceOnlyChange: (Boolean) -> Unit = {},
    val autoOpenAppsOnly: Boolean = false,
    val onAutoOpenAppsOnlyChange: (Boolean) -> Unit = {},
    val autoOpenDelayMs: Int = UiPreferences.DEFAULT_AUTO_OPEN_TOP_RESULT_DELAY_MS,
    val onAutoOpenDelayChange: (Int) -> Unit = {},
    val autoOpenSearchEngine: Boolean = false,
    val onAutoOpenSearchEngineChange: (Boolean) -> Unit = {},
    val inAppBrowserFullScreen: Boolean = false,
    val onInAppBrowserFullScreenChange: (Boolean) -> Unit = {},
    val appUsageFromSystem: Boolean = false,
    val hasUsagePermission: Boolean = false,
    val onAppUsageFromSystemChange: (Boolean) -> Unit = {},
    val placeFinderCurrentLocation: Boolean = false,
    val onPlaceFinderCurrentLocationChange: (Boolean) -> Unit = {},
    val aliasTriggerAfterSpace: Boolean = true,
    val onAliasTriggerAfterSpaceChange: (Boolean) -> Unit = {},
)

val LocalAppSettingInlineControls = compositionLocalOf { AppSettingInlineControls() }

internal val AppSettingResult.hasInlineControl: Boolean
    get() =
        toggleKey == AppSettingsToggleKey.FONT_SIZE ||
            toggleKey == AppSettingsToggleKey.APP_ICON_SIZE ||
            toggleKey == AppSettingsToggleKey.HOME_TEXT_COLOR ||
            toggleKey == AppSettingsToggleKey.ACCENT_COLOR ||
            toggleKey == AppSettingsToggleKey.OVERLAY_TRANSPARENCY ||
            toggleKey == AppSettingsToggleKey.SEARCH_ENGINE_COMPACT_MODE ||
            id == THEME_MODE_SETTING_ID ||
            id == TOP_MATCHES_COUNT_SETTING_ID ||
            id == SEARCH_RESULT_RANKING_SETTING_ID ||
            id == APP_SUGGESTION_TABS_SETTING_ID ||
            id == ALL_APPS_SETTING_ID ||
            id == BooleanSettings.IN_APP_BROWSER_FULL_SCREEN.setting.searchId ||
            id == BooleanSettings.APP_USAGE_FROM_SYSTEM.setting.searchId ||
            destination == AppSettingsRouteAction.AI_MODEL ||
            destination == AppSettingsRouteAction.DECISION_MODEL

@Composable
internal fun AppSettingInlineControlContent(setting: AppSettingResult) {
    val controls = LocalAppSettingInlineControls.current
    when {
        setting.toggleKey == AppSettingsToggleKey.FONT_SIZE ->
            FontSizeInlineSlider(controls.fontScaleMultiplier, controls.onFontScaleMultiplierChange)
        setting.toggleKey == AppSettingsToggleKey.OVERLAY_TRANSPARENCY -> {
            val maxTransparency = rememberMaxOverlayTransparency()
            val steps = overlayTransparencySteps(maxTransparency)
            overlayBlurUnsupportedNote(maxTransparency)?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SteppedTransparency(
                transparency = controls.overlayTransparency,
                steps = steps,
                onTransparencyChange = controls.onOverlayTransparencyChange,
                maxTransparency = maxTransparency,
            ) { value, valueText, onValueChange, onValueChangeFinished ->
                InlineSliderRow(
                    value = value,
                    onValueChange = onValueChange,
                    valueRange = 0f..maxTransparency,
                    steps = steps,
                    label = valueText,
                    onValueChangeFinished = onValueChangeFinished,
                )
            }
        }
        setting.toggleKey == AppSettingsToggleKey.APP_ICON_SIZE ->
            IconSizeInlineSlider(controls.appIconSizeStep, controls.onAppIconSizeStepChange)
        setting.toggleKey == AppSettingsToggleKey.HOME_TEXT_COLOR -> HomeTextColorInlineChips(controls)
        setting.toggleKey == AppSettingsToggleKey.ACCENT_COLOR ->
            AccentColorChoices(
                accentColorMode = controls.accentColorMode,
                customAccentColorArgb = controls.customAccentColorArgb,
                wallpaperAccentAvailable = controls.wallpaperAccentAvailable,
                appTheme = controls.appTheme,
                deviceThemeEnabled = controls.deviceThemeEnabled,
                onAccentColorModeChange = controls.onAccentColorModeChange,
                onCustomAccentColorChange = controls.onCustomAccentColorChange,
                modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
            )
        setting.toggleKey == AppSettingsToggleKey.SEARCH_ENGINE_COMPACT_MODE -> {
            Column(
                modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
            ) {
                SearchEngineStyleChoices(
                    compact = controls.searchEngineCompactMode,
                    onSelect = controls.onSearchEngineCompactModeChange,
                    enabled = controls.hasEnabledSearchEngines,
                )
                if (controls.hasEnabledSearchEngines && controls.searchEngineCompactMode) {
                    SearchEngineCompactRowChoices(
                        rowCount = controls.searchEngineCompactRowCount,
                        onSelect = controls.onSearchEngineCompactRowCountChange,
                    )
                }
            }
        }
        setting.id == THEME_MODE_SETTING_ID ->
            ThemeModeInlineChips(controls)
        setting.id == TOP_MATCHES_COUNT_SETTING_ID ->
            TopMatchesCountInlineSlider(controls.topMatchesLimit, controls.onTopMatchesLimitChange)
        setting.id == SEARCH_RESULT_RANKING_SETTING_ID ->
            SecondaryRankingChoices(
                selectedSignal = controls.secondaryRankingSignal,
                onSelectSignal = controls.onSecondaryRankingSignalChange,
                modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
            )
        setting.id == APP_SUGGESTION_TABS_SETTING_ID ->
            AppSuggestionTabCheckboxes(
                enabledTabs = controls.enabledAppSuggestionTabs,
                onTabEnabledChange = controls.onAppSuggestionTabEnabledChange,
                modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
            )
        setting.id == ALL_APPS_SETTING_ID ->
            SettingsNestedCheckbox(
                label = stringResource(R.string.all_apps_show_button_checkbox),
                checked = controls.showAllAppsButton,
                onCheckedChange = controls.onShowAllAppsButtonChange,
                modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall),
            )
        setting.id == BooleanSettings.IN_APP_BROWSER_FULL_SCREEN.setting.searchId ->
            InAppBrowserStyleChoice(
                fullScreen = controls.inAppBrowserFullScreen,
                onSelect = controls.onInAppBrowserFullScreenChange,
                modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
            )
        setting.id == BooleanSettings.APP_USAGE_FROM_SYSTEM.setting.searchId ->
            AppUsageSourceChoice(
                fromSystem = controls.appUsageFromSystem,
                hasUsagePermission = controls.hasUsagePermission,
                onSelect = controls.onAppUsageFromSystemChange,
                modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
            )
        setting.destination == AppSettingsRouteAction.AI_MODEL -> AiModelInlineContent(controls.aiModel)
        setting.destination == AppSettingsRouteAction.DECISION_MODEL ->
            DecisionModelInlineContent(controls.aiModel.configuredProviderIds)
    }
}

@Composable
private fun FontSizeInlineSlider(
    fontScaleMultiplier: Float,
    onChange: (Float) -> Unit,
) {
    val view = LocalView.current
    val committedIndex =
        FONT_SIZE_STEPS.indices.minByOrNull { abs(FONT_SIZE_STEPS[it].scale - fontScaleMultiplier) } ?: 2
    var sliderValue by remember(committedIndex) { mutableFloatStateOf(committedIndex.toFloat()) }
    val activeIndex = sliderValue.roundToInt().coerceIn(0, FONT_SIZE_STEPS.lastIndex)

    InlineSliderRow(
        value = sliderValue,
        onValueChange = { value ->
            sliderValue = value
            val index = value.roundToInt().coerceIn(0, FONT_SIZE_STEPS.lastIndex)
            if (index != committedIndex) {
                hapticToggle(view)()
                onChange(FONT_SIZE_STEPS[index].scale)
            }
        },
        valueRange = 0f..FONT_SIZE_STEPS.lastIndex.toFloat(),
        steps = FONT_SIZE_STEPS.size - 2,
        label = stringResource(FONT_SIZE_STEPS[activeIndex].labelRes),
    )
}

@Composable
private fun IconSizeInlineSlider(
    appIconSizeStep: Int,
    onChange: (Int) -> Unit,
) {
    val view = LocalView.current
    InlineSliderRow(
        value = appIconSizeStep.toFloat(),
        onValueChange = { value ->
            val step = value.roundToInt()
            if (step != appIconSizeStep) {
                hapticToggle(view)()
                onChange(step)
            }
        },
        valueRange =
            UiPreferences.MIN_APP_ICON_SIZE_STEP.toFloat()..
                UiPreferences.MAX_APP_ICON_SIZE_STEP.toFloat(),
        steps = UiPreferences.MAX_APP_ICON_SIZE_STEP - UiPreferences.MIN_APP_ICON_SIZE_STEP - 1,
        label =
            stringResource(
                R.string.settings_app_icon_size_percent,
                UiPreferences.appIconSizePercent(appIconSizeStep),
            ),
    )
}

@Composable
private fun TopMatchesCountInlineSlider(
    topMatchesLimit: Int,
    onChange: (Int) -> Unit,
) {
    val view = LocalView.current
    val limitOptions = UiPreferences.TOP_MATCHES_LIMIT_OPTIONS
    val currentIndex = limitOptions.indexOf(topMatchesLimit).coerceAtLeast(0)
    InlineSliderRow(
        value = currentIndex.toFloat(),
        onValueChange = { value ->
            val index = value.roundToInt().coerceIn(0, limitOptions.lastIndex)
            if (index != currentIndex) {
                hapticToggle(view)()
                onChange(limitOptions[index])
            }
        },
        valueRange = 0f..limitOptions.lastIndex.toFloat(),
        steps = limitOptions.size - 2,
        label = topMatchesLimit.toString(),
    )
}

@Composable
internal fun SearchHistoryCountSlider() {
    val view = LocalView.current
    val controls = LocalAppSettingInlineControls.current
    val options = UiPreferences.RECENT_QUERIES_DISPLAY_COUNT_OPTIONS
    val savedIndex = options.indexOf(controls.recentQueriesDisplayCount).coerceAtLeast(0)
    var selectedIndex by remember(savedIndex) { mutableIntStateOf(savedIndex) }
    InlineSliderRow(
        value = selectedIndex.toFloat(),
        onValueChange = { value ->
            val index = value.roundToInt().coerceIn(0, options.lastIndex)
            if (index != selectedIndex) {
                selectedIndex = index
                hapticToggle(view)()
            }
        },
        valueRange = 0f..options.lastIndex.toFloat(),
        steps = options.size - 2,
        label = options[selectedIndex].toString(),
        onValueChangeFinished = {
            if (selectedIndex != savedIndex) {
                controls.onRecentQueriesDisplayCountChange(options[selectedIndex])
            }
        },
    )
}

/** Dots or Count for the notification badge, shown under the enabled notification dots row. */
@Composable
internal fun NotificationBadgeStyleInlineChoice() {
    val controls = LocalAppSettingInlineControls.current
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(false, stringResource(R.string.notification_dots_style_dots)),
                ChoiceOption(true, stringResource(R.string.notification_dots_style_count)),
            ),
        selected = controls.notificationCountsEnabled,
        onSelect = { showCount ->
            if (showCount != controls.notificationCountsEnabled) {
                controls.onNotificationCountsEnabledChange(showCount)
            }
        },
        modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
    )
}

/** Corner radius slider shown under the enabled Circular App Icons row. */
@Composable
internal fun AppIconCornerInlineSlider() {
    val controls = LocalAppSettingInlineControls.current
    AppIconCornerSlider(
        onSetAppIconCornerPercent = controls.onAppIconCornerPercentChange,
        modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
    )
}

/** Show Labels, nested under the Compact Pinned Contacts row while it's on. */
@Composable
internal fun CompactPinnedContactLabelsInlineCheckbox() {
    val controls = LocalAppSettingInlineControls.current
    SettingsNestedCheckbox(
        label = stringResource(R.string.settings_compact_pinned_contact_labels_checkbox_label),
        checked = controls.compactPinnedContactLabels,
        onCheckedChange = controls.onCompactPinnedContactLabelsChange,
        modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall),
    )
}

/** Show system-wide floating icon, nested under the TinyASR row while it's on. */
@Composable
internal fun VoiceFloatingIconInlineControl() {
    val controls = LocalAppSettingInlineControls.current
    VoiceFloatingIconInlineToggle(
        checked = controls.voiceFloatingIcon,
        onCheckedChange = controls.onVoiceFloatingIconChange,
        modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
    )
}

/** Show full names, nested under the App Labels row while it's on. */
@Composable
internal fun FullAppNamesInlineCheckbox() {
    val controls = LocalAppSettingInlineControls.current
    SettingsNestedCheckbox(
        label = stringResource(R.string.full_app_names_checkbox_label),
        checked = controls.fullAppNames,
        onCheckedChange = controls.onFullAppNamesChange,
        modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall),
    )
}

/** Show Section Titles in Home, nested under the Compact Layout row while it's on. */
@Composable
internal fun HomeSectionTitlesInlineCheckbox() {
    val controls = LocalAppSettingInlineControls.current
    SettingsNestedCheckbox(
        label = stringResource(R.string.settings_show_section_titles),
        checked = controls.homeSectionTitles,
        onCheckedChange = controls.onHomeSectionTitlesChange,
        modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall),
    )
}

/** The delay slider and checkboxes nested under the Automatically Open Top Result row while it's on. */
@Composable
internal fun AutoOpenTopResultInlineOptions() {
    val controls = LocalAppSettingInlineControls.current
    AutoOpenTopResultOptions(
        delayMs = controls.autoOpenDelayMs,
        onDelayChange = controls.onAutoOpenDelayChange,
        voiceOnly = controls.autoOpenVoiceOnly,
        onVoiceOnlyChange = controls.onAutoOpenVoiceOnlyChange,
        appsOnly = controls.autoOpenAppsOnly,
        onAppsOnlyChange = controls.onAutoOpenAppsOnlyChange,
        searchEngine = controls.autoOpenSearchEngine,
        onSearchEngineChange = controls.onAutoOpenSearchEngineChange,
        modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
    )
}

/** Use current location for results, nested under the Place Finder row while it's on. */
@Composable
internal fun PlaceFinderLocationInlineCheckbox() {
    val controls = LocalAppSettingInlineControls.current
    PlaceFinderLocationCheckbox(
        checked = controls.placeFinderCurrentLocation,
        onCheckedChange = controls.onPlaceFinderCurrentLocationChange,
        modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
    )
}

/** Space required after Alias, nested under the Alias after Query row while it's on. */
@Composable
internal fun AliasSuffixSpaceInlineCheckbox() {
    val controls = LocalAppSettingInlineControls.current
    SettingsNestedCheckbox(
        label = stringResource(R.string.settings_alias_suffix_space_required),
        checked = controls.aliasTriggerAfterSpace,
        onCheckedChange = controls.onAliasTriggerAfterSpaceChange,
        modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall),
    )
}

/** Full-width slider for inline app-setting rows, with a track that stays visible on result cards. */
@Composable
internal fun InlineSliderRow(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    label: String,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    SliderWithValue(
        modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall),
        valueSpacing = DesignTokens.SpacingSmall,
        valueLabel = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) { sliderModifier ->
        AppSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            colors =
                SliderDefaults.colors(
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.TintTonalAlpha),
                    inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            modifier = sliderModifier.heightIn(min = DesignTokens.MinTouchTarget),
        )
    }
}

@Composable
private fun HomeTextColorInlineChips(controls: AppSettingInlineControls) {
    val context = LocalContext.current
    val defaultColor = if (LocalAppIsDarkTheme.current) HomeTextColor.WHITE else HomeTextColor.BLACK
    val wallpaperDefaultColor by produceState(
        initialValue = defaultColor,
        controls.backgroundSource,
        controls.customImageUri,
    ) {
        value =
            WallpaperUtils.getBackgroundAppearance(context, controls.backgroundSource, controls.customImageUri)
                ?.isDark
                ?.let { isDark -> if (isDark) HomeTextColor.WHITE else HomeTextColor.BLACK }
                ?: defaultColor
    }
    val selected = controls.homeTextColorOverride ?: wallpaperDefaultColor
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(
                    value = HomeTextColor.WHITE,
                    label = stringResource(R.string.widget_text_icon_color_white),
                    icon = MaterialSymbols.LightMode,
                ),
                ChoiceOption(
                    value = HomeTextColor.BLACK,
                    label = stringResource(R.string.widget_text_icon_color_black),
                    icon = MaterialSymbols.DarkMode,
                ),
            ),
        selected = selected,
        onSelect = { color -> if (color != selected) controls.onHomeTextColorChange(color) },
        modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
    )
}

/** Plain labels: the row shares its width with the trailing chevron, too narrow for three icons. */
@Composable
private fun ThemeModeInlineChips(controls: AppSettingInlineControls) {
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(AppThemeMode.LIGHT, stringResource(R.string.common_theme_light)),
                ChoiceOption(AppThemeMode.DARK, stringResource(R.string.common_theme_dark)),
                ChoiceOption(AppThemeMode.SYSTEM, stringResource(R.string.common_theme_system)),
            ),
        selected = controls.appThemeMode,
        onSelect = { mode -> if (mode != controls.appThemeMode) controls.onAppThemeModeChange(mode) },
        modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
    )
}
