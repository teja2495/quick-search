package com.tk.quicksearch.app

import com.tk.quicksearch.shared.featureFlags.FeatureFlag

/** Launcher icon selection used by Appearance settings. */
enum class LauncherAppIcon {
    /** The current logo on its dark background. */
    DEFAULT,

    /** The current logo on a light background. */
    LIGHT,

    /** The current logo with glossy 3D shading on a dark red background. */
    GLOSSY,

    /** The app's logo before the current one. */
    ORIGINAL,
    MONOCHROME_LIGHT,
    MONOCHROME_DARK,
    FOREST_LIGHT,
    FOREST_DARK,
    AURORA_LIGHT,
    AURORA_DARK,
    SUNSET_LIGHT,
    SUNSET_DARK,
    LAVENDER_LIGHT,
    LAVENDER_DARK,
    TEAL_LIGHT,
    TEAL_DARK,
    AMBER_LIGHT,
    AMBER_DARK,
    INDIGO_LIGHT,
    INDIGO_DARK,
    SLATE_LIGHT,
    SLATE_DARK,
    ROSE_LIGHT,
    ROSE_DARK,
    MOCHA_LIGHT,
    MOCHA_DARK,
    ;

    /** False for an icon held back by a [FeatureFlag]; a saved choice of it then reads as [DEFAULT]. */
    val isAvailable: Boolean
        get() = this != GLOSSY || FeatureFlag.GLOSSY_APP_ICON.isEnabled
}
