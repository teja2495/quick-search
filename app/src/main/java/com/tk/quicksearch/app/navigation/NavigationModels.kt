package com.tk.quicksearch.app.navigation

import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType

/** In screen order, left to right: a page with a higher ordinal slides in from the right. */
enum class RootDestination {
    WidgetsPanel,

    /** All Apps opened by swiping right, so it sits on Search's left. */
    AllAppsLeft,
    Search,

    /** All Apps opened by swiping left. */
    AllAppsRight,
    Settings,
}

/** Pages with an opaque background, which hide the wallpaper shared by Home and the Widgets panel. */
internal val RootDestination.coversWallpaper: Boolean
    get() = this == RootDestination.Settings || this == RootDestination.AllAppsLeft || this == RootDestination.AllAppsRight

data class NavigationRequest(
    val destination: RootDestination,
    val settingsDetailType: SettingsDetailType? = null,
    val settingsImportUri: String? = null,
    // Unique per request: an equal follow-up set before the handled reset recomposes would
    // otherwise leave the LaunchedEffect key unchanged and never be consumed (e.g. Home ignored).
    val requestId: Long = nextNavigationRequestId.incrementAndGet(),
)

private val nextNavigationRequestId = java.util.concurrent.atomic.AtomicLong()

enum class AppScreen {
    Permissions,
    ImportSettings,
    SearchEngineSetup,
    FinalSetup,
    Main,
}
