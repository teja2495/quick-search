package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.search.nudge.AppUsage
import com.tk.quicksearch.search.nudge.Nudge
import com.tk.quicksearch.search.nudge.NudgePolicy
import com.tk.quicksearch.search.core.AccentColorMode
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchSectionRegistry
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import java.time.LocalDate

/** Apps per row, icon size, font size and light-mode wallpaper transparency in use before compact layout was turned on. */
data class CompactLayoutPriorUi(
    val appGridColumns: AppColumns,
    val appIconSizeStep: Int,
    val fontScaleMultiplier: Float,
    val lightWallpaperBackgroundAlpha: Float,
)

/** Preferences for UI-related settings such as layout, messaging app, banners, etc. */
class UiPreferences(context: Context) : UiPreferencesFeatures(context) {
    /** Whether the All Apps drawer lists the Private Space section. */
    internal fun isAllAppsPrivateSpaceShown(): Boolean = getBooleanPref(KEY_ALL_APPS_SHOW_PRIVATE_SPACE, true)

    internal fun setAllAppsPrivateSpaceShown(shown: Boolean) = setBooleanPref(KEY_ALL_APPS_SHOW_PRIVATE_SPACE, shown)

    /** Apps per row in the All Apps drawer; the app grid and results have their own setting. */
    fun getAllAppsColumns(): AppColumns =
            prefs.getAppColumns(KEY_ALL_APPS_COLUMNS)

    fun setAllAppsColumns(columns: AppColumns) {
        prefs.edit().putAppColumns(KEY_ALL_APPS_COLUMNS, columns).apply()
    }

    fun isCurrencyConverterEnabled(): Boolean =
            getBooleanPref(UiPreferences.KEY_CURRENCY_CONVERTER_ENABLED, true)

