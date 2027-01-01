package com.tk.quicksearch.shared.featureFlags

/**
 * Finished features on `main` that are held back from the current release. Every flag is off until
 * hidden features are unlocked by tapping the version in Settings (see [HiddenFeatures]).
 *
 * Entries are temporary: a new version release removes them all, which ships their features.
 * Read `shared/featureFlags/feature-flags.md` before adding or removing one.
 */
enum class FeatureFlag {
    /** Routine-based Items: At a Glance shows chosen items at a set time or place, set up in its settings. */
    ROUTINES,

    /** The voice assistant button next to the search bar's mic, and the assistant it opens. */
    VOICE_ASSISTANT,

    /** The Decision Model picker in AI provider settings and in search results. */
    DECISION_MODEL,

    /** The More Apps from the Developer tile near the bottom of Settings. */
    MORE_DEVELOPER_APPS,

    /** The glossy dark red app icon in the Change App Icon drawer. */
    GLOSSY_APP_ICON,
    ;

    /** Observable from Compose. Read it at the point of use instead of storing the result. */
    val isEnabled: Boolean
        get() = HiddenFeatures.isUnlocked
}
