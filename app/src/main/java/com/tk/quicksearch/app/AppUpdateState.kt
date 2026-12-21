package com.tk.quicksearch.app

import com.tk.quicksearch.BuildConfig

/** The GitHub build checks GitHub releases for updates, which the user can turn off in Settings. */
val offersGitHubUpdates: Boolean
    get() = BuildConfig.FLAVOR == "github"

/** Where a Google Play or GitHub update stands, as reported by [UpdateHelper]. */
enum class AppUpdateState {
    /** No update worth prompting for. */
    NONE,

    /** An update is available and the user hasn't started it. */
    AVAILABLE,

    /** The user accepted the update and it is downloading. */
    DOWNLOADING,

    /** The update is downloaded and waits for the user to restart. */
    READY_TO_INSTALL,
}
