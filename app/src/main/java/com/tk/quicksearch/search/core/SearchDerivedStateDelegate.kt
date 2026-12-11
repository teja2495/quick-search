package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.AppSuggestionSelector
import com.tk.quicksearch.search.contacts.models.ContactActionProvider
import android.app.Application
import android.content.Context
import android.os.SystemClock
import com.tk.quicksearch.search.apps.AppSearchPerformanceLogger
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.SearchScreenConstants
import com.tk.quicksearch.search.startup.StartupHomeSurfaceSnapshot
import com.tk.quicksearch.search.startup.StartupSurfaceSnapshot
import com.tk.quicksearch.search.startup.StartupSurfaceStore
import com.tk.quicksearch.shared.util.WallpaperUtils
import com.tk.quicksearch.shared.util.getAppGridColumns
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SearchDerivedStateDelegate(
    private val scope: CoroutineScope,
    private val appContext: Context,
    private val applicationProvider: () -> Application,
    private val startupSurfaceStore: StartupSurfaceStore,
    private val userPreferences: com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences,
    private val handlersProvider: () -> SearchHandlerContainer,
    private val appSuggestionSelector: AppSuggestionSelector,
    private val instantStartupSurfaceEnabled: Boolean,
    private val cachedAllSearchableAppsProvider: () -> List<AppInfo>,
    private val setCachedAllSearchableApps: (List<AppInfo>) -> Unit,
    private val resultsStateProvider: () -> SearchResultsState,
    private val permissionStateProvider: () -> SearchPermissionState,
    private val featureStateProvider: () -> SearchFeatureState,
    private val configStateProvider: () -> SearchUiConfigState,
    private val updateResultsState: ((SearchResultsState) -> SearchResultsState) -> Unit,
    private val updatePermissionState: ((SearchPermissionState) -> SearchPermissionState) -> Unit,
    private val updateConfigState: ((SearchUiConfigState) -> SearchUiConfigState) -> Unit,
) {
    @Volatile
    private var searchableAppsSnapshotVersion: Long = -1L

    @Volatile
    private var lastCustomizationVersion: Long? = null

    private val appSearchManager get() = handlersProvider().appSearchManager
    private val iconPackHandler get() = handlersProvider().iconPackHandler
    private val messagingHandler get() = handlersProvider().messagingHandler
    private val secondarySearchOrchestrator get() = handlersProvider().secondarySearchOrchestrator

    fun getGridItemCount(): Int =
        SearchScreenConstants.ROW_COUNT *
            getAppGridColumns(applicationProvider(), configStateProvider().phoneAppGridColumns)

    fun getSearchableAppsSnapshot(): List<AppInfo> {
        val cachedApps = cachedAllSearchableAppsProvider()
        if (cachedApps.isNotEmpty() && searchableAppsSnapshotVersion == appSearchManager.catalogVersion) {
            return cachedApps
        }

        val catalogVersion = appSearchManager.catalogVersion
        val loadedApps = appSearchManager.cachedApps
        if (loadedApps.isEmpty()) return emptyList()

        return buildSearchableApps(
            apps = loadedApps,
            resultHiddenPackages = userPreferences.getResultHiddenPackages(),
            pinnedPackages = userPreferences.getPinnedPackages(),
        ).also { publishSearchableAppsSnapshot(it, catalogVersion) }
    }

    fun warmSearchableAppsSnapshot(apps: List<AppInfo>? = null) {
        // Read the version before the catalog so a change that lands mid-warmup can only make the
        // stamp look older than the snapshot, which costs one rebuild instead of serving stale apps.
        val catalogVersion = appSearchManager.catalogVersion
        val sourceApps = apps ?: appSearchManager.cachedApps
        publishSearchableAppsSnapshot(
            buildSearchableApps(
                apps = sourceApps,
                resultHiddenPackages = userPreferences.getResultHiddenPackages(),
                pinnedPackages = userPreferences.getPinnedPackages(),
            ),
            catalogVersion,
        )
    }

    /**
     * Stores the snapshot together with the catalog version it was derived from. Reads that see a
     * newer catalog rebuild instead of matching against apps that were uninstalled or disabled.
     */
    private fun publishSearchableAppsSnapshot(
        apps: List<AppInfo>,
        catalogVersion: Long,
    ) {
        searchableAppsSnapshotVersion = catalogVersion
        setCachedAllSearchableApps(apps)
    }

    fun refreshAppSuggestions(
        lastUpdated: Long? = null,
        isLoading: Boolean? = null,
    ) {
        val startedAtElapsedMs = SystemClock.elapsedRealtime()
        // Nicknames, triggers and aliases all live in the search customization store. Only a
        // change there should invalidate the UI's nickname/trigger lookups, which re-keys every row.
        val customizationVersion = userPreferences.getSearchCustomizationVersion()
        val customizationChanged = customizationVersion != lastCustomizationVersion
        lastCustomizationVersion = customizationVersion
        if (customizationChanged) appSearchManager.refreshNicknames()

        val catalogVersionAtRead = appSearchManager.catalogVersion
        val apps = appSearchManager.cachedApps
        val hasUsagePermission = permissionStateProvider().hasUsagePermission
        val suggestionsEnabled = configStateProvider().appSuggestionsEnabled

        val suggestionHiddenPackages = userPreferences.getSuggestionHiddenPackages()
        val resultHiddenPackages = userPreferences.getResultHiddenPackages()
        val allAppsHiddenPackages = userPreferences.getAllAppsHiddenPackages()
        val pinnedPackages = userPreferences.getPinnedPackages()
        val pinnedOrder by lazy(LazyThreadSafetyMode.NONE) { appSearchManager.readPinnedOrder() }
        val visibleAppList = appSearchManager.availableApps(suggestionHiddenPackages)

        if (suggestionsEnabled && !hasUsagePermission && userPreferences.getRecentAppLaunches().isEmpty()) {
            val initialRecents =
                visibleAppList
                    .sortedBy { it.appName.lowercase(Locale.getDefault()) }
                    .take(getGridItemCount())
                    .map { it.launchCountKey() }
            userPreferences.setRecentAppLaunches(initialRecents)
        }

        // One sorted pass over the catalog serves both pinned lists; they differ only in what
        // each excludes, and filtering keeps the shared pinned order.
        val launchablePinnedApps =
            computePinnedApps(
                apps = apps,
                pinnedPackages = pinnedPackages,
                exclusion = emptySet(),
                pinnedOrder = { pinnedOrder },
            )
        // Pinned apps stay on the home screen even when app suggestions are turned off.
        val pinnedAppsForSuggestions =
            launchablePinnedApps.filter(appSearchManager::isEligibleForPinnedSuggestions)
        val pinnedAppsForResults =
            launchablePinnedApps.filterNot { resultHiddenPackages.contains(it.launchCountKey()) }
        val suggestedRecents =
            if (suggestionsEnabled) {
                val recentsSource = visibleAppList
                if (hasUsagePermission) {
                    appSuggestionSelector.selectRecentlyOpenedApps(
                        apps = recentsSource,
                        limit = getGridItemCount(),
                    )
                } else {
                    extractSuggestedApps(
                        apps = recentsSource,
                        limit = getGridItemCount(),
                        hasUsagePermission = false,
                    )
                }
            } else {
                emptyList()
            }
        val newOrUpdatedApps =
            if (suggestionsEnabled && hasUsagePermission) {
                appSuggestionSelector.selectNewOrUpdatedApps(
                    apps = visibleAppList,
                    limit = getGridItemCount(),
                )
            } else {
                emptyList()
            }
        val mostUsedApps =
            if (suggestionsEnabled && hasUsagePermission) {
                appSuggestionSelector.selectMostUsedApps(
                    apps = visibleAppList,
                    limit = getGridItemCount(),
                )
            } else {
                emptyList()
            }
        val suggestionsSelectedAtElapsedMs = SystemClock.elapsedRealtime()
        val currentResultsState = resultsStateProvider()
        val recents =
            stabilizeVisibleSuggestions(
                currentSuggestions = currentResultsState.recentApps,
                refreshedSuggestions = suggestedRecents,
                visibleApps = visibleAppList,
                limit = getGridItemCount(),
                suggestionsEnabled = suggestionsEnabled,
            )

        // The keyboard-open recents grid doesn't depend on the app suggestions setting.
        val keyboardRecents =
            when {
                suggestionsEnabled -> recents
                hasUsagePermission ->
                    appSuggestionSelector.selectRecentlyOpenedApps(
                        apps = visibleAppList,
                        limit = getGridItemCount(),
                    )
                else -> emptyList()
            }

        val query = currentResultsState.query
        val trimmedQuery = query.trim()

        val allSearchableApps =
            buildSearchableApps(
                apps = apps,
                resultHiddenPackages = resultHiddenPackages,
                pinnedPackages = pinnedPackages,
                pinnedAppsForResults = pinnedAppsForResults,
            )
        publishSearchableAppsSnapshot(allSearchableApps, catalogVersionAtRead)

        val searchResults =
            if (trimmedQuery.isBlank()) {
                emptyList()
            } else {
                appSearchManager.deriveMatches(trimmedQuery, allSearchableApps, getGridItemCount())
            }
        val searchResultsDerivedAtElapsedMs = SystemClock.elapsedRealtime()
        // Archived apps stay hidden but aren't listed until they're restored.
        val suggestionHiddenAppList =
            apps.filter { !it.isArchived && suggestionHiddenPackages.contains(it.launchCountKey()) }.sortedBy {
                it.appName.lowercase(Locale.getDefault())
            }
        val resultHiddenAppList =
            apps.filter { !it.isArchived && resultHiddenPackages.contains(it.launchCountKey()) }.sortedBy {
                it.appName.lowercase(Locale.getDefault())
            }
        val allAppsHiddenAppList =
            apps.filter { !it.isArchived && allAppsHiddenPackages.contains(it.launchCountKey()) }.sortedBy {
                it.appName.lowercase(Locale.getDefault())
            }

        updateResultsState { state ->
            state.copy(
                allApps = apps,
                recentApps = recents,
                keyboardRecentApps = keyboardRecents,
                newOrUpdatedApps = newOrUpdatedApps,
                mostUsedApps = mostUsedApps,
                // The query may have changed while this ran; keep the newer query's own results.
                searchResults = if (state.query == query) searchResults else state.searchResults,
                pinnedApps = pinnedAppsForSuggestions,
                suggestionExcludedApps = suggestionHiddenAppList,
                resultExcludedApps = resultHiddenAppList,
                allAppsExcludedApps = allAppsHiddenAppList,
                indexedAppCount = visibleAppList.size,
                cacheLastUpdatedMillis = lastUpdated ?: state.cacheLastUpdatedMillis,
                nicknameUpdateVersion =
                    if (customizationChanged) state.nicknameUpdateVersion + 1 else state.nicknameUpdateVersion,
            )
        }
        if (isLoading != null) {
            updateConfigState { it.copy(isLoading = isLoading) }
        }

        iconPackHandler.prefetchVisibleAppIcons(
            pinnedApps = pinnedAppsForSuggestions,
            recents = recents,
            searchResults = searchResults,
            forceCircularMask = configStateProvider().appIconShape == AppIconShape.CIRCLE,
        )

        val totalElapsedMs = SystemClock.elapsedRealtime() - startedAtElapsedMs
        AppSearchPerformanceLogger.logTiming(
            event = "suggestionsRefresh",
            elapsedMs = totalElapsedMs,
            slowThresholdMs = 50L,
        ) {
            "selectionMs=${suggestionsSelectedAtElapsedMs - startedAtElapsedMs} " +
                "queryResultsMs=${searchResultsDerivedAtElapsedMs - suggestionsSelectedAtElapsedMs} " +
                "postProcessMs=${SystemClock.elapsedRealtime() - searchResultsDerivedAtElapsedMs} " +
                "apps=${apps.size} visible=${visibleAppList.size} limit=${getGridItemCount()} " +
                "suggestionsEnabled=$suggestionsEnabled usagePermission=$hasUsagePermission " +
                "pinned=${pinnedAppsForSuggestions.size} recents=${recents.size} " +
                "newOrUpdated=${newOrUpdatedApps.size} mostUsed=${mostUsedApps.size} " +
                "queryLength=${trimmedQuery.length} queryResults=${searchResults.size}"
        }

        val hasStartupSuggestions = pinnedAppsForSuggestions.isNotEmpty() || recents.isNotEmpty()
        if (hasStartupSuggestions && !configStateProvider().isStartupCoreSurfaceReady) {
            updateConfigState { it.copy(isStartupCoreSurfaceReady = true) }
        }
        saveStartupSurfaceSnapshotAsync()
    }

    private fun stabilizeVisibleSuggestions(
        currentSuggestions: List<AppInfo>,
        refreshedSuggestions: List<AppInfo>,
        visibleApps: List<AppInfo>,
        limit: Int,
        suggestionsEnabled: Boolean,
    ): List<AppInfo> {
        if (!suggestionsEnabled || currentSuggestions.isEmpty()) return refreshedSuggestions
        if (shouldApplyRefreshedSuggestionOrder(currentSuggestions, refreshedSuggestions)) {
            return refreshedSuggestions
        }

        val refreshedByKey = refreshedSuggestions.associateBy { it.launchCountKey() }
        val visibleByKey = visibleApps.associateBy { it.launchCountKey() }
        val stableKeys = visibleByKey.keys

        val stableExisting =
            currentSuggestions.mapNotNull { current ->
                val key = current.launchCountKey()
                if (!stableKeys.contains(key)) return@mapNotNull null
                refreshedByKey[key] ?: visibleByKey[key]
            }

        val existingKeys = stableExisting.map { it.launchCountKey() }.toSet()
        val appendedSuggestions = refreshedSuggestions.filterNot { existingKeys.contains(it.launchCountKey()) }

        return (stableExisting + appendedSuggestions).take(limit)
    }

    internal companion object {
        internal fun shouldApplyRefreshedSuggestionOrder(
            currentSuggestions: List<AppInfo>,
            refreshedSuggestions: List<AppInfo>,
        ): Boolean {
            if (currentSuggestions.isEmpty() || refreshedSuggestions.isEmpty()) return false

            val currentByKey = currentSuggestions.associateBy { it.launchCountKey() }
            val newestCurrentLaunch = currentSuggestions.maxOf { it.lastUsedTime }
            return refreshedSuggestions.any { refreshed ->
                val previousLaunch = currentByKey[refreshed.launchCountKey()]?.lastUsedTime
                if (previousLaunch != null) {
                    refreshed.lastUsedTime > previousLaunch
                } else {
                    refreshed.lastUsedTime > newestCurrentLaunch
                }
            }
        }
    }

    fun refreshMessagingState() {
        val apps = appSearchManager.cachedApps
        val packageNames = apps.map { it.packageName }.toSet()
        val installed = ContactActionProvider.entries.filterTo(linkedSetOf()) { it.packageName in packageNames }
        messagingHandler.updateMessagingAvailability(installed, updateState = false)
        updatePermissionState {
            it.copy(
                primaryContactButton = messagingHandler.primaryContactButton,
                secondaryContactButton = messagingHandler.secondaryContactButton,
                installedContactProviders = installed,
            )
        }
    }

    fun refreshSecondarySearches() {
        if (resultsStateProvider().query.isNotBlank()) {
            secondarySearchOrchestrator.refreshCurrentSearch()
        }
    }

    fun refreshDerivedState(
        lastUpdated: Long? = null,
        isLoading: Boolean? = null,
    ) {
        refreshAppSuggestions(lastUpdated = lastUpdated, isLoading = isLoading)
        refreshMessagingState()
        refreshSecondarySearches()
    }

    fun saveStartupSurfaceSnapshotAsync(
        forcePreviewRefresh: Boolean = false,
        allowDuringQuery: Boolean = false,
    ) {
        if (!instantStartupSurfaceEnabled) return

        scope.launch(Dispatchers.IO) {
            val config = configStateProvider()
            val results = resultsStateProvider()
            val features = featureStateProvider()
            val suggestionLimit = getGridItemCount().coerceAtLeast(1)
            val startupSuggestions =
                buildList {
                    addAll(results.pinnedApps)
                    addAll(results.recentApps)
                }
                    .distinctBy { it.launchCountKey() }
                    .take(suggestionLimit)

            if (!allowDuringQuery && results.query.isNotBlank()) {
                return@launch
            }
            // Until startup completes, Home sections are still populating; saving mid-startup would
            // write partial data and burn extra JSON work. Deferred startup saves once at completion.
            if (!forcePreviewRefresh && config.startupPhase != StartupPhase.COMPLETE) {
                return@launch
            }
            if (results.screenState is ScreenVisibilityState.Initializing) {
                return@launch
            }

            val previewPath =
                if (config.backgroundSource == BackgroundSource.THEME) {
                    null
                } else if (forcePreviewRefresh || config.startupBackgroundPreviewPath.isNullOrBlank()) {
                    WallpaperUtils.saveStartupBackgroundPreview(
                        context = appContext,
                        backgroundSource = config.backgroundSource,
                        customImageUri = config.customImageUri,
                    )
                } else {
                    config.startupBackgroundPreviewPath
                }

            val snapshot =
                StartupSurfaceSnapshot(
                    createdAtMillis = System.currentTimeMillis(),
                    backgroundSource = config.backgroundSource,
                    showWallpaperBackground = config.showWallpaperBackground,
                    wallpaperBackgroundAlpha = config.wallpaperBackgroundAlpha,
                    wallpaperBlurRadius = config.wallpaperBlurRadius,
                    appTheme = config.appTheme,
                    overlayThemeIntensity = config.overlayThemeIntensity,
                    customImageUri = config.customImageUri,
                    startupBackgroundPreviewPath = previewPath,
                    oneHandedMode = config.oneHandedMode,
                    bottomSearchBarEnabled = config.bottomSearchBarEnabled,
                    topResultIndicatorEnabled = config.topResultIndicatorEnabled,
                    openTopResultUsingKeyboardEnabled = config.openTopResultUsingKeyboardEnabled,
                    openKeyboardOnLaunch = config.openKeyboardOnLaunch,
                    fontScaleMultiplier = config.fontScaleMultiplier,
                    useSystemFont = config.useSystemFont,
                    showAppLabels = config.showAppLabels,
                    appSuggestionsEnabled = config.appSuggestionsEnabled,
                    phoneAppGridColumns = config.phoneAppGridColumns,
                    appIconSizeStep = config.appIconSizeStep,
                    suggestedApps = startupSuggestions,
                    homeSurface =
                        StartupHomeSurfaceSnapshot(
                            pinnedApps = results.pinnedApps,
                            recentApps = results.recentApps,
                            pinnedContacts = results.pinnedContacts,
                            pinnedFiles = results.pinnedFiles,
                            pinnedSettings = results.pinnedSettings,
                            pinnedCalendarEvents = results.pinnedCalendarEvents,
                            pinnedNotes = results.pinnedNotes,
                            pinnedAppShortcuts = results.pinnedAppShortcuts,
                            recentItems = results.recentItems,
                        ).bounded(),
                    searchTargetsOrder = features.searchTargetsOrder,
                    disabledSearchTargetIds = features.disabledSearchTargetIds,
                    isSearchEngineCompactMode = features.isSearchEngineCompactMode,
                    searchEngineCompactRowCount = features.searchEngineCompactRowCount,
                )
            startupSurfaceStore.saveSnapshot(snapshot)

            if (previewPath != config.startupBackgroundPreviewPath) {
                withContext(Dispatchers.Main) {
                    updateConfigState { it.copy(startupBackgroundPreviewPath = previewPath) }
                }
            }
        }
    }

    private fun extractSuggestedApps(
        apps: List<AppInfo>,
        limit: Int,
        hasUsagePermission: Boolean,
    ): List<AppInfo> =
        appSuggestionSelector.selectSuggestedApps(
            apps = apps,
            limit = limit,
            hasUsagePermission = hasUsagePermission,
        )

    private fun buildSearchableApps(
        apps: List<AppInfo>,
        resultHiddenPackages: Set<String>,
        pinnedPackages: Set<String>,
        includeNonLaunchableApps: Boolean = configStateProvider().includeNonLaunchableAppsInSearch,
        pinnedAppsForResults: List<AppInfo> =
            computePinnedApps(
                apps = apps,
                pinnedPackages = pinnedPackages,
                exclusion = resultHiddenPackages,
            ),
    ): List<AppInfo> {
        if (apps.isEmpty()) return emptyList()

        val nonPinnedApps =
            apps.filterNot { app ->
                resultHiddenPackages.contains(app.launchCountKey()) ||
                    resultHiddenPackages.contains(app.packageName) ||
                    pinnedPackages.contains(app.launchCountKey())
            }.filter { app -> includeNonLaunchableApps || app.hasLaunchIntent }
        return (pinnedAppsForResults + nonPinnedApps).distinctBy { it.launchCountKey() }
    }

    private fun computePinnedApps(
        apps: List<AppInfo>,
        pinnedPackages: Set<String>,
        exclusion: Set<String>,
        pinnedOrder: () -> Map<String, Int> = appSearchManager::readPinnedOrder,
    ): List<AppInfo> {
        if (apps.isEmpty() || pinnedPackages.isEmpty()) return emptyList()
        val pinnedOrder = pinnedOrder()

        return apps
            .asSequence()
            .filter {
                pinnedPackages.contains(it.launchCountKey()) &&
                    !exclusion.contains(it.launchCountKey()) &&
                    it.hasLaunchIntent
            }
            .sortedWith(
                compareBy<AppInfo> { pinnedOrder[it.launchCountKey()] ?: Int.MAX_VALUE }
                    .thenBy { it.appName.lowercase(Locale.getDefault()) },
            )
            .toList()
    }
}
