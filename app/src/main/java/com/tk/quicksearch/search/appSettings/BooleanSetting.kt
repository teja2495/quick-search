package com.tk.quicksearch.search.appSettings

import androidx.annotation.StringRes
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import com.tk.quicksearch.tools.notificationSummary.NotificationSummarySetting
import com.tk.quicksearch.tools.placeFinder.PlaceFinderSetting
import com.tk.quicksearch.tools.speedTest.SpeedTestSetting

/** A persisted on/off setting whose search and Settings rows share the same value. */
data class BooleanSetting(
    val preferenceKey: String,
    val defaultValue: Boolean,
    val searchId: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int? = null,
    val keywords: List<String> = emptyList(),
) {
    init {
        require(preferenceKey.isNotBlank())
        require(searchId.isNotBlank())
    }

    fun valueIn(values: Map<String, Boolean>): Boolean = values[preferenceKey] ?: defaultValue
}

enum class BooleanSettings(val setting: BooleanSetting) {
    FILE_PREVIEWS(
        BooleanSetting(
            preferenceKey = "file_previews_enabled",
            defaultValue = true,
            searchId = "app_toggle_file_previews",
            titleRes = R.string.settings_file_previews_toggle,
            descriptionRes = R.string.settings_file_previews_description,
            keywords = listOf("files", "images", "pdf", "open"),
        ),
    ),
    FULL_APP_NAMES(
        BooleanSetting(
            preferenceKey = "show_full_app_names",
            defaultValue = false,
            searchId = "app_toggle_full_app_names",
            titleRes = R.string.full_app_names_toggle_title,
            descriptionRes = R.string.full_app_names_toggle_desc,
            keywords = listOf("apps", "label", "name", "truncate", "wrap", "long"),
        ),
    ),
    SEARCH_RESULTS_IN_APP_BROWSER(
        BooleanSetting(
            preferenceKey = "search_results_in_app_browser",
            defaultValue = true,
            searchId = "app_toggle_search_results_in_app_browser",
            titleRes = R.string.settings_search_results_in_app_browser_toggle,
            keywords = listOf("search engine", "browser", "default browser", "custom tab", "open links"),
        ),
    ),
    SEARCH_RESULTS_USE_APP(
        BooleanSetting(
            preferenceKey = "search_results_use_app",
            defaultValue = true,
            searchId = "app_toggle_search_results_use_app",
            titleRes = R.string.settings_search_results_use_app_toggle,
            keywords = listOf("search engine", "app", "app links", "browser", "open links"),
        ),
    ),
    /** Shown as a Drawer / Full Screen choice, not a switch. Off is the drawer; on is a Custom Tab. */
    IN_APP_BROWSER_FULL_SCREEN(
        BooleanSetting(
            preferenceKey = "in_app_browser_full_screen",
            defaultValue = false,
            searchId = "app_setting_in_app_browser_style",
            titleRes = R.string.browser_in_app_name,
            descriptionRes = R.string.in_app_browser_style_desc,
            keywords = listOf("drawer", "full screen", "fullscreen", "custom tab", "open links", "web page"),
        ),
    ),
    /**
     * Shown as a System / Quick Search choice, not a switch. On ranks Recents and Most Used by the
     * system's app usage, which needs Usage Access; off ranks them by launches from Quick Search.
     */
    APP_USAGE_FROM_SYSTEM(
        BooleanSetting(
            preferenceKey = "app_usage_from_system",
            defaultValue = false,
            searchId = "app_setting_app_usage_source",
            titleRes = R.string.app_usage_source_title,
            descriptionRes = R.string.app_usage_source_desc,
            keywords = listOf("recents", "recent apps", "most used", "usage access", "app usage", "system", "launch history"),
        ),
    ),
    /**
     * On turns voice into text on the device with TinyASR, which downloads the models of the chosen
     * languages; off uses Android's speech recognition service.
     */
    SPEECH_TO_TEXT_TINY_ASR(
        BooleanSetting(
            preferenceKey = "speech_to_text_tiny_asr",
            defaultValue = false,
            searchId = "app_setting_speech_to_text_model",
            titleRes = R.string.speech_to_text_model_title,
            descriptionRes = R.string.speech_to_text_model_desc,
            keywords = listOf("voice", "voice typing", "voice search", "mic", "microphone", "dictation", "speech to text", "offline", "telegram", "tinyasr"),
        ),
    ),
    /**
     * The floating mic that types by voice in any app. Only applies, and only shows, while
     * [SPEECH_TO_TEXT_TINY_ASR] is on. Its key is the enabled key of `FloatingButtonKind.VOICE_TYPING`.
     */
    VOICE_FLOATING_ICON(
        BooleanSetting(
            preferenceKey = "voice_floating_button_enabled",
            defaultValue = false,
            searchId = "app_toggle_voice_floating_icon",
            titleRes = R.string.voice_floating_icon_title,
            descriptionRes = R.string.voice_floating_icon_desc,
            keywords = listOf("voice typing", "mic", "microphone", "dictation", "speech to text", "floating button", "accessibility", "system-wide", "tinyasr"),
        ),
    ),
    OPEN_KEYBOARD_BUTTON(
        BooleanSetting(
            preferenceKey = "open_keyboard_button_enabled",
            defaultValue = true,
            searchId = "app_toggle_open_keyboard_button",
            titleRes = R.string.open_keyboard_button_toggle_title,
            descriptionRes = R.string.open_keyboard_button_toggle_desc,
            keywords = listOf("keyboard", "mic", "voice", "button", "pill"),
        ),
    ),
    /** Only applies, and only shows, while Quick Search is the default launcher and Open Keyboard is off. */
    KEYBOARD_RECENT_APPS_ONLY(
        BooleanSetting(
            preferenceKey = "keyboard_recent_apps_only",
            defaultValue = true,
            searchId = "app_toggle_keyboard_recent_apps_only",
            titleRes = R.string.keyboard_recent_apps_only_toggle_title,
            descriptionRes = R.string.keyboard_recent_apps_only_toggle_desc,
            keywords = listOf("recents", "suggestions", "app grid", "home", "typing"),
        ),
    ),
    AUTO_OPEN_TOP_RESULT(
        BooleanSetting(
            preferenceKey = "auto_open_top_result",
            defaultValue = false,
            searchId = "app_toggle_auto_open_top_result",
            titleRes = R.string.auto_open_top_result_toggle_title,
            descriptionRes = R.string.auto_open_top_result_toggle_desc,
            keywords = listOf("auto", "launch", "typing", "voice", "first result"),
        ),
    ),
    /** Only applies, and only shows, while [AUTO_OPEN_TOP_RESULT] is on. */
    AUTO_OPEN_TOP_RESULT_VOICE_ONLY(
        BooleanSetting(
            preferenceKey = "auto_open_top_result_voice_only",
            defaultValue = false,
            searchId = "app_toggle_auto_open_top_result_voice_only",
            titleRes = R.string.auto_open_top_result_voice_only,
            // Names the setting it belongs to when it shows on its own in search.
            descriptionRes = R.string.auto_open_top_result_toggle_title,
        ),
    ),
    /** Only applies, and only shows, while [AUTO_OPEN_TOP_RESULT] is on. */
    AUTO_OPEN_TOP_RESULT_APPS_ONLY(
        BooleanSetting(
            preferenceKey = "auto_open_top_result_apps_only",
            defaultValue = false,
            searchId = "app_toggle_auto_open_top_result_apps_only",
            titleRes = R.string.auto_open_top_result_apps_only,
            // Names the setting it belongs to when it shows on its own in search.
            descriptionRes = R.string.auto_open_top_result_toggle_title,
        ),
    ),
    /** Only applies, and only shows, while [AUTO_OPEN_TOP_RESULT] is on. */
    AUTO_OPEN_TOP_RESULT_SEARCH_ENGINE(
        BooleanSetting(
            preferenceKey = "auto_open_top_result_search_engine",
            defaultValue = false,
            searchId = "app_toggle_auto_open_top_result_search_engine",
            titleRes = R.string.auto_open_top_result_search_engine,
            // Names the setting it belongs to when it shows on its own in search.
            descriptionRes = R.string.auto_open_top_result_toggle_title,
            keywords = listOf("no results", "web"),
        ),
    ),
    COMPACT_PINNED_CONTACTS(
        BooleanSetting(
            preferenceKey = "compact_pinned_contacts",
            defaultValue = true,
            searchId = "app_toggle_compact_pinned_contacts",
            titleRes = R.string.settings_compact_pinned_contacts_title,
            descriptionRes = R.string.settings_compact_pinned_contacts_desc,
            keywords = listOf("contacts", "pinned", "grid", "compact", "home"),
        ),
    ),
    COMPACT_PINNED_CONTACT_LABELS(
        BooleanSetting(
            preferenceKey = "compact_pinned_contact_labels",
            defaultValue = true,
            searchId = "app_toggle_compact_pinned_contact_labels",
            titleRes = R.string.settings_compact_pinned_contact_labels_title,
            descriptionRes = R.string.settings_compact_pinned_contact_labels_desc,
            keywords = listOf("contacts", "pinned", "grid", "names", "labels"),
        ),
    ),
    /** Only applies, and only shows, while Compact Layout is on. */
    HOME_SECTION_TITLES(
        BooleanSetting(
            preferenceKey = "compact_layout_section_titles",
            defaultValue = true,
            searchId = "app_toggle_compact_layout_section_titles",
            titleRes = R.string.settings_show_section_titles,
            keywords = listOf("header", "at a glance", "pinned"),
        ),
    ),
    /** Only applies, and only shows, in builds with BuildConfig.DEVICE_LOCATION; needs the location permission. */
    AI_CURRENT_LOCATION(
        BooleanSetting(
            preferenceKey = "ai_current_location_enabled",
            defaultValue = false,
            searchId = "app_toggle_ai_current_location",
            titleRes = R.string.settings_ai_current_location_title,
            descriptionRes = R.string.settings_ai_current_location_desc,
            keywords = listOf("ai", "gps", "nearby", "context", "personal context"),
        ),
    ),
    /**
     * Only applies, and only shows, while Place Finder is on in builds with
     * BuildConfig.DEVICE_LOCATION. On by default, but counts as off without the location permission.
     */
    PLACE_FINDER_CURRENT_LOCATION(
        BooleanSetting(
            preferenceKey = "place_finder_current_location_enabled",
            defaultValue = true,
            searchId = "app_toggle_place_finder_current_location",
            titleRes = R.string.place_finder_current_location,
            descriptionRes = R.string.place_finder_toggle_title,
            keywords = listOf("gps", "nearby", "maps", "places"),
        ),
    ),
    /** Only applies, and only shows, in the GitHub build; see [offersGitHubUpdates]. */
    GITHUB_UPDATES(
        BooleanSetting(
            preferenceKey = "github_updates_enabled",
            defaultValue = true,
            searchId = "app_toggle_github_updates",
            titleRes = R.string.settings_github_updates_title,
            descriptionRes = R.string.settings_github_updates_desc,
            keywords = listOf("update", "version", "release", "apk", "download"),
        ),
    ),
}

internal val registeredBooleanSettings: List<BooleanSetting>
    get() = buildList {
        BooleanSettings.entries.mapTo(this) { it.setting }
        SearchToolType.entries.mapTo(this) { it.setting }
        if (BuildConfig.INTERNET_SPEED_TEST) add(SpeedTestSetting)
        add(PlaceFinderSetting)
        add(NotificationSummarySetting)
        ExtensionType.entries.mapTo(this) { it.setting }
    }

/** Reuses the startup preference batch. Unset keys are resolved by the definition's default. */
internal fun readBooleanSettings(preferences: Map<String, *>): Map<String, Boolean> =
    buildMap {
        for (setting in registeredBooleanSettings) {
            val stored = preferences[setting.preferenceKey] as? Boolean ?: continue
            put(setting.preferenceKey, stored)
        }
    }
