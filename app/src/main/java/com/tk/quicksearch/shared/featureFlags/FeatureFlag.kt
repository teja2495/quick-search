package com.tk.quicksearch.shared.featureFlags

/**
 * Finished features on `main` that are held back from the current release. Every flag is off until
 * hidden features are unlocked by tapping the version in Settings (see [HiddenFeatures]).
 *
 * Entries are temporary: a new version release removes them all, which ships their features.
 * Read `shared/featureFlags/feature-flags.md` before adding or removing one.
 */
enum class FeatureFlag {
    /** Folders in the All Apps drawer, created by dragging one app onto another. */
    ALL_APPS_FOLDERS,

    /** Overlay transparency slider in Appearance settings and its app-setting search result. */
    OVERLAY_TRANSPARENCY,

    /** Option to hide Home section titles in Compact Layout. */
    HOME_SECTION_TITLES_OPTION,

    /** Truecaller search engine. */
    TRUECALLER_SEARCH_ENGINE,
    ;

    /** Observable from Compose. Read it at the point of use instead of storing the result. */
    val isEnabled: Boolean
        get() = HiddenFeatures.isUnlocked
}
