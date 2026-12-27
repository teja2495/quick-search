package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.core.AccentColorMode
import com.tk.quicksearch.app.LauncherAppIcon
import com.tk.quicksearch.search.core.SearchSection

open class UiPreferencesFeatures(context: Context) : UiPreferencesCore(context) {
    // Stored in the backed-up prefs so Auto Backup restores it; older installs kept it in session prefs.
    // A restored pack that isn't installed is dropped by IconPackService.refreshIconPacks.
    fun getSelectedIconPackPackage(): String? {
        prefs.getString(UiPreferences.KEY_SELECTED_ICON_PACK, null)?.let { return it }
        val legacy = sessionPrefs.getString(UiPreferences.KEY_SELECTED_ICON_PACK, null) ?: return null
        setSelectedIconPackPackage(legacy)
        return legacy
    }

    fun setSelectedIconPackPackage(packageName: String?) {
        val editor = prefs.edit()
        if (packageName.isNullOrBlank()) {
            editor.remove(UiPreferences.KEY_SELECTED_ICON_PACK)
        } else {
            editor.putString(UiPreferences.KEY_SELECTED_ICON_PACK, packageName)
        }
        editor.apply()
        sessionPrefs.edit().remove(UiPreferences.KEY_SELECTED_ICON_PACK).apply()
    }

    fun isIconPackUnsupportedIconMaskEnabled(): Boolean =
            getBooleanPref(UiPreferences.KEY_ICON_PACK_UNSUPPORTED_ICON_MASK_ENABLED, true)

    fun setIconPackUnsupportedIconMaskEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_ICON_PACK_UNSUPPORTED_ICON_MASK_ENABLED, enabled)
    }

    fun getAppIconShape(): AppIconShape {
        val saved = prefs.getString(UiPreferences.KEY_APP_ICON_SHAPE, null)
        return saved?.let { runCatching { AppIconShape.valueOf(it) }.getOrNull() }
                ?: AppIconShape.DEFAULT
    }

    fun setAppIconShape(shape: AppIconShape) {
        prefs.edit().putString(UiPreferences.KEY_APP_ICON_SHAPE, shape.name).apply()
    }

    fun getAppIconCornerPercent(): Int =
            UiPreferences.normalizeAppIconCornerPercent(
                    prefs.getInt(
                            UiPreferences.KEY_APP_ICON_CORNER_PERCENT,
                            UiPreferences.DEFAULT_APP_ICON_CORNER_PERCENT,
                    ),
            )

    fun setAppIconCornerPercent(percent: Int) {
        prefs.edit()
                .putInt(
                        UiPreferences.KEY_APP_ICON_CORNER_PERCENT,
                        UiPreferences.normalizeAppIconCornerPercent(percent),
                )
                .apply()
    }

    fun getLauncherAppIcon(): LauncherAppIcon {
        val saved = prefs.getString(UiPreferences.KEY_LAUNCHER_APP_ICON, null)
        return saved?.let { runCatching { LauncherAppIcon.valueOf(it) }.getOrNull() }
                ?: LauncherAppIcon.DEFAULT
    }

    fun setLauncherAppIcon(selection: LauncherAppIcon) {
        prefs.edit().putString(UiPreferences.KEY_LAUNCHER_APP_ICON, selection.name).apply()
    }

    fun isThemedIconsEnabled(): Boolean = getBooleanPref(UiPreferences.KEY_THEMED_ICONS_ENABLED, false)

    fun setThemedIconsEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_THEMED_ICONS_ENABLED, enabled)
    }

    fun isDeviceThemeEnabled(): Boolean = getBooleanPref(UiPreferences.KEY_DEVICE_THEME_ENABLED, false)

    fun setDeviceThemeEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_DEVICE_THEME_ENABLED, enabled)
    }

    fun isAmoledThemeEnabled(): Boolean = getBooleanPref(UiPreferences.KEY_AMOLED_THEME_ENABLED, false)

    fun setAmoledThemeEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_AMOLED_THEME_ENABLED, enabled)
    }

    fun isSearchChromeBlurEnabled(): Boolean = getBooleanPref(UiPreferences.KEY_SEARCH_CHROME_BLUR_ENABLED, true)

    fun setSearchChromeBlurEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_SEARCH_CHROME_BLUR_ENABLED, enabled)
    }

    fun isWallpaperAccentEnabled(): Boolean =
            getAccentColorMode() == AccentColorMode.FROM_WALLPAPER

    fun setWallpaperAccentEnabled(enabled: Boolean) {
        setAccentColorMode(
                if (enabled) AccentColorMode.FROM_WALLPAPER else AccentColorMode.NONE,
        )
    }

    fun getAccentColorMode(): AccentColorMode =
            UiPreferences.resolveAccentColorMode(
                    savedModeName = prefs.getString(UiPreferences.KEY_ACCENT_COLOR_MODE, null),
                    wallpaperAccentEnabled = getBooleanPref(UiPreferences.KEY_WALLPAPER_ACCENT_ENABLED, true),
            )

    fun setAccentColorMode(mode: AccentColorMode) {
        prefs.edit()
                .putString(UiPreferences.KEY_ACCENT_COLOR_MODE, mode.name)
                .putBoolean(UiPreferences.KEY_WALLPAPER_ACCENT_ENABLED, mode == AccentColorMode.FROM_WALLPAPER)
                .apply()
    }

    fun getCustomAccentColorArgb(): Int =
            prefs.getInt(UiPreferences.KEY_CUSTOM_ACCENT_COLOR_ARGB, UiPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_ARGB)

    fun setCustomAccentColorArgb(argb: Int) {
        prefs.edit().putInt(UiPreferences.KEY_CUSTOM_ACCENT_COLOR_ARGB, argb).apply()
    }

    /** Whether the collapsible settings card [cardKey] is expanded; UI state, so not backed up. */
    fun isAppearanceCardExpanded(cardKey: String, defaultExpanded: Boolean = false): Boolean =
            sessionPrefs.getBoolean(UiPreferences.KEY_APPEARANCE_CARD_EXPANDED_PREFIX + cardKey, defaultExpanded)

    fun setAppearanceCardExpanded(cardKey: String, expanded: Boolean) {
        sessionPrefs.edit().putBoolean(UiPreferences.KEY_APPEARANCE_CARD_EXPANDED_PREFIX + cardKey, expanded).apply()
    }

    fun shouldShowAppLabels(): Boolean = getBooleanPref(UiPreferences.KEY_SHOW_APP_LABELS, true)

    fun setShowAppLabels(show: Boolean) {
        setBooleanPref(UiPreferences.KEY_SHOW_APP_LABELS, show)
    }

    fun getAppGridColumns(): AppColumns =
            prefs.getAppColumns(UiPreferences.KEY_PHONE_APP_GRID_COLUMNS)

    fun setAppGridColumns(columns: AppColumns) {
        prefs.edit().putAppColumns(UiPreferences.KEY_PHONE_APP_GRID_COLUMNS, columns).apply()
    }

    fun getAppIconSizeStep(): Int =
            prefs.getInt(UiPreferences.KEY_APP_ICON_SIZE_STEP, UiPreferences.DEFAULT_APP_ICON_SIZE_STEP)
                    .coerceIn(UiPreferences.MIN_APP_ICON_SIZE_STEP, UiPreferences.MAX_APP_ICON_SIZE_STEP)

    fun setAppIconSizeStep(step: Int) {
        prefs
                .edit()
                .putInt(
                        UiPreferences.KEY_APP_ICON_SIZE_STEP,
                        step.coerceIn(UiPreferences.MIN_APP_ICON_SIZE_STEP, UiPreferences.MAX_APP_ICON_SIZE_STEP),
                )
                .apply()
    }

    fun isQuickAnswerSetupExpanded(): Boolean =
            getBooleanPref(UiPreferences.KEY_QUICK_ANSWER_SETUP_EXPANDED, false)

    fun setQuickAnswerSetupExpanded(expanded: Boolean) {
        setBooleanPref(UiPreferences.KEY_QUICK_ANSWER_SETUP_EXPANDED, expanded)
    }

    fun isDisabledSearchEnginesExpanded(): Boolean =
            getBooleanPref(UiPreferences.KEY_DISABLED_SEARCH_ENGINES_EXPANDED, false)

    fun setDisabledSearchEnginesExpanded(expanded: Boolean) {
        setBooleanPref(UiPreferences.KEY_DISABLED_SEARCH_ENGINES_EXPANDED, expanded)
    }

    fun isHomePinnedSectionExpanded(section: SearchSection): Boolean =
            getBooleanPref(
                    "${UiPreferences.KEY_HOME_PINNED_SECTION_EXPANDED_PREFIX}${section.name}",
                    true,
            )

    fun setHomePinnedSectionExpanded(
            section: SearchSection,
            expanded: Boolean,
    ) {
        setBooleanPref(
                "${UiPreferences.KEY_HOME_PINNED_SECTION_EXPANDED_PREFIX}${section.name}",
                expanded,
        )
    }

    fun isUnifiedPinnedItemsExpanded(): Boolean =
            getBooleanPref(UiPreferences.KEY_UNIFIED_PINNED_ITEMS_EXPANDED, true)

    fun setUnifiedPinnedItemsExpanded(expanded: Boolean) {
        setBooleanPref(UiPreferences.KEY_UNIFIED_PINNED_ITEMS_EXPANDED, expanded)
    }

    fun isAtAGlanceExpanded(): Boolean =
            getBooleanPref(UiPreferences.KEY_AT_A_GLANCE_EXPANDED, true)

    fun setAtAGlanceExpanded(expanded: Boolean) {
        setBooleanPref(UiPreferences.KEY_AT_A_GLANCE_EXPANDED, expanded)
    }

    fun isInstantStartupSurfaceEnabled(): Boolean =
            getBooleanPref(UiPreferences.KEY_INSTANT_STARTUP_SURFACE_ENABLED, true)

    fun setInstantStartupSurfaceEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_INSTANT_STARTUP_SURFACE_ENABLED, enabled)
    }

    fun hasSeenSearchBarWelcome(): Boolean =
            sessionPrefs.getBoolean(UiPreferences.KEY_HAS_SEEN_SEARCH_BAR_WELCOME, false)

    fun setHasSeenSearchBarWelcome(seen: Boolean) {
        sessionPrefs.edit().putBoolean(UiPreferences.KEY_HAS_SEEN_SEARCH_BAR_WELCOME, seen).apply()
    }

    fun shouldForceSearchBarWelcomeOnNextOpen(): Boolean =
            sessionPrefs.getBoolean(
                    UiPreferences.KEY_FORCE_SEARCH_BAR_WELCOME_ON_NEXT_OPEN,
                    false,
            )

    fun setForceSearchBarWelcomeOnNextOpen(force: Boolean) {
        sessionPrefs
                .edit()
                .putBoolean(UiPreferences.KEY_FORCE_SEARCH_BAR_WELCOME_ON_NEXT_OPEN, force)
                .apply()
    }

    fun hasSeenContactActionHint(): Boolean =
            getBooleanPref(UiPreferences.KEY_HAS_SEEN_CONTACT_ACTION_HINT, false)

    fun setHasSeenContactActionHint(seen: Boolean) {
        setBooleanPref(UiPreferences.KEY_HAS_SEEN_CONTACT_ACTION_HINT, seen)
    }

    fun isFuzzySearchEnabled(): Boolean =
            getBooleanPref(BasePreferences.KEY_FUZZY_SEARCH_ENABLED, true)

    fun setFuzzySearchEnabled(enabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_FUZZY_SEARCH_ENABLED, enabled)
    }

    fun getSecondaryRankingSignal(): com.tk.quicksearch.search.models.SecondaryRankingSignal =
        com.tk.quicksearch.search.models.SecondaryRankingSignal.fromStorage(
            prefs.getString(BasePreferences.KEY_SECONDARY_RANKING_SIGNAL, null),
        )

    fun setSecondaryRankingSignal(signal: com.tk.quicksearch.search.models.SecondaryRankingSignal) {
        prefs.edit().putString(BasePreferences.KEY_SECONDARY_RANKING_SIGNAL, signal.name).apply()
    }

    fun hasSeenOverlayAssistantTip(): Boolean =
            sessionPrefs.getBoolean(UiPreferences.KEY_HAS_SEEN_OVERLAY_ASSISTANT_TIP, false)

    fun setHasSeenOverlayAssistantTip(seen: Boolean) {
        sessionPrefs
                .edit()
                .putBoolean(UiPreferences.KEY_HAS_SEEN_OVERLAY_ASSISTANT_TIP, seen)
                .apply()
    }

    fun hasSeenSettingsSearchTip(): Boolean =
            firstLaunchPrefs.getBoolean(UiPreferences.KEY_HAS_SEEN_SETTINGS_SEARCH_TIP, false)

    fun setHasSeenSettingsSearchTip(seen: Boolean) {
        firstLaunchPrefs
                .edit()
                .putBoolean(UiPreferences.KEY_HAS_SEEN_SETTINGS_SEARCH_TIP, seen)
                .apply()
    }

    fun getOpenResultsNeverHintDismissCount(): Int =
            firstLaunchPrefs.getInt(UiPreferences.KEY_OPEN_RESULTS_NEVER_HINT_DISMISS_COUNT, 0)

    fun setOpenResultsNeverHintDismissCount(count: Int) {
        firstLaunchPrefs
                .edit()
                .putInt(UiPreferences.KEY_OPEN_RESULTS_NEVER_HINT_DISMISS_COUNT, count)
                .apply()
    }

    fun hasSeenAppMenuDetailsHint(): Boolean =
            firstLaunchPrefs.getBoolean(UiPreferences.KEY_HAS_SEEN_APP_MENU_DETAILS_HINT, false)

    fun setHasSeenAppMenuDetailsHint(seen: Boolean) {
        firstLaunchPrefs
                .edit()
                .putBoolean(UiPreferences.KEY_HAS_SEEN_APP_MENU_DETAILS_HINT, seen)
                .apply()
    }

    fun getLastSeenVersionName(): String? =
            sessionPrefs.getString(UiPreferences.KEY_LAST_SEEN_VERSION, null)

    fun setLastSeenVersionName(versionName: String?) {
        val normalized = versionName?.trim()
        val editor = sessionPrefs.edit()
        if (normalized.isNullOrEmpty()) {
            editor.remove(UiPreferences.KEY_LAST_SEEN_VERSION)
        } else {
            editor.putString(UiPreferences.KEY_LAST_SEEN_VERSION, normalized)
        }
        editor.apply()
    }

    fun getLastSeenVersionCode(): Long? =
            if (sessionPrefs.contains(UiPreferences.KEY_LAST_SEEN_VERSION_CODE)) {
                sessionPrefs.getLong(UiPreferences.KEY_LAST_SEEN_VERSION_CODE, 0L)
            } else {
                null
            }

    fun setLastSeenVersionCode(versionCode: Long) {
        sessionPrefs.edit().putLong(UiPreferences.KEY_LAST_SEEN_VERSION_CODE, versionCode).apply()
    }

    fun isAccessibilityPermissionDisclaimerPending(): Boolean =
        firstLaunchPrefs.getBoolean(
            UiPreferences.KEY_ACCESSIBILITY_PERMISSION_DISCLAIMER_PENDING,
            false,
        )

    fun setAccessibilityPermissionDisclaimerPending(pending: Boolean) {
        firstLaunchPrefs
            .edit()
            .putBoolean(UiPreferences.KEY_ACCESSIBILITY_PERMISSION_DISCLAIMER_PENDING, pending)
            .apply()
    }

    fun hasSeenAccessibilityPermissionDisclaimer(): Boolean =
        firstLaunchPrefs.getBoolean(
            UiPreferences.KEY_HAS_SEEN_ACCESSIBILITY_PERMISSION_DISCLAIMER,
            false,
        )

    fun setHasSeenAccessibilityPermissionDisclaimer(seen: Boolean) {
        firstLaunchPrefs
            .edit()
            .putBoolean(UiPreferences.KEY_HAS_SEEN_ACCESSIBILITY_PERMISSION_DISCLAIMER, seen)
            .apply()
    }

    /** Whether the first anniversary popup has been shown; it shows once per user. */
    fun hasSeenAnniversaryCelebration(): Boolean =
        firstLaunchPrefs.getBoolean(UiPreferences.KEY_HAS_SEEN_ANNIVERSARY_CELEBRATION, false)

    fun setHasSeenAnniversaryCelebration() {
        firstLaunchPrefs
            .edit()
            .putBoolean(UiPreferences.KEY_HAS_SEEN_ANNIVERSARY_CELEBRATION, true)
            .apply()
    }

    /** How many times the first anniversary popup has been opened, tapped through or not. */
    fun getAnniversaryCelebrationShowCount(): Int =
        firstLaunchPrefs.getInt(UiPreferences.KEY_ANNIVERSARY_CELEBRATION_SHOW_COUNT, 0)

    /**
     * Counts one more opening of the anniversary popup. Written with commit, not apply, so the
     * count is on disk before the popup draws: a crash while drawing it must still count.
     */
    fun incrementAnniversaryCelebrationShowCount() {
        firstLaunchPrefs
            .edit()
            .putInt(
                UiPreferences.KEY_ANNIVERSARY_CELEBRATION_SHOW_COUNT,
                getAnniversaryCelebrationShowCount() + 1,
            ).commit()
    }

    // ============================================================================
    // App Suggestions Preferences
    // ============================================================================

    fun areAppSuggestionsEnabled(): Boolean =
            getBooleanPref(UiPreferences.KEY_APP_SUGGESTIONS_ENABLED, true)

    fun setAppSuggestionsEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_APP_SUGGESTIONS_ENABLED, enabled)
    }

    fun shouldShowAllAppsButton(): Boolean =
            getBooleanPref(UiPreferences.KEY_SHOW_ALL_APPS_BUTTON, false)

    fun setShowAllAppsButton(enabled: Boolean) {
        commitBooleanPref(UiPreferences.KEY_SHOW_ALL_APPS_BUTTON, enabled)
    }

    fun shouldIncludeNonLaunchableAppsInSearch(): Boolean =
            getBooleanPref(UiPreferences.KEY_INCLUDE_NON_LAUNCHABLE_APPS_IN_SEARCH, false)

    fun setIncludeNonLaunchableAppsInSearch(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_INCLUDE_NON_LAUNCHABLE_APPS_IN_SEARCH, enabled)
    }

    fun shouldIncludeArchivedAppsInSearch(): Boolean =
            getBooleanPref(UiPreferences.KEY_INCLUDE_ARCHIVED_APPS_IN_SEARCH, true)

    fun setIncludeArchivedAppsInSearch(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_INCLUDE_ARCHIVED_APPS_IN_SEARCH, enabled)
    }

    fun shouldShowInRecents(): Boolean =
            getBooleanPref(UiPreferences.KEY_SHOW_IN_RECENTS, false)

    fun setShowInRecents(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_SHOW_IN_RECENTS, enabled)
    }

    fun areNotificationDotsEnabled(): Boolean =
            getBooleanPref(UiPreferences.KEY_NOTIFICATION_DOTS_ENABLED, false)

    fun setNotificationDotsEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_NOTIFICATION_DOTS_ENABLED, enabled)
    }

    fun areNotificationCountsEnabled(): Boolean =
            getBooleanPref(UiPreferences.KEY_NOTIFICATION_COUNTS_ENABLED, false)

    fun setNotificationCountsEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_NOTIFICATION_COUNTS_ENABLED, enabled)
    }

    // ============================================================================
    // Web Search Suggestions Preferences
    // ============================================================================

    // On Google Play, suggestions stay off until the user turns them on, so the old default-on setting is ignored.
    // Other builds are on by default and keep the regular setting. Backups carry the choice between both.
    fun areWebSuggestionsEnabled(): Boolean =
        if (BuildConfig.WEB_SUGGESTIONS_ON_BY_DEFAULT) {
            getBooleanPref(UiPreferences.KEY_WEB_SUGGESTIONS_ENABLED, true)
        } else {
            firstLaunchPrefs.getBoolean(UiPreferences.KEY_WEB_SUGGESTIONS_OPT_IN, false)
        }

    fun setWebSuggestionsEnabled(enabled: Boolean) {
        if (BuildConfig.WEB_SUGGESTIONS_ON_BY_DEFAULT) {
            setBooleanPref(UiPreferences.KEY_WEB_SUGGESTIONS_ENABLED, enabled)
        } else {
            firstLaunchPrefs.edit().putBoolean(UiPreferences.KEY_WEB_SUGGESTIONS_OPT_IN, enabled).apply()
        }
    }

    /** The choice a backup should carry, or null when the user never made one and the build's default applies. */
    fun getWebSuggestionsChoice(): Boolean? {
        val (store, key) =
            if (BuildConfig.WEB_SUGGESTIONS_ON_BY_DEFAULT) {
                prefs to UiPreferences.KEY_WEB_SUGGESTIONS_ENABLED
            } else {
                firstLaunchPrefs to UiPreferences.KEY_WEB_SUGGESTIONS_OPT_IN
            }
        return if (store.contains(key)) store.getBoolean(key, false) else null
    }

    /** Get the maximum number of web suggestions to show. Default is 3. */
    fun getWebSuggestionsCount(): Int = prefs.getInt(UiPreferences.KEY_WEB_SUGGESTIONS_COUNT, 3)

    /** Set the maximum number of web suggestions to show. */
    fun setWebSuggestionsCount(count: Int) {
        prefs.edit().putInt(UiPreferences.KEY_WEB_SUGGESTIONS_COUNT, count).apply()
    }

    fun getRecentQueriesDisplayCount(): Int =
        prefs.getInt(
            UiPreferences.KEY_RECENT_QUERIES_DISPLAY_COUNT,
            UiPreferences.DEFAULT_RECENT_QUERIES_DISPLAY_COUNT,
        ).takeIf { it in UiPreferences.RECENT_QUERIES_DISPLAY_COUNT_OPTIONS }
            ?: UiPreferences.DEFAULT_RECENT_QUERIES_DISPLAY_COUNT

    fun setRecentQueriesDisplayCount(count: Int) {
        val normalized =
            count.takeIf { it in UiPreferences.RECENT_QUERIES_DISPLAY_COUNT_OPTIONS }
                ?: UiPreferences.DEFAULT_RECENT_QUERIES_DISPLAY_COUNT
        prefs.edit().putInt(UiPreferences.KEY_RECENT_QUERIES_DISPLAY_COUNT, normalized).apply()
    }

    fun getAppResultRowCount(): Int =
        prefs.getInt(
            UiPreferences.KEY_APP_RESULT_ROW_COUNT,
            UiPreferences.DEFAULT_APP_RESULT_ROW_COUNT,
        ).takeIf { it in UiPreferences.APP_RESULT_ROW_COUNT_OPTIONS }
            ?: UiPreferences.DEFAULT_APP_RESULT_ROW_COUNT

    fun setAppResultRowCount(rowCount: Int) {
        val normalized =
            rowCount.takeIf { it in UiPreferences.APP_RESULT_ROW_COUNT_OPTIONS }
                ?: UiPreferences.DEFAULT_APP_RESULT_ROW_COUNT
        prefs.edit().putInt(UiPreferences.KEY_APP_RESULT_ROW_COUNT, normalized).apply()
    }

    // ============================================================================
    // Calculator Preferences
    // ============================================================================
}
