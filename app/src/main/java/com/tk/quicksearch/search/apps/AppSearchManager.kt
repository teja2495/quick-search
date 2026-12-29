package com.tk.quicksearch.search.apps

import android.content.Context
import android.os.SystemClock
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.AppCatalogChange
import com.tk.quicksearch.search.data.AppsRepository
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.SystemAppUsage
import com.tk.quicksearch.search.data.mergeSystemUsage
import com.tk.quicksearch.search.data.preferences.AppLaunchStats
import com.tk.quicksearch.search.data.preferences.PriorAppUsage
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.applyCatalogRemoval
import com.tk.quicksearch.search.folders.FolderSearchResults
import com.tk.quicksearch.search.folders.SearchableFolders
import com.tk.quicksearch.search.fuzzy.FuzzySearchConfig
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppSearchManager(
    private val context: Context,
    private val repository: AppsRepository,
    private val userPreferences: UserAppPreferences,
    private val scope: CoroutineScope,
    private val onAppsUpdated: () -> Unit,
    private val onLoadingStateChanged: (Boolean, String?) -> Unit,
    private val showToastCallback: (Int) -> Unit,
    private val isLowRamDevice: Boolean = false,
    initialFuzzyConfig: FuzzySearchConfig = FuzzySearchConfig.DEFAULT_APP_CONFIG,
) {
    private class CatalogDiff(
        val appSetChanged: Boolean,
        val usageStatsChanged: Boolean,
        val searchLabelsChanged: Boolean,
        val suspendedChanged: Boolean,
    )

    private fun diffCatalog(
        current: List<AppInfo>,
        incoming: List<AppInfo>,
    ): CatalogDiff {
        if (current.size != incoming.size) {
            return CatalogDiff(
                appSetChanged = true,
                usageStatsChanged = true,
                searchLabelsChanged = true,
                suspendedChanged = true,
            )
        }
        val currentByKey = HashMap<String, AppInfo>(current.size * 2)
        for (i in 0 until current.size) {
            val app = current[i]
            currentByKey[app.launchCountKey()] = app
        }
        var appSetChanged = false
        var usageStatsChanged = false
        var searchLabelsChanged = false
        var suspendedChanged = false
        for (i in 0 until incoming.size) {
            val app = incoming[i]
            val previous = currentByKey[app.launchCountKey()]
            if (previous == null) {
                appSetChanged = true
                searchLabelsChanged = true
                usageStatsChanged = true
                suspendedChanged = true
                break
            }
            if (previous.launchCount != app.launchCount) usageStatsChanged = true
            if (previous.category != app.category) appSetChanged = true
            if (previous.appName != app.appName || previous.searchAliases != app.searchAliases) {
                searchLabelsChanged = true
            }
            if (previous.isSuspended != app.isSuspended) suspendedChanged = true
        }
        return CatalogDiff(
            appSetChanged = appSetChanged,
            usageStatsChanged = usageStatsChanged,
            searchLabelsChanged = searchLabelsChanged,
            suspendedChanged = suspendedChanged,
        )
    }

    private val systemAppUsage = SystemAppUsage(context)
    private val currentPackageName = repository.getCurrentPackageName()
    private val defaultLauncherPackageName by lazy { repository.getDefaultLauncherPackageName() }

    /**
     * Incremented whenever the catalog is replaced. Derived snapshots built from [cachedApps]
     * compare against it so they cannot keep serving apps the catalog has already dropped.
     */
    @Volatile
    var catalogVersion: Long = 0L
        private set

    var cachedApps: List<AppInfo> = emptyList()
        private set(value) {
            field = value
            catalogVersion++
        }

    private class AlignedPreparedCatalog(
        val source: List<AppInfo>,
        val prepared: Map<String, PreparedAppSearchData>,
        val entries: Array<PreparedAppSearchData>,
    )

    /** An app source with the user's folders added, reused until one of its inputs changes. */
    private class FolderAwareSource(
        val apps: List<AppInfo>,
        val catalogVersion: Long,
        val folders: SearchableFolders,
        val folderResults: FolderSearchResults,
        val source: List<AppInfo>,
    )

    private var noMatchPrefix: String? = null
    private val searchTextCache = SearchTextCache()
    @Volatile private var preparedAppSearchData: Map<String, PreparedAppSearchData> = emptyMap()
    @Volatile private var alignedPreparedCatalog: AlignedPreparedCatalog? = null
    @Volatile private var folderAwareSource: FolderAwareSource? = null

    private var fuzzySearchStrategy =
        FuzzyAppSearchStrategy(
            config = initialFuzzyConfig,
            isLowRamDevice = isLowRamDevice,
            isFuzzySearchEnabled = userPreferences::isFuzzySearchEnabled,
            textCache = searchTextCache,
        )

    fun initCache(initialApps: List<AppInfo>) {
        cachedApps = initialApps
        val version = catalogVersion
        // A query typed before the catalog loaded matched nothing; that miss says nothing about it.
        noMatchPrefix = null
        preparedAppSearchData = emptyMap()
        scope.launch(Dispatchers.Default) {
            rebuildPreparedAppSearchData(initialApps, expectedVersion = version)
        }
    }

    fun loadApps() {
        scope.launch(Dispatchers.IO) {
            refreshAppsNow()
        }
    }

    fun refreshApps(
        showToast: Boolean = false,
        forceUiUpdate: Boolean = false,
    ) {
        scope.launch(Dispatchers.IO) {
            refreshAppsNow(showToast, forceUiUpdate)
        }
    }

    /**
     * Structured variant used by startup so app reconciliation remains owned by the startup job
     * instead of escaping into another fire-and-forget coroutine.
     */
    suspend fun refreshAppsNow(
        showToast: Boolean = false,
        forceUiUpdate: Boolean = false,
    ) {
        val startedAtElapsedMs = SystemClock.elapsedRealtime()
        if (cachedApps.isEmpty()) {
            onLoadingStateChanged(true, null)
        }

        val launchStats = loadLaunchStats()
        val launchCountsLoadedAtElapsedMs = SystemClock.elapsedRealtime()
        runCatching {
            repository.loadLaunchableApps(
                includeNonLaunchableApps = userPreferences.shouldIncludeNonLaunchableAppsInSearch(),
                includeArchivedApps = userPreferences.shouldIncludeArchivedAppsInSearch(),
                launchStats = launchStats,
            )
        }
            .onSuccess { apps ->
                val appsLoadedAtElapsedMs = SystemClock.elapsedRealtime()
                val diff = diffCatalog(cachedApps, apps)

                val shouldPublish =
                    showToast ||
                        cachedApps.isEmpty() ||
                        diff.appSetChanged ||
                        diff.usageStatsChanged ||
                        diff.searchLabelsChanged ||
                        diff.suspendedChanged ||
                        forceUiUpdate
                if (shouldPublish) {
                    cachedApps = apps
                    val version = catalogVersion
                    if (diff.appSetChanged || diff.searchLabelsChanged || preparedAppSearchData.isEmpty()) {
                        rebuildPreparedAppSearchData(apps, expectedVersion = version)
                    }
                    noMatchPrefix = null
                    onAppsUpdated()
                }

                if (cachedApps.isNotEmpty()) {
                    onLoadingStateChanged(false, null)
                }

                if (showToast) {
                    withContext(Dispatchers.Main) {
                        showToastCallback(R.string.apps_refreshed_successfully)
                    }
                }

                AppSearchPerformanceLogger.logTiming(
                    event = "catalogRefresh",
                    elapsedMs = SystemClock.elapsedRealtime() - startedAtElapsedMs,
                    slowThresholdMs = 500L,
                ) {
                    "launchCountsMs=${launchCountsLoadedAtElapsedMs - startedAtElapsedMs} " +
                        "repositoryMs=${appsLoadedAtElapsedMs - launchCountsLoadedAtElapsedMs} " +
                        "publishMs=${SystemClock.elapsedRealtime() - appsLoadedAtElapsedMs} " +
                        "apps=${apps.size} cachedApps=${cachedApps.size} " +
                        "includeNonLaunchable=${userPreferences.shouldIncludeNonLaunchableAppsInSearch()} " +
                        "updated=$shouldPublish"
                }
            }.onFailure { error ->
                AppSearchPerformanceLogger.log {
                    "catalogRefresh failed totalMs=${SystemClock.elapsedRealtime() - startedAtElapsedMs} " +
                        "error=${error.javaClass.simpleName}"
                }
                val fallbackMessage = context.getString(R.string.error_loading_user_apps)
                onLoadingStateChanged(false, error.localizedMessage ?: fallbackMessage)

                if (showToast) {
                    withContext(Dispatchers.Main) {
                        showToastCallback(R.string.failed_to_refresh_apps)
                    }
                }
            }
    }

    fun clearCachedApps() {
        scope.launch(Dispatchers.IO) {
            repository.clearCache()
            cachedApps = emptyList()
            preparedAppSearchData = emptyMap()
            searchTextCache.clear()
            noMatchPrefix = null
            // We need to notify VM to clear its state
            onLoadingStateChanged(true, null)
            onAppsUpdated() // VM will see empty cachedApps

            scope.launch(Dispatchers.Main) {
                showToastCallback(R.string.settings_cache_cleared_toast)
            }
            refreshApps()
        }
    }

    internal fun removeUnavailableApp(change: AppCatalogChange): Boolean {
        if (!change.isRemoval || cachedApps.isEmpty()) return false

        val remainingApps =
            applyCatalogRemoval(
                apps = cachedApps,
                change = change,
                currentUserHandleId = repository.currentUserHandleId(),
            )
        if (remainingApps.size == cachedApps.size) return false

        cachedApps = remainingApps
        val remainingKeys = remainingApps.mapTo(mutableSetOf()) { it.launchCountKey() }
        preparedAppSearchData = preparedAppSearchData.filterKeys(remainingKeys::contains)
        fuzzySearchStrategy.clearCaches()
        noMatchPrefix = null
        onAppsUpdated()
        return true
    }

    fun recordAppLaunch(appInfo: AppInfo) {
        val appKey = appInfo.launchCountKey()
        val updatedApps =
            applyRecordedAppLaunch(
                apps = cachedApps,
                appKey = appKey,
                launchTime = System.currentTimeMillis(),
            )
        if (updatedApps != cachedApps) {
            cachedApps = updatedApps
            noMatchPrefix = null
            // Keep the launch metadata current without refreshing the visible suggestions while
            // Android is transitioning to the launched app. The next resume/usage refresh will
            // publish the updated ordering.
        }
    }

    /**
     * What Recents and Most Used rank by: launches from Quick Search, or the system's app usage when
     * the user picked System. Falls back to the former while Usage Access is missing. Seeds the
     * launch history on the first load after an update, before anything ranks by it.
     */
    private suspend fun loadLaunchStats(): Map<String, AppLaunchStats> =
        withContext(Dispatchers.IO) {
            userPreferences.seedLaunchHistoryIfNeeded {
                SystemAppUsage.readAggregate(context).mapValues { (_, stats) ->
                    PriorAppUsage(stats.lastLaunchedAt, stats.recentLaunchCount)
                }
            }
            val inAppStats = userPreferences.getAppLaunchStats()
            val systemStats =
                if (userPreferences.isBooleanSettingEnabled(BooleanSettings.APP_USAGE_FROM_SYSTEM.setting)) {
                    systemAppUsage.read()
                } else {
                    null
                }
            if (systemStats == null) inAppStats else mergeSystemUsage(systemStats, inAppStats)
        }

    suspend fun prefetchUsageMetadata(): List<AppInfo>? {
        val current = cachedApps
        if (current.isEmpty()) return null
        return repository.refreshUsageMetadata(
            apps = current,
            launchStats = loadLaunchStats(),
        )
    }

    fun applyPrefetchedUsageMetadata(
        refreshedApps: List<AppInfo>?,
        notify: Boolean = true,
    ): Boolean {
        if (refreshedApps == null || refreshedApps == cachedApps) return false
        cachedApps = refreshedApps
        noMatchPrefix = null
        if (notify) onAppsUpdated()
        return true
    }

    suspend fun refreshUsageMetadataNow() {
        val refreshedApps = prefetchUsageMetadata() ?: return
        applyPrefetchedUsageMetadata(refreshedApps, notify = true)
    }

    fun resetNoMatchPrefixIfNeeded(normalizedQuery: String) {
        val prefix = noMatchPrefix ?: return
        if (!normalizedQuery.startsWith(prefix)) {
            noMatchPrefix = null
        }
    }

    fun shouldSkipDueToNoMatchPrefix(normalizedQuery: String): Boolean {
        return shouldSkipDueToNoMatchPrefix(normalizedQuery, noMatchPrefix)
    }

    fun setNoMatchPrefix(prefix: String?) {
        noMatchPrefix = prefix
    }

    fun availableApps(
        hidden: Set<String> = userPreferences.getSuggestionHiddenPackages(),
    ): List<AppInfo> {
        if (cachedApps.isEmpty()) return emptyList()
        return cachedApps.filterNot { app ->
            hidden.contains(app.launchCountKey()) ||
                hidden.contains(app.packageName) ||
                !app.hasLaunchIntent ||
                app.isArchived ||
                app.packageName == currentPackageName ||
                app.packageName == defaultLauncherPackageName
        }
    }

    /** Quick Search itself and the default launcher are never shown as pinned home apps. */
    fun isEligibleForPinnedSuggestions(app: AppInfo): Boolean =
        app.packageName != currentPackageName && app.packageName != defaultLauncherPackageName

    fun readPinnedOrder(): Map<String, Int> =
        userPreferences.getPinnedPackageOrder().withIndex().associate { it.value to it.index }

    private var cachedAppNicknames: Map<String, String> = emptyMap()

    init {
        // Initial load of nicknames
        refreshNicknames()
    }

    fun refreshNicknames() {
        cachedAppNicknames = userPreferences.getAllAppNicknames()
        // Entries keyed by old nickname text would otherwise linger until the next catalog rebuild.
        fuzzySearchStrategy.clearCaches()
    }

    fun deriveMatches(
        query: String,
        source: List<AppInfo>,
        limit: Int,
    ): List<AppInfo> {
        if (query.isBlank()) return emptyList()
        return deriveMatches(
            queryContext = SearchQueryContext.fromRawQuery(query),
            source = source,
            limit = limit,
        )
    }

    /** Query-path variant used by the keystroke search. Folders are matched along with [source]. */
    fun deriveMatches(
        queryContext: SearchQueryContext,
        source: List<AppInfo>,
        limit: Int,
        ensureActive: () -> Unit = {},
    ): List<AppInfo> {
        val prepared = preparedAppSearchDataForQuery()
        val folderAware = folderAwareSourceFor(source)
        val aligned = alignedPreparedDataFor(folderAware.source, prepared)
        val matches = AppSearchAlgorithm.findMatches(
            queryContext = queryContext,
            source = folderAware.source,
            limit = limit + folderAware.folderResults.duplicateCount,
            fuzzySearchStrategy = fuzzySearchStrategy,
            appNicknames = cachedAppNicknames,
            secondaryRankingSignal = userPreferences.getSecondaryRankingSignal(),
            preparedAppData = aligned,
            textCache = searchTextCache,
            ensureActive = ensureActive,
        )
        return folderAware.folderResults.withoutDuplicates(matches).take(limit)
    }

    private fun folderAwareSourceFor(apps: List<AppInfo>): FolderAwareSource {
        val version = catalogVersion
        val folders =
            SearchableFolders(
                pinned = userPreferences.getAppFolders(),
                allApps = userPreferences.getAllAppsFolders(),
                allAppsHiddenKeys = userPreferences.getAllAppsHiddenPackages(),
            )
        folderAwareSource
            ?.takeIf { it.apps === apps && it.catalogVersion == version && it.folders == folders }
            ?.let { return it }
        val folderResults = FolderSearchResults.from(folders, cachedApps)
        // Folders go first so the fuzzy candidate budget, spent in source order, never skips them.
        val source = if (folderResults.entries.isEmpty()) apps else folderResults.entries + apps
        return FolderAwareSource(apps, version, folders, folderResults, source)
            .also { folderAwareSource = it }
    }

    private fun alignedPreparedDataFor(
        source: List<AppInfo>,
        prepared: Map<String, PreparedAppSearchData>,
    ): Array<PreparedAppSearchData>? {
        if (source.isEmpty()) return null
        val cached = alignedPreparedCatalog
        if (cached != null && cached.source === source && cached.prepared === prepared) {
            return cached.entries
        }
        val entries =
            Array(source.size) { index ->
                val app = source[index]
                prepared[app.launchCountKey()] ?: PreparedAppSearchData.from(app, searchTextCache)
            }
        alignedPreparedCatalog = AlignedPreparedCatalog(source, prepared, entries)
        return entries
    }

    /**
     * Until the background rebuild after [initCache] lands, build the prepared data once here
     * instead of letting every keystroke (or derived-state refresh) recompute initials and
     * abbreviations for every app.
     */
    private fun preparedAppSearchDataForQuery(): Map<String, PreparedAppSearchData> {
        val current = preparedAppSearchData
        val apps = cachedApps
        if (current.isNotEmpty() || apps.isEmpty()) return current
        val version = catalogVersion
        val prepared = buildPreparedAppSearchData(apps)
        if (catalogVersion == version && preparedAppSearchData.isEmpty()) preparedAppSearchData = prepared
        return prepared
    }

    private fun buildPreparedAppSearchData(apps: List<AppInfo>): Map<String, PreparedAppSearchData> {
        val prepared = HashMap<String, PreparedAppSearchData>(apps.size * 2)
        for (i in 0 until apps.size) {
            val app = apps[i]
            prepared[app.launchCountKey()] = PreparedAppSearchData.from(app, searchTextCache)
        }
        return prepared
    }

    private fun rebuildPreparedAppSearchData(
        apps: List<AppInfo>,
        expectedVersion: Long = catalogVersion,
    ) {
        if (catalogVersion != expectedVersion) return
        searchTextCache.clear()
        fuzzySearchStrategy.clearCaches()
        val prepared = buildPreparedAppSearchData(apps)
        if (catalogVersion == expectedVersion) {
            preparedAppSearchData = prepared
        }
    }

    internal companion object {
        internal fun shouldSkipDueToNoMatchPrefix(
            normalizedQuery: String,
            noMatchPrefix: String?,
        ): Boolean {
            val prefix = noMatchPrefix ?: return false
            // Always evaluate single-character queries to avoid stale no-match prefixes
            // suppressing legitimate first-letter app searches.
            if (normalizedQuery.length <= 1) return false
            return normalizedQuery.length >= prefix.length && normalizedQuery.startsWith(prefix)
        }
    }
}

internal fun applyRecordedAppLaunch(
    apps: List<AppInfo>,
    appKey: String,
    launchTime: Long,
): List<AppInfo> =
    apps.map { app ->
        if (app.launchCountKey() == appKey) {
            app.copy(
                lastUsedTime = launchTime,
                launchCount = app.launchCount + 1,
            )
        } else {
            app
        }
    }
