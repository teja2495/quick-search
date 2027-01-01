package com.tk.quicksearch.search.appSettings

import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import com.tk.quicksearch.search.core.AppThemeMode
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.floatingButton.FloatingVoiceTyping
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.shared.featureFlags.FeatureFlag
import com.tk.quicksearch.tools.placeFinder.PlaceFinderSetting

internal const val APP_SETTINGS_RESULT_LIMIT = 25

class AppSettingsSearchHandler(
    private val repository: AppSettingsRepository,
    private val userPreferences: UserAppPreferences,
    private val isLowRamDevice: Boolean = false,
) {
    private class CatalogSnapshot(
        val preparedCatalog: List<PreparedAppSettingData> = emptyList(),
        val preparedById: Map<String, PreparedAppSettingData> = emptyMap(),
        val preparedSortedByTitle: List<PreparedAppSettingData> = emptyList(),
    )

    @Volatile private var catalog = CatalogSnapshot()
    private val loadLock = Any()

    fun loadSettings() {
        synchronized(loadLock) {
            publishCatalog(repository.loadSettings())
        }
    }

    /** Preloads the app-settings catalog and prepared search index off the main thread. */
    fun prewarm() {
        ensureLoaded()
    }

    fun getSettingsByIds(ids: Set<String>): Map<String, AppSettingResult> {
        if (ids.isEmpty()) return emptyMap()
        ensureLoaded()
        val byId = catalog.preparedById
        val visibility = newVisibilityEvaluator()
        val result = LinkedHashMap<String, AppSettingResult>(ids.size)
        for (id in ids) {
            val entry = byId[id] ?: continue
            if (visibility.isVisible(entry.visibilityRule)) {
                result[id] = entry.setting
            }
        }
        return result
    }

    fun getAvailableSettings(): List<AppSettingResult> {
        ensureLoaded()
        val visibility = newVisibilityEvaluator()
        val sorted = catalog.preparedSortedByTitle
        val result = ArrayList<AppSettingResult>(sorted.size)
        for (i in sorted.indices) {
            val entry = sorted[i]
            if (visibility.isVisible(entry.visibilityRule)) {
                result.add(entry.setting)
            }
        }
        return result
    }

    fun searchSettings(
        queryContext: SearchQueryContext,
        recentSettingScores: Map<String, Int> = getRecentSettingScores(),
        settingOpenCounts: Map<String, Int> = getSettingOpenCounts(),
        secondaryRankingSignal: com.tk.quicksearch.search.models.SecondaryRankingSignal =
            userPreferences.getSecondaryRankingSignal(),
        enableFuzzyMatching: Boolean = false,
        resultLimit: Int = APP_SETTINGS_RESULT_LIMIT,
    ): List<AppSettingResult> {
        ensureLoaded()
        val visibility = newVisibilityEvaluator()
        return AppSettingsSearchAlgorithm.searchPrepared(
            preparedCatalog = catalog.preparedCatalog,
            queryContext = queryContext,
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            enableFuzzyMatching = enableFuzzyMatching,
            isLowRamDevice = isLowRamDevice,
            isVisible = visibility::isVisible,
        )
    }

    private fun ensureLoaded() {
        if (catalog.preparedCatalog.isNotEmpty()) return
        synchronized(loadLock) {
            if (catalog.preparedCatalog.isEmpty()) {
                publishCatalog(repository.loadSettings())
            }
        }
    }

    private fun publishCatalog(settings: List<AppSettingResult>) {
        val prepared =
            AppSettingsSearchAlgorithm.prepareCatalog(
                fullList = settings,
                visibilityRuleClassifier = ::classifyVisibilityRule,
            )
        val byId = HashMap<String, PreparedAppSettingData>(prepared.size)
        for (entry in prepared) {
            byId[entry.setting.id] = entry
        }
        val sorted = prepared.sortedBy { it.alphabeticalKey }
        catalog =
            CatalogSnapshot(
                preparedCatalog = prepared,
                preparedById = byId,
                preparedSortedByTitle = sorted,
            )
    }

    private fun getRecentSettingScores(): Map<String, Int> =
        userPreferences.getRecentResultRecencyIndex().appSettingScores

    private fun getSettingOpenCounts(): Map<String, Int> =
        userPreferences.getRecentResultRecencyIndex().appSettingOpenCounts

    private fun newVisibilityEvaluator(): VisibilityEvaluator = VisibilityEvaluator()

    /**
     * Evaluates each conditional visibility rule at most once per search/lookup, and only when a
     * row governed by that rule is actually checked.
     */
    private inner class VisibilityEvaluator {
        // -1 = uncomputed, 0 = hidden, 1 = visible
        private val cache = ByteArray(AppSettingVisibilityRule.entries.size) { -1 }

        fun isVisible(rule: AppSettingVisibilityRule): Boolean {
            if (rule == AppSettingVisibilityRule.ALWAYS_VISIBLE) return true
            val ordinal = rule.ordinal
            val cached = cache[ordinal]
            if (cached >= 0) return cached == 1.toByte()
            val visible = computeVisible(rule)
            cache[ordinal] = if (visible) 1 else 0
            return visible
        }

        private fun computeVisible(rule: AppSettingVisibilityRule): Boolean =
            when (rule) {
                AppSettingVisibilityRule.ALWAYS_VISIBLE -> true
                AppSettingVisibilityRule.EXCLUDED_ITEMS -> hasExcludedItems()
                AppSettingVisibilityRule.NICKNAMES -> userPreferences.hasAnyNicknameItems()
                AppSettingVisibilityRule.TRIGGERS -> userPreferences.hasAnyTriggerItems()
                AppSettingVisibilityRule.PINNED_NOTIFICATION_ITEMS ->
                    repository.hasPinnedNotificationItems()
                AppSettingVisibilityRule.TOP_RESULT_INDICATOR ->
                    !userPreferences.isPhysicalKeyboardConnected() &&
                        userPreferences.isOpenTopResultUsingKeyboardEnabled()
                AppSettingVisibilityRule.PINNED_SECTIONS_ORDER ->
                    !userPreferences.isUnifiedPinnedItemsEnabled()
                AppSettingVisibilityRule.TOP_MATCHES_OPTIONS ->
                    userPreferences.isTopMatchesEnabled()
                AppSettingVisibilityRule.APP_SUGGESTION_TABS ->
                    userPreferences.areAppSuggestionsEnabled()
                AppSettingVisibilityRule.AI_PROVIDER ->
                    userPreferences.hasConfiguredAiProviderHint()
                AppSettingVisibilityRule.DECISION_MODEL ->
                    FeatureFlag.DECISION_MODEL.isEnabled && userPreferences.hasDecisionModelProviderHint()
                AppSettingVisibilityRule.ROUTINES -> FeatureFlag.ROUTINES.isEnabled
                AppSettingVisibilityRule.PLACE_FINDER_LOCATION ->
                    userPreferences.hasConfiguredAiProviderHint() &&
                        userPreferences.isBooleanSettingEnabled(PlaceFinderSetting)
                AppSettingVisibilityRule.FUZZY_SEARCH -> !isLowRamDevice
                AppSettingVisibilityRule.APP_RESULT_ROWS ->
                    SearchSection.APPS.name !in userPreferences.getDisabledSections()
                AppSettingVisibilityRule.ARCHIVED_APPS ->
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                AppSettingVisibilityRule.AMOLED_THEME ->
                    userPreferences.getAppThemeMode() != AppThemeMode.LIGHT &&
                        !userPreferences.isDeviceThemeEnabled()
                // Assistant Voice Mode only applies, and only shows in Settings, while Quick Search is the assistant.
                AppSettingVisibilityRule.ASSISTANT_VOICE_MODE ->
                    repository.isDefaultAssistant()
                AppSettingVisibilityRule.OPEN_KEYBOARD_BUTTON ->
                    !userPreferences.isBottomSearchBarEnabled()
                AppSettingVisibilityRule.KEYBOARD_RECENT_APPS_ONLY ->
                    repository.isDefaultLauncher() && !userPreferences.isOpenKeyboardOnLaunchEnabled()
                AppSettingVisibilityRule.AUTO_OPEN_VOICE_ONLY ->
                    userPreferences.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT.setting)
                AppSettingVisibilityRule.AUTO_OPEN_APPS_ONLY ->
                    userPreferences.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT.setting)
                AppSettingVisibilityRule.AUTO_OPEN_SEARCH_ENGINE ->
                    userPreferences.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT.setting)
                AppSettingVisibilityRule.HOME_SECTION_TITLES ->
                    !userPreferences.isCardLayoutEnabled()
                AppSettingVisibilityRule.OVERLAY_TRANSPARENCY ->
                    userPreferences.isOverlayModeEnabled() && !isAmoledOverlay()
                AppSettingVisibilityRule.SPEECH_TO_TEXT_MODEL -> TinyAsrStore.isSupported
                AppSettingVisibilityRule.VOICE_FLOATING_ICON ->
                    FloatingVoiceTyping.isSupported &&
                        userPreferences.isBooleanSettingEnabled(BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting)
            }
    }

    /** The AMOLED overlay is always solid black, so its transparency can't be adjusted. */
    private fun isAmoledOverlay(): Boolean =
        userPreferences.isAmoledThemeEnabled() &&
            !userPreferences.isDeviceThemeEnabled() &&
            when (userPreferences.getAppThemeMode()) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM ->
                    (Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
            }

    private fun hasExcludedItems(): Boolean =
        userPreferences.getSuggestionHiddenPackages().isNotEmpty() ||
            userPreferences.getResultHiddenPackages().isNotEmpty() ||
            userPreferences.getAllAppsHiddenPackages().isNotEmpty() ||
            userPreferences.getExcludedContactIds().isNotEmpty() ||
            userPreferences.getExcludedFileUris().isNotEmpty() ||
            userPreferences.getExcludedFileExtensions().isNotEmpty() ||
            userPreferences.getExcludedSettingIds().isNotEmpty() ||
            userPreferences.getExcludedAppShortcutIds().isNotEmpty() ||
            userPreferences.getExcludedOtherItemIds().isNotEmpty()

    private companion object {
        val PAGE_EXCLUDED_ITEMS = AppSettingsTarget.Page(SettingsDetailType.EXCLUDED_ITEMS)
        val PAGE_NICKNAMES = AppSettingsTarget.Page(SettingsDetailType.NICKNAMES)
        val PAGE_TRIGGERS = AppSettingsTarget.Page(SettingsDetailType.TRIGGERS)
        val PAGE_ROUTINES = AppSettingsTarget.Page(SettingsDetailType.ROUTINES)
        val PAGE_GEMINI_API_CONFIG = AppSettingsTarget.Page(SettingsDetailType.GEMINI_API_CONFIG)
        val OPEN_KEYBOARD_BUTTON_ID = BooleanSettings.OPEN_KEYBOARD_BUTTON.setting.searchId
        val KEYBOARD_RECENT_APPS_ONLY_ID = BooleanSettings.KEYBOARD_RECENT_APPS_ONLY.setting.searchId
        val AUTO_OPEN_VOICE_ONLY_ID = BooleanSettings.AUTO_OPEN_TOP_RESULT_VOICE_ONLY.setting.searchId
        val AUTO_OPEN_APPS_ONLY_ID = BooleanSettings.AUTO_OPEN_TOP_RESULT_APPS_ONLY.setting.searchId
        val AUTO_OPEN_SEARCH_ENGINE_ID = BooleanSettings.AUTO_OPEN_TOP_RESULT_SEARCH_ENGINE.setting.searchId
        val HOME_SECTION_TITLES_ID = BooleanSettings.HOME_SECTION_TITLES.setting.searchId
        val AI_CURRENT_LOCATION_ID = BooleanSettings.AI_CURRENT_LOCATION.setting.searchId
        val PLACE_FINDER_LOCATION_ID = BooleanSettings.PLACE_FINDER_CURRENT_LOCATION.setting.searchId
        val VOICE_FLOATING_ICON_ID = BooleanSettings.VOICE_FLOATING_ICON.setting.searchId
        val SPEECH_TO_TEXT_MODEL_ID = BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting.searchId

        fun classifyVisibilityRule(setting: AppSettingResult): AppSettingVisibilityRule =
            when {
                setting.destination == PAGE_EXCLUDED_ITEMS ->
                    AppSettingVisibilityRule.EXCLUDED_ITEMS
                setting.destination == PAGE_NICKNAMES ->
                    AppSettingVisibilityRule.NICKNAMES
                setting.destination == PAGE_TRIGGERS ->
                    AppSettingVisibilityRule.TRIGGERS
                setting.destination == AppSettingsRouteAction.PINNED_NOTIFICATION_ITEMS ->
                    AppSettingVisibilityRule.PINNED_NOTIFICATION_ITEMS
                setting.toggleKey == AppSettingsToggleKey.TOP_RESULT_INDICATOR ->
                    AppSettingVisibilityRule.TOP_RESULT_INDICATOR
                setting.destination == AppSettingsRouteAction.PINNED_SECTIONS_ORDER ->
                    AppSettingVisibilityRule.PINNED_SECTIONS_ORDER
                setting.destination == AppSettingsRouteAction.TOP_MATCHES_PRIORITY ||
                    setting.id == TOP_MATCHES_COUNT_SETTING_ID ->
                    AppSettingVisibilityRule.TOP_MATCHES_OPTIONS
                setting.id == APP_SUGGESTION_TABS_SETTING_ID ->
                    AppSettingVisibilityRule.APP_SUGGESTION_TABS
                setting.destination == PAGE_GEMINI_API_CONFIG ||
                    setting.id == AI_CURRENT_LOCATION_ID ||
                    setting.destination == AppSettingsRouteAction.AI_MODEL ->
                    AppSettingVisibilityRule.AI_PROVIDER
                setting.destination == AppSettingsRouteAction.DECISION_MODEL ->
                    AppSettingVisibilityRule.DECISION_MODEL
                setting.destination == PAGE_ROUTINES ->
                    AppSettingVisibilityRule.ROUTINES
                setting.id == PLACE_FINDER_LOCATION_ID ->
                    AppSettingVisibilityRule.PLACE_FINDER_LOCATION
                setting.toggleKey == AppSettingsToggleKey.FUZZY_SEARCH ->
                    AppSettingVisibilityRule.FUZZY_SEARCH
                setting.toggleKey == AppSettingsToggleKey.APP_RESULT_ROWS ->
                    AppSettingVisibilityRule.APP_RESULT_ROWS
                setting.toggleKey == AppSettingsToggleKey.INCLUDE_ARCHIVED_APPS_IN_SEARCH ->
                    AppSettingVisibilityRule.ARCHIVED_APPS
                setting.toggleKey == AppSettingsToggleKey.AMOLED_THEME ->
                    AppSettingVisibilityRule.AMOLED_THEME
                setting.toggleKey == AppSettingsToggleKey.ASSISTANT_LAUNCH_VOICE_MODE ->
                    AppSettingVisibilityRule.ASSISTANT_VOICE_MODE
                setting.id == AUTO_OPEN_VOICE_ONLY_ID ->
                    AppSettingVisibilityRule.AUTO_OPEN_VOICE_ONLY
                setting.id == AUTO_OPEN_APPS_ONLY_ID ->
                    AppSettingVisibilityRule.AUTO_OPEN_APPS_ONLY
                setting.id == AUTO_OPEN_SEARCH_ENGINE_ID ->
                    AppSettingVisibilityRule.AUTO_OPEN_SEARCH_ENGINE
                setting.id == HOME_SECTION_TITLES_ID ->
                    AppSettingVisibilityRule.HOME_SECTION_TITLES
                setting.id == OPEN_KEYBOARD_BUTTON_ID ->
                    AppSettingVisibilityRule.OPEN_KEYBOARD_BUTTON
                setting.id == KEYBOARD_RECENT_APPS_ONLY_ID ->
                    AppSettingVisibilityRule.KEYBOARD_RECENT_APPS_ONLY
                setting.toggleKey == AppSettingsToggleKey.OVERLAY_TRANSPARENCY ->
                    AppSettingVisibilityRule.OVERLAY_TRANSPARENCY
                setting.id == VOICE_FLOATING_ICON_ID ->
                    AppSettingVisibilityRule.VOICE_FLOATING_ICON
                setting.id == SPEECH_TO_TEXT_MODEL_ID ->
                    AppSettingVisibilityRule.SPEECH_TO_TEXT_MODEL
                else -> AppSettingVisibilityRule.ALWAYS_VISIBLE
            }
    }
}
