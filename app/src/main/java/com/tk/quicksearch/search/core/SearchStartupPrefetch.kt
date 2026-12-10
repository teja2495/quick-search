package com.tk.quicksearch.search.core

import com.tk.quicksearch.app.startup.StartupTrace
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.search.common.StartupPinnedItems
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsSearchResults
import com.tk.quicksearch.search.models.AppInfo
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Pure background IO prefetch started right after Phase 1 finishes, overlapping with the keyboard
 * slide-in animation window. None of these tasks mutate UI state or touch the main thread, so the
 * keyboard animation stays smooth while Home data warms in parallel.
 */
internal class StartupPrefetchBundle(
    val usageMetadata: Deferred<List<AppInfo>?>,
    val hasApiKey: Deferred<Boolean>,
    val searchEnginesReady: Deferred<Unit>,
    val cachedShortcutsLoaded: Deferred<Boolean>,
    val pinnedItems: Deferred<StartupPinnedItems>,
    val calendarData: Deferred<StartupCalendarHomeData?>,
    val pinnedSettings: Deferred<DeviceSettingsSearchResults>,
    val recentItems: Deferred<ComputedRecentItems>,
    val notificationDotsPermissionOk: Deferred<Boolean>,
)

internal fun SearchStartupLifecycleDelegate.startStartupBackgroundPrefetch(): StartupPrefetchBundle {
    startupPrefetchBundle?.let { return it }
    val hasApiKeyDeferred = scope.async(Dispatchers.IO) { userPreferences.hasAnyLlmApiKey() }
    val bundle =
        StartupPrefetchBundle(
            usageMetadata =
                scope.async(Dispatchers.IO) {
                    if (appSearchManager.cachedApps.isNotEmpty() && permissionStateProvider().hasUsagePermission) {
                        appSearchManager.prefetchUsageMetadata()
                    } else {
                        null
                    }
                },
            hasApiKey = hasApiKeyDeferred,
            searchEnginesReady =
                scope.async(Dispatchers.IO) {
                    searchEngineManager.ensureInitialized(hasApiKeyDeferred.await())
                },
            cachedShortcutsLoaded =
                scope.async(Dispatchers.IO) {
                    appShortcutSearchHandler.loadCachedShortcutsOnly()
                },
            pinnedItems =
                scope.async(Dispatchers.IO) {
                    pinningHandler.fetchPinnedItemsParallel()
                },
            calendarData =
                scope.async(Dispatchers.IO) {
                    fetchCalendarHomeData()
                },
            pinnedSettings =
                scope.async(Dispatchers.IO) {
                    settingsSearchHandler.getPinnedAndExcludedOnly()
                },
            recentItems =
                scope.async(Dispatchers.IO) {
                    computeRecentItems()
                },
            notificationDotsPermissionOk =
                scope.async(Dispatchers.IO) {
                    if (!configStateProvider().notificationDotsEnabled) {
                        true
                    } else {
                        NotificationDotsPermission.canEnableNotificationDots(applicationProvider())
                    }
                },
        )
    startupPrefetchBundle = bundle
    return bundle
}

/**
 * Warms search indexes in parallel after Home content is published without blocking
 * [StartupPhase.COMPLETE]. Local min-length-1 indexes run first so keystroke #1 skips DB/JSON
 * loads, followed by provider-backed min-length-2 sections concurrently.
 */
internal fun SearchStartupLifecycleDelegate.launchParallelSearchIndexPrewarm() {
    scope.launch(Dispatchers.IO) {
        val handlers = handlersProvider()
        coroutineScope {
            launch { handlers.prewarmNoteSearch() }
            launch { handlers.prewarmReminderSearch() }
            launch { handlers.prewarmBookmarkSearch() }
        }
        coroutineScope {
            launch { handlers.prewarmContactSearch() }
            launch { handlers.prewarmFileSearch() }
            launch { handlers.prewarmCalendarSearch() }
            launch { handlers.prewarmAppSettingsSearch() }
            launch { handlers.prewarmDeviceSettingsSearch() }
        }
    }
}

internal suspend fun SearchStartupLifecycleDelegate.publishPrefetchedHomeData(
    prefetch: StartupPrefetchBundle,
) {
    coroutineScope {
        launch(Dispatchers.IO) {
            if (prefetch.cachedShortcutsLoaded.await()) {
                refreshAppShortcutsStateFromBackground()
                StartupTrace.mark("QS.Home.ShortcutsCacheAvailable")
            }
        }
        launch(Dispatchers.IO) {
            pinningHandler.publishPinnedItems(prefetch.pinnedItems.await())
        }
        launch(Dispatchers.IO) {
            publishCalendarHomeData(prefetch.calendarData.await())
        }
        launch(Dispatchers.IO) {
            val pinnedSettingsState = prefetch.pinnedSettings.await()
            updateResultsState { state ->
                state.copy(
                    pinnedSettings = pinnedSettingsState.pinned,
                    excludedSettings = pinnedSettingsState.excluded,
                )
            }
            StartupTrace.mark("QS.Home.PinnedSettingsAvailable")
        }
        launch(Dispatchers.IO) {
            publishPrefetchedRecentItems(prefetch.recentItems.await())
        }
    }
    StartupTrace.mark("QS.Home.EnabledSectionsAvailable")
}