    fun setCurrencyConverterEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_CURRENCY_CONVERTER_ENABLED, enabled)
    }

    fun isWorldClockEnabled(): Boolean =
            getBooleanPref(UiPreferences.KEY_WORD_CLOCK_ENABLED, true)

    fun setWorldClockEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_WORD_CLOCK_ENABLED, enabled)
    }

    fun isDictionaryEnabled(): Boolean = getBooleanPref(UiPreferences.KEY_DICTIONARY_ENABLED, true)

    fun setDictionaryEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_DICTIONARY_ENABLED, enabled)
    }

    fun getCurrencyConverterModel(): String =
        prefs.getString(UiPreferences.KEY_CURRENCY_CONVERTER_MODEL, "").orEmpty()

    fun setCurrencyConverterModel(modelId: String) {
        val normalized = modelId.trim()
        if (normalized.isEmpty()) return
        prefs.edit()
            .putString(UiPreferences.KEY_CURRENCY_CONVERTER_MODEL, normalized)
            .apply()
    }

    fun clearCurrencyConverterModel() {
        prefs.edit().remove(UiPreferences.KEY_CURRENCY_CONVERTER_MODEL).apply()
    }

    fun getCurrencyConverterProviderId(): QuickAnswerLlmProviderId =
        QuickAnswerLlmProviderId.fromStorageValue(
            prefs.getString(UiPreferences.KEY_CURRENCY_CONVERTER_PROVIDER_ID, null),
        )

    fun setCurrencyConverterProviderId(providerId: QuickAnswerLlmProviderId) {
        prefs.edit()
            .putString(UiPreferences.KEY_CURRENCY_CONVERTER_PROVIDER_ID, providerId.storageValue)
            .apply()
    }

    fun isCurrencyConverterGroundingEnabled(): Boolean =
        getBooleanPref(UiPreferences.KEY_CURRENCY_CONVERTER_GROUNDING_ENABLED, true)

    fun setCurrencyConverterGroundingEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_CURRENCY_CONVERTER_GROUNDING_ENABLED, enabled)
    }

    fun isCurrencyConverterThinkingEnabled(): Boolean =
        getBooleanPref(UiPreferences.KEY_CURRENCY_CONVERTER_THINKING_ENABLED, false)

    fun setCurrencyConverterThinkingEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_CURRENCY_CONVERTER_THINKING_ENABLED, enabled)
    }

    fun getCurrencyConverterAdvancedPayload(): Pair<Boolean, String> =
        getAdvancedPayload(UiPreferences.KEY_CURRENCY_CONVERTER_ADVANCED_PAYLOAD, UiPreferences.KEY_CURRENCY_CONVERTER_ADVANCED_PAYLOAD_ENABLED)

    fun setCurrencyConverterAdvancedPayload(payload: String?, enabled: Boolean) =
        setAdvancedPayload(UiPreferences.KEY_CURRENCY_CONVERTER_ADVANCED_PAYLOAD, UiPreferences.KEY_CURRENCY_CONVERTER_ADVANCED_PAYLOAD_ENABLED, payload, enabled)

    fun getWorldClockModel(): String =
        if (prefs.contains(UiPreferences.KEY_WORD_CLOCK_MODEL)) {
            prefs.getString(UiPreferences.KEY_WORD_CLOCK_MODEL, "").orEmpty()
        } else {
            getCurrencyConverterModel()
        }

    fun hasWorldClockModelPreference(): Boolean =
        prefs.contains(UiPreferences.KEY_WORD_CLOCK_MODEL)

    fun setWorldClockModel(modelId: String) {
        val normalized = modelId.trim()
        if (normalized.isEmpty()) return
        prefs.edit().putString(UiPreferences.KEY_WORD_CLOCK_MODEL, normalized).apply()
    }

    fun clearWorldClockModel() {
        prefs.edit().putString(UiPreferences.KEY_WORD_CLOCK_MODEL, "").apply()
    }

    fun getWorldClockProviderId(): QuickAnswerLlmProviderId =
        QuickAnswerLlmProviderId.fromStorageValue(
            prefs.getString(UiPreferences.KEY_WORD_CLOCK_PROVIDER_ID, null),
        )

    fun getWorldClockProviderIdOverride(): QuickAnswerLlmProviderId? =
        prefs.getString(UiPreferences.KEY_WORD_CLOCK_PROVIDER_ID, null)?.let(
            QuickAnswerLlmProviderId::fromStorageValue,
        )

    fun setWorldClockProviderId(providerId: QuickAnswerLlmProviderId) {
        prefs.edit().putString(UiPreferences.KEY_WORD_CLOCK_PROVIDER_ID, providerId.storageValue).apply()
    }

    fun isWorldClockGroundingEnabled(): Boolean =
        getBooleanPref(UiPreferences.KEY_WORD_CLOCK_GROUNDING_ENABLED, false)

    fun setWorldClockGroundingEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_WORD_CLOCK_GROUNDING_ENABLED, enabled)
    }

    fun isWorldClockThinkingEnabled(): Boolean =
        getBooleanPref(UiPreferences.KEY_WORD_CLOCK_THINKING_ENABLED, false)

    fun getWorldClockThinkingOverride(): Boolean? =
        if (prefs.contains(UiPreferences.KEY_WORD_CLOCK_THINKING_ENABLED)) {
            isWorldClockThinkingEnabled()
        } else {
            null
        }

    fun setWorldClockThinkingEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_WORD_CLOCK_THINKING_ENABLED, enabled)
    }

    fun getWorldClockAdvancedPayload(): Pair<Boolean, String> =
        getAdvancedPayload(UiPreferences.KEY_WORD_CLOCK_ADVANCED_PAYLOAD, UiPreferences.KEY_WORD_CLOCK_ADVANCED_PAYLOAD_ENABLED)

    fun setWorldClockAdvancedPayload(payload: String?, enabled: Boolean) =
        setAdvancedPayload(UiPreferences.KEY_WORD_CLOCK_ADVANCED_PAYLOAD, UiPreferences.KEY_WORD_CLOCK_ADVANCED_PAYLOAD_ENABLED, payload, enabled)

    fun getDictionaryModel(): String =
        if (prefs.contains(UiPreferences.KEY_DICTIONARY_MODEL)) {
            prefs.getString(UiPreferences.KEY_DICTIONARY_MODEL, "").orEmpty()
        } else {
            getCurrencyConverterModel()
        }

    fun hasDictionaryModelPreference(): Boolean =
        prefs.contains(UiPreferences.KEY_DICTIONARY_MODEL)

    fun setDictionaryModel(modelId: String) {
        val normalized = modelId.trim()
        if (normalized.isEmpty()) return
        prefs.edit().putString(UiPreferences.KEY_DICTIONARY_MODEL, normalized).apply()
    }

    fun clearDictionaryModel() {
        prefs.edit().putString(UiPreferences.KEY_DICTIONARY_MODEL, "").apply()
    }

    fun getDictionaryProviderId(): QuickAnswerLlmProviderId =
        QuickAnswerLlmProviderId.fromStorageValue(
            prefs.getString(UiPreferences.KEY_DICTIONARY_PROVIDER_ID, null),
        )

    fun getDictionaryProviderIdOverride(): QuickAnswerLlmProviderId? =
        prefs.getString(UiPreferences.KEY_DICTIONARY_PROVIDER_ID, null)?.let(
            QuickAnswerLlmProviderId::fromStorageValue,
        )

    fun setDictionaryProviderId(providerId: QuickAnswerLlmProviderId) {
        prefs.edit().putString(UiPreferences.KEY_DICTIONARY_PROVIDER_ID, providerId.storageValue).apply()
    }

    fun isDictionaryGroundingEnabled(): Boolean =
        getBooleanPref(UiPreferences.KEY_DICTIONARY_GROUNDING_ENABLED, false)

    fun setDictionaryGroundingEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_DICTIONARY_GROUNDING_ENABLED, enabled)
    }

    fun getDictionaryAdvancedPayload(): Pair<Boolean, String> =
        getAdvancedPayload(UiPreferences.KEY_DICTIONARY_ADVANCED_PAYLOAD, UiPreferences.KEY_DICTIONARY_ADVANCED_PAYLOAD_ENABLED)

    fun setDictionaryAdvancedPayload(payload: String?, enabled: Boolean) =
        setAdvancedPayload(UiPreferences.KEY_DICTIONARY_ADVANCED_PAYLOAD, UiPreferences.KEY_DICTIONARY_ADVANCED_PAYLOAD_ENABLED, payload, enabled)

    private fun getAdvancedPayload(payloadKey: String, enabledKey: String): Pair<Boolean, String> =
        getBooleanPref(enabledKey, false) to prefs.getString(payloadKey, "").orEmpty()

    private fun setAdvancedPayload(payloadKey: String, enabledKey: String, payload: String?, enabled: Boolean) {
        val normalized = payload?.trim().orEmpty()
        prefs.edit().putString(payloadKey, normalized).putBoolean(enabledKey, enabled && normalized.isNotEmpty()).apply()
    }

    fun isDictionaryThinkingEnabled(): Boolean =
        getBooleanPref(UiPreferences.KEY_DICTIONARY_THINKING_ENABLED, false)

    fun getDictionaryThinkingOverride(): Boolean? =
        if (prefs.contains(UiPreferences.KEY_DICTIONARY_THINKING_ENABLED)) {
            isDictionaryThinkingEnabled()
        } else {
            null
        }

    fun setDictionaryThinkingEnabled(enabled: Boolean) {
        setBooleanPref(UiPreferences.KEY_DICTIONARY_THINKING_ENABLED, enabled)
    }

    // ============================================================================
    // Section Preferences
    // ============================================================================

    fun getDisabledSections(): Set<String> {
        if (!prefs.contains(UiPreferences.KEY_DISABLED_SECTIONS)) {
            return emptySet()
        }
        return getStringSet(UiPreferences.KEY_DISABLED_SECTIONS)
    }

    fun setDisabledSections(disabled: Set<String>) {
        prefs.edit().putStringSet(UiPreferences.KEY_DISABLED_SECTIONS, disabled).apply()
    }

    // ============================================================================
    // App Usage Preferences
    // ============================================================================

    fun getFirstAppOpenTime(): Long = timingPrefs.getLong(UiPreferences.KEY_FIRST_APP_OPEN_TIME, 0L)

    fun recordFirstAppOpenTime() {
        if (getFirstAppOpenTime() != 0L) return

        timingPrefs
            .edit()
            .putLong(UiPreferences.KEY_FIRST_APP_OPEN_TIME, System.currentTimeMillis())
            .apply()
    }

    fun getAppOpenCount(): Int = timingPrefs.getInt(UiPreferences.KEY_APP_OPEN_COUNT, 0)

    fun incrementAppOpenCount() {
        timingPrefs
            .edit()
            .putInt(UiPreferences.KEY_APP_OPEN_COUNT, getAppOpenCount() + 1)
            .apply()
    }

    /**
     * Whether Google's in-app review sheet may be asked for. It handles the first
     * [MAX_IN_APP_REVIEWS] asks. Google never reports whether the sheet appeared or the user rated,
     * so each request counts, and the Rate nudge takes over afterwards. Both need the same amount of
     * use, and both keep their distance from other invitations.
     */
    internal fun shouldRequestInAppReview(usage: AppUsage): Boolean {
        val now = System.currentTimeMillis()
        return !hasUsedAllInAppReviews() &&
            // They already went to rate the app themselves.
            !isNudgeCompleted(Nudge.RATE_APP) &&
            NudgePolicy.hasUsedAppEnough(Nudge.RATE_APP, usage, now) &&
            hasInAppReviewGapPassed() &&
            NudgePolicy.hasPassed(
                since = NudgePolicy.lastInvitationAnsweredAt(::getNudgeLastAnsweredAt),
                days = NudgePolicy.INVITATION_GAP_DAYS,
                now = now,
            )
    }

    fun recordInAppReviewRequested() {
        timingPrefs
            .edit()
            .putInt(UiPreferences.KEY_IN_APP_REVIEW_REQUEST_COUNT, getInAppReviewRequestCount() + 1)
            .putLong(UiPreferences.KEY_IN_APP_REVIEW_LAST_REQUESTED_AT, System.currentTimeMillis())
            .apply()
    }

    /** Whether the review sheet has had its asks, and long enough ago for the Rate nudge to follow. */
    fun isRateNudgeDue(): Boolean =
        hasUsedAllInAppReviews() && hasInAppReviewGapPassed()

    private fun hasUsedAllInAppReviews(): Boolean = getInAppReviewRequestCount() >= MAX_IN_APP_REVIEWS

    private fun hasInAppReviewGapPassed(): Boolean =
        NudgePolicy.hasPassed(
            since = getInAppReviewLastRequestedAt(),
            days = IN_APP_REVIEW_GAP_DAYS,
            now = System.currentTimeMillis(),
        )

    fun getInAppReviewLastRequestedAt(): Long =
        timingPrefs.getLong(UiPreferences.KEY_IN_APP_REVIEW_LAST_REQUESTED_AT, 0L)

    /** Users asked before requests were counted have a request time but no count: that is one ask. */
    private fun getInAppReviewRequestCount(): Int =
        timingPrefs.getInt(
            UiPreferences.KEY_IN_APP_REVIEW_REQUEST_COUNT,
            if (getInAppReviewLastRequestedAt() == 0L) 0 else 1,
        )

    // ============================================================================
    // Nudge Preferences
    // ============================================================================

    fun getNudgeLastAnsweredAt(nudge: Nudge): Long = timingPrefs.getLong(nudge.lastAnsweredKey, 0L)

    fun recordNudgeAnswered(nudge: Nudge) {
        timingPrefs.edit().putLong(nudge.lastAnsweredKey, System.currentTimeMillis()).apply()
    }

    fun isNudgeCompleted(nudge: Nudge): Boolean = timingPrefs.getBoolean(completedKey(nudge), false)

    fun recordNudgeCompleted(nudge: Nudge) {
        timingPrefs.edit().putBoolean(completedKey(nudge), true).apply()
    }

    /** Counts the dismissal, and completes the nudge once it reaches [Nudge.maxDismissals]. */
    fun recordNudgeDismissed(nudge: Nudge) {
        timingPrefs.edit().remove(daysShownKey(nudge)).remove(lastShownDayKey(nudge)).apply()
        val maxDismissals = nudge.maxDismissals ?: return
        val key = "${nudge.lastAnsweredKey}_dismissals"
        val dismissals = timingPrefs.getInt(key, 0) + 1
        timingPrefs.edit().putInt(key, dismissals).apply()
        if (dismissals >= maxDismissals) recordNudgeCompleted(nudge)
    }

    /** Counts the days a nudge with [Nudge.maxDaysShown] has been on Home. */
    fun recordNudgeShown(nudge: Nudge) {
        if (nudge.maxDaysShown == null) return
        val today = LocalDate.now().toEpochDay()
        if (timingPrefs.getLong(lastShownDayKey(nudge), 0L) == today) return
        timingPrefs
            .edit()
            .putInt(daysShownKey(nudge), timingPrefs.getInt(daysShownKey(nudge), 0) + 1)
            .putLong(lastShownDayKey(nudge), today)
            .apply()
    }

    /** Records a dismissal for each nudge the user has left unanswered for all its days. */
    fun dismissIgnoredNudges() {
        val today = LocalDate.now().toEpochDay()
        Nudge.entries
            .filter { nudge ->
                NudgePolicy.isIgnored(
                    nudge = nudge,
                    daysShown = timingPrefs.getInt(daysShownKey(nudge), 0),
                    lastShownDay = timingPrefs.getLong(lastShownDayKey(nudge), 0L),
                    today = today,
                )
            }.forEach { nudge ->
                recordNudgeDismissed(nudge)
                recordNudgeAnswered(nudge)
            }
    }

    private fun daysShownKey(nudge: Nudge): String = "${nudge.lastAnsweredKey}_days_shown"

    private fun lastShownDayKey(nudge: Nudge): String = "${nudge.lastAnsweredKey}_last_shown_day"

    private fun completedKey(nudge: Nudge): String = "${nudge.lastAnsweredKey}_completed"

    // ============================================================================
    // Quick Answer Web Search Fallback Tip Preferences
    // ============================================================================

    fun shouldShowWebSearchFallbackTip(): Boolean {
        val lastShownAt =
            timingPrefs.getLong(UiPreferences.KEY_WEB_SEARCH_FALLBACK_TIP_LAST_SHOWN_AT, 0L)
        return lastShownAt == 0L ||
            System.currentTimeMillis() - lastShownAt >= DAY_IN_MILLIS
    }

    fun recordWebSearchFallbackTipShown() {
        timingPrefs
            .edit()
            .putLong(
                UiPreferences.KEY_WEB_SEARCH_FALLBACK_TIP_LAST_SHOWN_AT,
                System.currentTimeMillis(),
            ).apply()
    }

    companion object {
        // UI preferences keys
        const val KEY_ONE_HANDED_MODE = "one_handed_mode"
        const val KEY_BOTTOM_SEARCH_BAR_ENABLED = "bottom_search_bar_enabled"
        const val KEY_UNIFIED_PINNED_ITEMS_ENABLED = "unified_pinned_items_enabled"
        const val KEY_SEARCH_HINTS_ENABLED = "search_hints_enabled"
        const val KEY_CARD_LAYOUT_ENABLED = "card_layout_enabled_v2"
        const val KEY_COMPACT_PRIOR_APP_GRID_COLUMNS = "compact_prior_app_grid_columns"
        const val KEY_COMPACT_PRIOR_APP_ICON_SIZE_STEP = "compact_prior_app_icon_size_step"
        const val KEY_COMPACT_PRIOR_FONT_SCALE_MULTIPLIER = "compact_prior_font_scale_multiplier"
        const val KEY_COMPACT_PRIOR_LIGHT_WALLPAPER_ALPHA = "compact_prior_light_wallpaper_alpha"
        const val KEY_SETTINGS_ICON_ENABLED = "settings_icon_enabled"
        const val KEY_OPEN_KEYBOARD_ON_LAUNCH = "open_keyboard_on_launch"
        const val KEY_RESERVED_KEYBOARD_HEIGHT_PORTRAIT = "reserved_keyboard_height_portrait"
        const val KEY_RESERVED_KEYBOARD_HEIGHT_LANDSCAPE = "reserved_keyboard_height_landscape"
        const val KEY_WAS_DEFAULT_LAUNCHER = "was_default_launcher"
        const val KEY_DEFAULT_LAUNCHER_PREVIOUS_BOTTOM_SEARCH_BAR_ENABLED =
                "default_launcher_previous_bottom_search_bar_enabled"
        const val KEY_DEFAULT_LAUNCHER_PREVIOUS_OPEN_KEYBOARD_ON_LAUNCH =
                "default_launcher_previous_open_keyboard_on_launch"
        const val KEY_DEFAULT_LAUNCHER_PREVIOUS_ENABLED_APP_SUGGESTION_TABS =
            "default_launcher_previous_enabled_app_suggestion_tabs"
        const val KEY_DEFAULT_LAUNCHER_AUTO_ENABLED_APP_SUGGESTION_TABS =
            "default_launcher_auto_enabled_app_suggestion_tabs"
        const val KEY_TOP_RESULT_INDICATOR_ENABLED = "top_result_indicator_enabled"
        const val KEY_OPEN_TOP_RESULT_USING_KEYBOARD_ENABLED = "open_top_result_using_keyboard_enabled"
        const val KEY_TOP_RESULT_INDICATOR_MANUALLY_DISABLED = "top_result_indicator_manually_disabled"
        const val KEY_TOP_MATCHES_ENABLED = "top_matches_enabled"
        const val KEY_TOP_MATCHES_LIMIT = "top_matches_limit"
        const val KEY_AUTO_OPEN_TOP_RESULT_DELAY_MS = "auto_open_top_result_delay_ms"
        const val KEY_TOP_MATCHES_SECTION_ORDER = "top_matches_section_order"
        const val KEY_DISABLED_TOP_MATCHES_SECTIONS = "disabled_top_matches_sections"
        const val KEY_HOME_PINNED_SECTION_ORDER = "home_pinned_section_order"
        const val KEY_PINNED_APP_SHORTCUTS_IN_APP_GRID = "pinned_app_shortcuts_in_app_grid"
        const val KEY_SHOW_STATUS_BAR = "show_status_bar"
        const val KEY_PINNED_APP_GRID_ORDER = "pinned_app_grid_order"
        const val KEY_CLEAR_QUERY_ON_LAUNCH = "clear_query_on_launch"
        const val KEY_AUTO_CLOSE_OVERLAY = "auto_close_overlay"
        const val KEY_OVERLAY_MODE_ENABLED = "overlay_mode_enabled"
        const val KEY_PRIMARY_CONTACT_BUTTON = "primary_contact_button"
        const val KEY_SECONDARY_CONTACT_BUTTON = "secondary_contact_button"
        const val KEY_FIRST_LAUNCH = "first_launch"
        const val KEY_INSTALL_TIME = "install_time"
        const val KEY_WALLPAPER_BACKGROUND_ALPHA = "wallpaper_background_alpha"
        const val KEY_WALLPAPER_BLUR_RADIUS = "wallpaper_blur_radius"
        const val KEY_WALLPAPER_BACKGROUND_ALPHA_LIGHT = "wallpaper_background_alpha_light"
        const val KEY_WALLPAPER_BLUR_RADIUS_LIGHT = "wallpaper_blur_radius_light"
        const val KEY_APP_THEME = "app_theme"
        const val KEY_APP_THEME_MODE = "app_theme_mode"
        const val KEY_OVERLAY_THEME_INTENSITY = "overlay_theme_intensity"
        const val KEY_OVERLAY_TRANSPARENCY = "overlay_transparency"
        const val KEY_FONT_SCALE_MULTIPLIER = "font_scale_multiplier"
        const val KEY_USE_SYSTEM_FONT = "use_system_font"
        const val KEY_HOME_TEXT_COLOR_OVERRIDE = "home_text_color_override"
        const val KEY_SEARCH_BAR_BORDER_WIDTH_DP = "search_bar_border_width_dp"
        const val KEY_SEARCH_BAR_BORDER_COLOR_ARGB = "search_bar_border_color_argb"
        const val KEY_SEARCH_BAR_BACKGROUND_COLOR_ARGB = "search_bar_background_color_argb"
        const val KEY_SEARCH_BAR_BACKGROUND_TRANSPARENCY = "search_bar_background_transparency"
        const val KEY_SEARCH_BAR_CORNER_RADIUS_DP = "search_bar_corner_radius_dp"
        const val KEY_SEARCH_BAR_SHOW_MIC_ICON = "search_bar_show_mic_icon"
        const val KEY_RESULT_CARD_CORNER_RADIUS_DP = "result_card_corner_radius_dp"
        const val KEY_RESULT_CARD_TRANSPARENCY = "result_card_transparency"
        const val KEY_RESULT_CARD_BLUR_ENABLED = "result_card_blur_enabled"
        const val KEY_RESULT_CARD_BORDER_WIDTH_DP = "result_card_border_width_dp"
        const val KEY_RESULT_CARD_BORDER_COLOR_ARGB = "result_card_border_color_argb"
        const val KEY_BACKGROUND_SOURCE = "background_source"
        const val KEY_CUSTOM_IMAGE_URI = "custom_image_uri"
        const val KEY_SELECTED_ICON_PACK = "selected_icon_pack"
        const val KEY_ICON_PACK_UNSUPPORTED_ICON_MASK_ENABLED =
                "icon_pack_unsupported_icon_mask_enabled"
        const val KEY_APP_ICON_SHAPE = "app_icon_shape"
        const val KEY_APP_ICON_CORNER_PERCENT = "app_icon_corner_percent"
        const val MIN_APP_ICON_CORNER_PERCENT = 0
        const val MAX_APP_ICON_CORNER_PERCENT = 50
        const val APP_ICON_CORNER_PERCENT_STEP = 5
        // 50% of the icon size rounds every corner into a full circle.
        const val DEFAULT_APP_ICON_CORNER_PERCENT = MAX_APP_ICON_CORNER_PERCENT

        fun normalizeAppIconCornerPercent(percent: Int): Int {
            val clamped = percent.coerceIn(MIN_APP_ICON_CORNER_PERCENT, MAX_APP_ICON_CORNER_PERCENT)
            return Math.round(clamped / APP_ICON_CORNER_PERCENT_STEP.toFloat()) * APP_ICON_CORNER_PERCENT_STEP
        }
        const val KEY_LAUNCHER_APP_ICON = "launcher_app_icon"
        const val KEY_THEMED_ICONS_ENABLED = "themed_icons_enabled"
        const val KEY_DEVICE_THEME_ENABLED = "device_theme_enabled"
        const val KEY_AMOLED_THEME_ENABLED = "amoled_theme_enabled"
        const val KEY_SEARCH_CHROME_BLUR_ENABLED = "search_chrome_blur_enabled"
        const val KEY_WALLPAPER_ACCENT_ENABLED = "wallpaper_accent_enabled"
        const val KEY_ACCENT_COLOR_MODE = "accent_color_mode"
        const val KEY_CUSTOM_ACCENT_COLOR_ARGB = "custom_accent_color_argb"
        const val DEFAULT_CUSTOM_ACCENT_COLOR_ARGB = -10011996 // #6750A4

        fun resolveAccentColorMode(
                savedModeName: String?,
                wallpaperAccentEnabled: Boolean,
        ): AccentColorMode {
            savedModeName
                    ?.let { runCatching { AccentColorMode.valueOf(it) }.getOrNull() }
                    ?.let { return it }
            return if (wallpaperAccentEnabled) {
                AccentColorMode.FROM_WALLPAPER
            } else {
                AccentColorMode.NONE
            }
        }
        const val KEY_SHOW_APP_LABELS = "show_app_labels"
        const val KEY_APPEARANCE_CARD_EXPANDED_PREFIX = "appearance_card_expanded_"
        const val KEY_PHONE_APP_GRID_COLUMNS = "phone_app_grid_columns"
        const val KEY_ALL_APPS_COLUMNS = "all_apps_columns"
        const val KEY_APP_ICON_SIZE_STEP = "app_icon_size_step"
        private const val KEY_ALL_APPS_SHOW_PRIVATE_SPACE = "all_apps_show_private_space"
        const val MIN_APP_ICON_SIZE_STEP = 0
        const val MAX_APP_ICON_SIZE_STEP = 10
        // Keep the existing default icon rendering while expressing it as 80%.
        const val DEFAULT_APP_ICON_SIZE_STEP = 6

        /** Grid columns ([AppColumnsRange.NARROW]), icon size step (65%) and font size (Small) applied when the compact layout is turned on. */
        const val COMPACT_LAYOUT_PHONE_APP_GRID_COLUMNS = 5
        const val COMPACT_LAYOUT_APP_ICON_SIZE_STEP = 3
        const val COMPACT_LAYOUT_FONT_SCALE_MULTIPLIER = 0.95f
        /** Light-mode wallpaper transparency applied with compact layout, which has no cards to darken. */
        const val COMPACT_LAYOUT_LIGHT_WALLPAPER_BACKGROUND_ALPHA = 0f
        private const val APP_ICON_SIZE_PERCENT_DELTA = 5
        private const val MIN_APP_ICON_SIZE_PERCENT = 50
        private const val DEFAULT_APP_ICON_SIZE_PERCENT = 80
        const val DEFAULT_TOP_MATCHES_LIMIT = 3
        val TOP_MATCHES_LIMIT_OPTIONS = listOf(1, 3, 5, 7, 10, 15, 20)

        /** How long typing must pause before Automatically Open Top Result acts. */
        const val DEFAULT_AUTO_OPEN_TOP_RESULT_DELAY_MS = 1_000
        const val MIN_AUTO_OPEN_TOP_RESULT_DELAY_MS = 500
        const val MAX_AUTO_OPEN_TOP_RESULT_DELAY_MS = 3_000
        const val AUTO_OPEN_TOP_RESULT_DELAY_STEP_MS = 250

        /** The nearest delay the slider offers. */
        fun normalizeAutoOpenTopResultDelayMs(delayMs: Int): Int {
            val step = AUTO_OPEN_TOP_RESULT_DELAY_STEP_MS
            return ((delayMs.coerceIn(MIN_AUTO_OPEN_TOP_RESULT_DELAY_MS, MAX_AUTO_OPEN_TOP_RESULT_DELAY_MS) + step / 2) / step) * step
        }

        val DEFAULT_TOP_MATCHES_SECTION_ORDER: List<SearchSection>
            get() = SearchSectionRegistry.orderedSections
        const val TOP_MATCHES_SECTION_ORDER_SEPARATOR = ","

        /** Sections that render as separate pinned blocks on home when unified pinned items is off. */
        val DEFAULT_HOME_PINNED_SECTION_ORDER: List<SearchSection>
            get() =
                SearchSectionRegistry.orderedSections.filter { section ->
                    section != SearchSection.APPS && section != SearchSection.APP_SETTINGS
                }
        const val KEY_LAST_SEEN_VERSION = "last_seen_version"
        const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"
        const val KEY_ACCESSIBILITY_PERMISSION_DISCLAIMER_PENDING =
            "accessibility_permission_disclaimer_pending"
        // Versioned so existing users see the disclosure again whenever its scope changes.
        const val KEY_HAS_SEEN_ACCESSIBILITY_PERMISSION_DISCLAIMER =
            "has_seen_accessibility_permission_disclaimer_v5"
        const val KEY_HAS_SEEN_ANNIVERSARY_CELEBRATION = "has_seen_anniversary_celebration_2026"
        const val KEY_ANNIVERSARY_CELEBRATION_SHOW_COUNT = "anniversary_celebration_show_count_2026"
        const val KEY_HAS_SEEN_NEW_YEAR_CELEBRATION = "has_seen_new_year_celebration_2027"
        const val KEY_NEW_YEAR_CELEBRATION_SHOW_COUNT = "new_year_celebration_show_count_2027"
        const val KEY_QUICK_ANSWER_SETUP_EXPANDED = "direct_search_setup_expanded"
        const val KEY_DISABLED_SEARCH_ENGINES_EXPANDED = "disabled_search_engines_expanded"
        const val KEY_HOME_PINNED_SECTION_EXPANDED_PREFIX = "home_pinned_section_expanded_"
        const val KEY_UNIFIED_PINNED_ITEMS_EXPANDED = "unified_pinned_items_expanded"
        const val KEY_AT_A_GLANCE_EXPANDED = "at_a_glance_expanded"
        const val KEY_INSTANT_STARTUP_SURFACE_ENABLED = "instant_startup_surface_v1"
        const val KEY_HAS_SEEN_SEARCH_BAR_WELCOME = "has_seen_search_bar_welcome"
        const val KEY_FORCE_SEARCH_BAR_WELCOME_ON_NEXT_OPEN =
                "force_search_bar_welcome_on_next_open"
        const val KEY_HAS_SEEN_CONTACT_ACTION_HINT = "has_seen_contact_action_hint"
        const val KEY_HAS_SEEN_OVERLAY_ASSISTANT_TIP = "has_seen_overlay_assistant_tip"
        const val KEY_HAS_SEEN_SETTINGS_SEARCH_TIP = "has_seen_settings_search_tip"
        const val KEY_HAS_SEEN_APP_MENU_DETAILS_HINT = "has_seen_app_menu_details_hint"
        const val KEY_OPEN_RESULTS_NEVER_HINT_DISMISS_COUNT = "open_results_never_hint_dismiss_count"
        // Section preferences keys
        const val KEY_DISABLED_SECTIONS = "disabled_sections"

        // Amazon domain preferences keys
        const val KEY_AMAZON_DOMAIN = "amazon_domain"

        // Usage permission banner preferences keys

        // Web search suggestions preferences keys
        const val KEY_WEB_SUGGESTIONS_ENABLED = "web_suggestions_enabled"
        const val KEY_WEB_SUGGESTIONS_OPT_IN = "web_suggestions_google_opt_in"
        const val KEY_WEB_SUGGESTIONS_COUNT = "web_suggestions_count"
        const val KEY_RECENT_QUERIES_DISPLAY_COUNT = "recent_queries_display_count"
        const val DEFAULT_RECENT_QUERIES_DISPLAY_COUNT = 1
        val RECENT_QUERIES_DISPLAY_COUNT_OPTIONS = listOf(1, 3, 5, 7, 10)
        const val KEY_APP_RESULT_ROW_COUNT = "app_result_row_count"
        const val DEFAULT_APP_RESULT_ROW_COUNT = 1
        val APP_RESULT_ROW_COUNT_OPTIONS = setOf(1, 2)

        // App suggestions preferences keys
        const val KEY_APP_SUGGESTIONS_ENABLED = "app_suggestions_enabled"
        const val KEY_SHOW_ALL_APPS_BUTTON = "show_all_apps_button"
        const val KEY_INCLUDE_NON_LAUNCHABLE_APPS_IN_SEARCH =
            "include_non_launchable_apps_in_search"
        const val KEY_INCLUDE_ARCHIVED_APPS_IN_SEARCH = "include_archived_apps_in_search"
        const val KEY_SHOW_IN_RECENTS = "show_in_recents"
        const val KEY_NOTIFICATION_DOTS_ENABLED = "notification_dots_enabled"
        const val KEY_NOTIFICATION_COUNTS_ENABLED = "notification_counts_enabled"
        const val KEY_SELECTED_APP_SUGGESTION_TAB = "selected_app_suggestion_tab"
        const val KEY_ENABLED_APP_SUGGESTION_TABS = "enabled_app_suggestion_tabs"

        // Recent queries preferences keys
        const val KEY_RECENT_QUERIES = "recent_queries"
        const val KEY_RECENT_QUERIES_ENABLED = "recent_queries_enabled"

        const val DEFAULT_WALLPAPER_BACKGROUND_ALPHA = 0.5f
        const val DEFAULT_WALLPAPER_BLUR_RADIUS = 0f
        const val DEFAULT_WALLPAPER_BACKGROUND_ALPHA_LIGHT = 0.10f
        const val DEFAULT_WALLPAPER_BLUR_RADIUS_LIGHT = 0f
        const val DEFAULT_APP_THEME = "MONOCHROME"
        const val DEFAULT_OVERLAY_THEME_INTENSITY = 0.5f
        const val DEFAULT_OVERLAY_TRANSPARENCY = 0.05f
        const val DEFAULT_FONT_SCALE_MULTIPLIER = 1f
        const val OVERLAY_THEME_INTENSITY_STEP = 0.1f
        const val OVERLAY_THEME_INTENSITY_DELTA_STEPS = 2
        const val MIN_OVERLAY_THEME_INTENSITY =
                DEFAULT_OVERLAY_THEME_INTENSITY -
                        (OVERLAY_THEME_INTENSITY_STEP * OVERLAY_THEME_INTENSITY_DELTA_STEPS)
        const val MAX_OVERLAY_THEME_INTENSITY =
                DEFAULT_OVERLAY_THEME_INTENSITY +
                        (OVERLAY_THEME_INTENSITY_STEP * OVERLAY_THEME_INTENSITY_DELTA_STEPS)
        const val MIN_FONT_SCALE_MULTIPLIER = 0.90f
        const val MAX_FONT_SCALE_MULTIPLIER = 1.10f
        const val MAX_WALLPAPER_BLUR_RADIUS = 40f

        // Calculator preferences keys
        const val KEY_CURRENCY_CONVERTER_ENABLED = "currency_converter_enabled"
        const val KEY_WORD_CLOCK_ENABLED = "word_clock_enabled"
        const val KEY_DICTIONARY_ENABLED = "dictionary_enabled"
        const val KEY_CURRENCY_CONVERTER_MODEL = "currency_converter_model"
        const val KEY_WORD_CLOCK_MODEL = "word_clock_model"
        const val KEY_DICTIONARY_MODEL = "dictionary_model"
        const val KEY_CURRENCY_CONVERTER_ADVANCED_PAYLOAD = "currency_converter_advanced_payload"
        const val KEY_CURRENCY_CONVERTER_ADVANCED_PAYLOAD_ENABLED = "currency_converter_advanced_payload_enabled"
        const val KEY_WORD_CLOCK_ADVANCED_PAYLOAD = "word_clock_advanced_payload"
        const val KEY_WORD_CLOCK_ADVANCED_PAYLOAD_ENABLED = "word_clock_advanced_payload_enabled"
        const val KEY_DICTIONARY_ADVANCED_PAYLOAD = "dictionary_advanced_payload"
        const val KEY_DICTIONARY_ADVANCED_PAYLOAD_ENABLED = "dictionary_advanced_payload_enabled"
        const val KEY_CURRENCY_CONVERTER_PROVIDER_ID = "currency_converter_provider_id"
        const val KEY_WORD_CLOCK_PROVIDER_ID = "word_clock_provider_id"
        const val KEY_DICTIONARY_PROVIDER_ID = "dictionary_provider_id"
        const val KEY_CURRENCY_CONVERTER_GROUNDING_ENABLED = "currency_converter_grounding_enabled"
        const val KEY_CURRENCY_CONVERTER_THINKING_ENABLED = "currency_converter_thinking_enabled"
        const val KEY_WORD_CLOCK_GROUNDING_ENABLED = "word_clock_grounding_enabled"
        const val KEY_WORD_CLOCK_THINKING_ENABLED = "word_clock_thinking_enabled"
        const val KEY_DICTIONARY_GROUNDING_ENABLED = "dictionary_grounding_enabled"
        const val KEY_DICTIONARY_THINKING_ENABLED = "dictionary_thinking_enabled"
        // App usage keys
        const val KEY_FIRST_APP_OPEN_TIME = "first_app_open_time"
        const val KEY_APP_OPEN_COUNT = "app_open_count"
        const val KEY_IN_APP_REVIEW_LAST_REQUESTED_AT = "in_app_review_last_requested_at"
        const val KEY_IN_APP_REVIEW_REQUEST_COUNT = "in_app_review_request_count"
        const val KEY_WEB_SEARCH_FALLBACK_TIP_LAST_SHOWN_AT =
            "web_search_fallback_tip_last_shown_at"

        private const val DAY_IN_MILLIS = 24 * 60 * 60 * 1000L
        private const val MAX_IN_APP_REVIEWS = 2
        private const val IN_APP_REVIEW_GAP_DAYS = 30

        fun appIconSizeScale(step: Int): Float {
            val normalized = step.coerceIn(MIN_APP_ICON_SIZE_STEP, MAX_APP_ICON_SIZE_STEP)
            val percent =
                    MIN_APP_ICON_SIZE_PERCENT + (normalized * APP_ICON_SIZE_PERCENT_DELTA)
            return percent / DEFAULT_APP_ICON_SIZE_PERCENT.toFloat()
        }

        fun appIconSizePercent(step: Int): Int =
                MIN_APP_ICON_SIZE_PERCENT +
                        (step.coerceIn(MIN_APP_ICON_SIZE_STEP, MAX_APP_ICON_SIZE_STEP) *
                                APP_ICON_SIZE_PERCENT_DELTA)
    }
}
