package com.tk.quicksearch.search.data

import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.res.Configuration
import android.content.res.Resources
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Process
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.tk.quicksearch.search.apps.privateSpace.PrivateSpaceProfile
import com.tk.quicksearch.search.utils.UserHandleUtils
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.other.ScreenTimeRepository
import com.tk.quicksearch.search.apps.AppSearchPerformanceLogger
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

data class TodayAppUsage(
    val openedCount: Int,
    val foregroundTimeMillis: Long,
)

/**
 * Central data source that surfaces launchable apps together with their latest usage metadata.
 *
 * Responsibilities:
 * - Loading launchable apps from the device
 * - Querying usage statistics for apps
 * - Managing app cache for faster startup
 * - Checking usage access permissions
 */
class AppsRepository(
    private val context: Context,
) {
    private val packageManager: PackageManager = context.packageManager
    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val launcherApps: LauncherApps? =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
    private val userManager: UserManager? =
        context.getSystemService(Context.USER_SERVICE) as? UserManager
    private val appCache = AppCache(context)
    private val usageRefreshTracker = AppUsageRefreshTracker(usageStatsManager)
    private val currentUserHandleId = UserHandleUtils.getIdentifier(Process.myUserHandle())
    @Volatile private var appCatalogInvalidated = false
    private var launcherAppsCallback: LauncherApps.Callback? = null
    private var packageChangeReceiver: BroadcastReceiver? = null

    // ==================== Public API ====================

    fun hasUsageAccess(): Boolean = PermissionUtils.hasUsageStatsPermission(context)

    /** Returns today's launches and foreground time for an app, or null without Usage Access. */
    fun getTodayAppUsage(packageName: String): TodayAppUsage? {
        if (!hasUsageAccess()) return null
        return runCatching {
            ScreenTimeRepository(context).getTodayAppUsage(packageName)
        }.getOrNull()
    }

    /**
     * Loads app list from cache if available.
     * This is synchronous for instant loading during ViewModel initialization.
     *
     * @return Cached list of apps, or null if no cache exists
     */
    fun loadCachedApps(
        includeNonLaunchableApps: Boolean = false,
        includeArchivedApps: Boolean = true,
    ): List<AppInfo>? =
        appCache.loadCachedApps()?.filter {
            (includeNonLaunchableApps || it.hasLaunchIntent) && (includeArchivedApps || !it.isArchived)
        }

    fun cacheLastUpdatedMillis(): Long = appCache.getLastUpdateTime()

    internal fun currentUserHandleId(): Int = currentUserHandleId

    fun clearCache() {
        appCache.clearCache()
        appCatalogInvalidated = true
    }

    fun isAppCatalogInvalidated(): Boolean =
        appCatalogInvalidated || appCache.isCatalogInvalidated()

    /**
     * @param onCatalogInvalidated receives each change and whether it repeats the previous one.
     * The package receiver and the LauncherApps callback both report most events, so a repeat
     * only needs the debounced refresh rescheduled, not its per-event work done again.
     */
    internal fun startPackageChangeMonitoring(
        onCatalogInvalidated: (change: AppCatalogChange, isRepeat: Boolean) -> Unit,
    ) {
        if (packageChangeReceiver != null || launcherAppsCallback != null) return
        // Both sources deliver on the main thread, so these need no synchronization.
        var lastChange: AppCatalogChange? = null
        var lastChangeAtElapsedMs = 0L
        fun invalidate(change: AppCatalogChange) {
            if (!change.requiresCatalogReconciliation) return
            // Private Space package names must not be written to the catalog's change log.
            val changedUser = change.userHandleId?.let(UserHandleUtils::of)
            if (changedUser != null && PrivateSpaceProfile.isPrivateProfile(context, changedUser)) return
            val nowElapsedMs = SystemClock.elapsedRealtime()
            val isRepeat =
                change == lastChange && nowElapsedMs - lastChangeAtElapsedMs < DUPLICATE_PACKAGE_EVENT_WINDOW_MS
            lastChange = change
            lastChangeAtElapsedMs = nowElapsedMs
            appCatalogInvalidated = true
            if (!isRepeat) appCache.recordCatalogChange(change, currentUserHandleId)
            onCatalogInvalidated(change, isRepeat)
        }

        // LauncherApps callbacks are not available on every device/profile combination. A
        // dynamically registered package receiver is the primary trigger so the in-memory app
        // list refreshes even when this app is not the default launcher.
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    invalidate(AppCatalogChange.fromIntent(intent, currentUserHandleId))
                }
            }
        val packageFilter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                packageFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.onSuccess {
            packageChangeReceiver = receiver
        }

        val service = launcherApps ?: return
        val callback =
            object : LauncherApps.Callback() {
                override fun onPackageAdded(packageName: String, user: UserHandle) =
                    invalidate(
                        AppCatalogChange.forPackage(
                            packageName,
                            user,
                            isRemoval = false,
                            isInstallation = true,
                        ),
                    )

                override fun onPackageRemoved(packageName: String, user: UserHandle) =
                    invalidate(AppCatalogChange.forPackage(packageName, user, isRemoval = true))

                override fun onPackageChanged(packageName: String, user: UserHandle) =
                    invalidate(
                        AppCatalogChange.forPackage(
                            packageName,
                            user,
                            isRemoval = false,
                            isAvailabilityChange = true,
                        ),
                    )

                override fun onPackagesAvailable(
                    packageNames: Array<out String>,
                    user: UserHandle,
                    replacing: Boolean,
                ) {
                    packageNames.forEach { packageName ->
                        invalidate(
                            AppCatalogChange.forPackage(
                                packageName,
                                user,
                                isRemoval = false,
                                isAvailabilityChange = true,
                            ),
                        )
                    }
                }

                override fun onPackagesSuspended(
                    packageNames: Array<out String>,
                    user: UserHandle,
                ) = invalidateAvailability(packageNames, user)

                override fun onPackagesUnsuspended(
                    packageNames: Array<out String>,
                    user: UserHandle,
                ) = invalidateAvailability(packageNames, user)

                private fun invalidateAvailability(
                    packageNames: Array<out String>,
                    user: UserHandle,
                ) {
                    packageNames.forEach { packageName ->
                        invalidate(
                            AppCatalogChange.forPackage(
                                packageName,
                                user,
                                isRemoval = false,
                                isAvailabilityChange = true,
                            ),
                        )
                    }
                }

                override fun onPackagesUnavailable(
                    packageNames: Array<out String>,
                    user: UserHandle,
                    replacing: Boolean,
                ) {
                    packageNames.forEach { packageName ->
                        invalidate(AppCatalogChange.forPackage(packageName, user, isRemoval = true))
                    }
                }
            }
        launcherAppsCallback = callback
        runCatching { service.registerCallback(callback, Handler(Looper.getMainLooper())) }
            .onFailure { launcherAppsCallback = null }
    }

    fun stopPackageChangeMonitoring() {
        packageChangeReceiver?.let { receiver ->
            packageChangeReceiver = null
            runCatching { context.unregisterReceiver(receiver) }
        }
        launcherAppsCallback?.let { callback ->
            launcherAppsCallback = null
            runCatching { launcherApps?.unregisterCallback(callback) }
        }
    }

    /**
     * Reads launchable apps on the device alongside their last used timestamp.
     * When requested, it also includes installed packages that do not expose a launcher activity.
     * Results are sorted by last used time (most recent first), then alphabetically by name.
     * Also saves the result to cache for instant loading next time.
     *
     * @param includeNonLaunchableApps Whether to include packages without a launch activity
     * @param includeArchivedApps Whether to include apps archived by the system (Android 15+)
     * @param launchCounts Map of package name to local launch count
     * @return Apps sorted by usage and name
     */
    suspend fun loadLaunchableApps(
        includeNonLaunchableApps: Boolean = false,
        includeArchivedApps: Boolean = true,
        launchCounts: Map<String, Int> = emptyMap(),
    ): List<AppInfo> {
        val sortedApps =
            AppCatalogLoadCoalescer.load(
                AppCatalogLoadCoalescer.LoadKey(includeNonLaunchableApps, includeArchivedApps, launchCounts),
            ) {
                buildLaunchableApps(includeNonLaunchableApps, includeArchivedApps, launchCounts)
            }
        appCatalogInvalidated = false
        appCache.clearCatalogInvalidation()
        return sortedApps
    }

    private fun buildLaunchableApps(
        includeNonLaunchableApps: Boolean,
        includeArchivedApps: Boolean,
        launchCounts: Map<String, Int>,
    ): List<AppInfo> {
        val startedAtElapsedMs = SystemClock.elapsedRealtime()
        val isEnglishLocale = isCurrentLocaleEnglish()
        val usageMap = queryUsageStatsMap()
        if (usageMap.isNotEmpty()) usageRefreshTracker.markFullRefresh(startedAtElapsedMs, System.currentTimeMillis())
        val usageLoadedAtElapsedMs = SystemClock.elapsedRealtime()
        val profileApps = queryLaunchableAppsFromAllProfiles()
        val installedPackages = queryInstalledPackages()
        val packageTimesByName = HashMap<String, PackageTimes>(installedPackages.size * 2)
        for (i in 0 until installedPackages.size) {
            val pkg = installedPackages[i]
            packageTimesByName[pkg.packageName] = PackageTimes(pkg.firstInstallTime, pkg.lastUpdateTime)
        }
        val launcherAppsQueriedAtElapsedMs = SystemClock.elapsedRealtime()
        val launcherEntryApps =
            if (profileApps.isNotEmpty()) {
                profileApps
                    .filter { includeArchivedApps || !isArchived(it.applicationInfo) }
                    .distinctBy { "${it.applicationInfo.packageName}_${UserHandleUtils.getIdentifier(it.user)}" }
                    .map { createAppInfo(it, usageMap, launchCounts, packageTimesByName, isEnglishLocale) }
            } else {
                queryLaunchableAppsLegacy()
                    .distinctBy { it.activityInfo.packageName }
                    .map { createAppInfo(it, usageMap, launchCounts, packageTimesByName, isEnglishLocale) }
            }
        val launchableApps =
            launcherEntryApps +
                InfoEntryApps.query(packageManager, launcherEntryApps.mapTo(HashSet()) { it.packageName })
                    .map { createAppInfo(it, usageMap, launchCounts, packageTimesByName, isEnglishLocale) }
        val appInfoCreatedAtElapsedMs = SystemClock.elapsedRealtime()
        val nonLaunchableApps =
            if (includeNonLaunchableApps) {
                val launchablePackageNames = launchableApps.mapTo(HashSet(launchableApps.size * 2)) { it.packageName }
                installedPackages
                    .asSequence()
                    .mapNotNull { it.applicationInfo }
                    .filter { it.packageName !in launchablePackageNames }
                    .map { createNonLaunchableAppInfo(it, usageMap, launchCounts, packageTimesByName, isEnglishLocale) }
                    .toList()
            } else {
                emptyList()
            }
        val nonLaunchableAppsLoadedAtElapsedMs = SystemClock.elapsedRealtime()
        val apps = launchableApps + nonLaunchableApps

        // LauncherApps can briefly return a removed package immediately after an uninstall.
        // Keep removal tombstones authoritative for this reconciliation so the stale entry is
        // never written back into the cache or returned to the UI.
        val removedAppKeys = appCache.removedAppKeys()
        val locale = Locale.getDefault()
        val sortedApps =
            filterRemovedApps(
                apps.map { it to it.appName.lowercase(locale) }
                    .sortedWith(compareByDescending<Pair<AppInfo, String>> { it.first.launchCount }.thenBy { it.second })
                    .map { it.first },
                removedAppKeys,
            )
        if (removedAppKeys.isNotEmpty() || !appCache.matchesPersistedApps(sortedApps)) {
            appCache.saveApps(sortedApps)
        }
        AppSearchPerformanceLogger.logTiming(
            event = "catalogRepositoryLoad",
            elapsedMs = SystemClock.elapsedRealtime() - startedAtElapsedMs,
            slowThresholdMs = 500L,
        ) {
            "usageStatsMs=${usageLoadedAtElapsedMs - startedAtElapsedMs} " +
                "launcherQueryMs=${launcherAppsQueriedAtElapsedMs - usageLoadedAtElapsedMs} " +
                "appInfoMs=${appInfoCreatedAtElapsedMs - launcherAppsQueriedAtElapsedMs} " +
                "nonLaunchableMs=${nonLaunchableAppsLoadedAtElapsedMs - appInfoCreatedAtElapsedMs} " +
                "cacheAndSortMs=${SystemClock.elapsedRealtime() - nonLaunchableAppsLoadedAtElapsedMs} " +
                "source=${if (profileApps.isNotEmpty()) "launcherApps" else "legacyIntent"} " +
                "launchable=${launchableApps.size} nonLaunchable=${nonLaunchableApps.size} " +
                "removed=${removedAppKeys.size}"
        }
        return sortedApps
    }

    /**
     * Returns all recently opened apps sorted by last used timestamp.
     */
    fun getRecentlyOpenedApps(apps: List<AppInfo>): List<AppInfo> {
        if (apps.isEmpty()) return emptyList()
        return apps.sortedByDescending { it.lastUsedTime }
    }

    fun refreshUsageMetadata(
        apps: List<AppInfo>,
        launchCounts: Map<String, Int>,
    ): List<AppInfo> {
        if (apps.isEmpty()) return apps

        val nowElapsedMs = SystemClock.elapsedRealtime()
        val nowWallMs = System.currentTimeMillis()
        if (!usageRefreshTracker.shouldRunFullRefresh(nowElapsedMs, nowWallMs)) {
            val lastUsedByPackage = usageRefreshTracker.readLastUsedSinceLastRefresh(nowWallMs)
            if (lastUsedByPackage != null) {
                val updatedApps = applyLastUsedTimes(apps, lastUsedByPackage)
                val removedAppKeys = appCache.removedAppKeys()
                if (updatedApps === apps && removedAppKeys.isEmpty()) return apps
                val availableApps = filterRemovedApps(updatedApps, removedAppKeys)
                appCache.saveApps(availableApps, catalogReconciled = false)
                return availableApps
            }
        }

        val usageMap = queryUsageStatsMap()
        if (usageMap.isEmpty()) return apps
        usageRefreshTracker.markFullRefresh(nowElapsedMs, nowWallMs)

        val refreshedApps =
            apps.map { app ->
                val stats = usageMap[app.packageName]
                app.copy(
                    lastUsedTime = stats?.lastTimeUsed ?: 0L,
                    totalTimeInForeground = stats?.totalTimeInForeground ?: 0L,
                    launchCount =
                        resolveLaunchCount(
                            usageStats = stats,
                            localLaunchCount = launchCounts[app.launchCountKey()] ?: app.launchCount,
                        ),
                )
            }
        val removedAppKeys = appCache.removedAppKeys()
        val availableApps = filterRemovedApps(refreshedApps, removedAppKeys)
        if (availableApps != apps || removedAppKeys.isNotEmpty()) {
            appCache.saveApps(availableApps, catalogReconciled = false)
        }
        return availableApps
    }

    /**
     * Returns apps installed within the provided time window, sorted by install time (newest first).
     */
    fun extractRecentlyInstalledApps(
        apps: List<AppInfo>,
        windowStartMillis: Long,
        windowEndMillis: Long,
    ): List<AppInfo> {
        if (apps.isEmpty()) return emptyList()
        return apps
            .filter { it.firstInstallTime in windowStartMillis until windowEndMillis }
            .sortedByDescending { it.firstInstallTime }
    }

    // ==================== Private Helpers ====================

    private fun queryLaunchableAppsFromAllProfiles(): List<LauncherActivityInfo> {
        val launcherApps = this.launcherApps ?: return emptyList()
        val userManager = this.userManager ?: return emptyList()

        val profiles = runCatching { userManager.userProfiles }.getOrNull() ?: return emptyList()

        // Private Space apps are listed only in their own All Apps section, never in the
        // persisted catalog.
        return profiles.filterNot { PrivateSpaceProfile.isPrivateProfile(context, it) }.flatMap { userHandle ->
            runCatching {
                launcherApps.getActivityList(null, userHandle)
            }.getOrNull().orEmpty()
        }
    }

    private fun isArchived(applicationInfo: ApplicationInfo): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && applicationInfo.isArchived

    private fun queryLaunchableAppsLegacy(): List<ResolveInfo> {
        val launcherIntent =
            Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        }
    }

    private fun queryInstalledPackages(): List<PackageInfo> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstalledPackages(PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())

    fun getCurrentPackageName(): String = context.packageName

    fun getDefaultLauncherPackageName(): String? {
        val homeIntent =
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
            }

        val resolveInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.resolveActivity(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }

        val packageName = resolveInfo?.activityInfo?.packageName
        return packageName?.takeIf { it.isNotBlank() && it != "android" }
    }

    private fun createAppInfo(
        info: LauncherActivityInfo,
        usageMap: Map<String, UsageStats>,
        launchCounts: Map<String, Int>,
        packageTimesByName: Map<String, PackageTimes>,
        isEnglishLocale: Boolean,
    ): AppInfo {
        val packageName = info.applicationInfo.packageName
        val userHandleId =
            runCatching {
                val id = UserHandleUtils.getIdentifier(info.user)
                if (id == currentUserHandleId) null else id
            }.getOrNull()
        val launchCountKey = if (userHandleId == null) packageName else "$packageName:$userHandleId"
        val label =
            runCatching { info.label?.toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: info.applicationInfo.nonLocalizedLabel
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: formatPackageNameAsLabel(packageName)
        val stats = usageMap[packageName]
        val lastUsedTime = stats?.lastTimeUsed ?: 0L
        val totalTimeInForeground = stats?.totalTimeInForeground ?: 0L
        val launchCount = resolveLaunchCount(stats, launchCounts[launchCountKey] ?: 0)
        val packageTimes = packageTimesByName[packageName] ?: readPackageTimes(packageName)
        // LauncherActivityInfo can still resolve the install time for a package that is only
        // installed in another profile, where the current user's lookup fails.
        val firstInstallTime = packageTimes?.firstInstallTime ?: info.firstInstallTime
        val lastUpdateTime = packageTimes?.lastUpdateTime ?: 0L
        val appInfo = info.applicationInfo
        val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val activityInfo = resolveActivityInfoForAliases(info, isEnglishLocale)

        return AppInfo(
            appName = label,
            packageName = packageName,
            lastUsedTime = lastUsedTime,
            totalTimeInForeground = totalTimeInForeground,
            launchCount = launchCount,
            firstInstallTime = firstInstallTime,
            isSystemApp = isSystemApp,
            searchAliases =
                resolveSearchAliases(
                    displayLabel = label,
                    packageName = packageName,
                    labelResourceIds = listOf(activityInfo?.labelRes ?: 0, appInfo.labelRes),
                    nonLocalizedLabels = listOf(activityInfo?.nonLocalizedLabel, appInfo.nonLocalizedLabel),
                    isEnglishLocale = isEnglishLocale,
                ),
            hasLaunchIntent = true,
            userHandleId = userHandleId,
            componentName = info.componentName.flattenToString(),
            lastUpdateTime = lastUpdateTime,
            isArchived = isArchived(appInfo),
            isSuspended = appInfo.flags and ApplicationInfo.FLAG_SUSPENDED != 0,
        )
    }

    private fun createAppInfo(
        resolveInfo: ResolveInfo,
        usageMap: Map<String, UsageStats>,
        launchCounts: Map<String, Int>,
        packageTimesByName: Map<String, PackageTimes>,
        isEnglishLocale: Boolean,
    ): AppInfo {
        val packageName = resolveInfo.activityInfo.packageName
        val launchCount = resolveLaunchCount(usageMap[packageName], launchCounts[packageName] ?: 0)
        val label = extractAppLabel(resolveInfo, packageName)
        val stats = usageMap[packageName]
        val lastUsedTime = stats?.lastTimeUsed ?: 0L
        val totalTimeInForeground = stats?.totalTimeInForeground ?: 0L
        val packageTimes = packageTimesByName[packageName] ?: readPackageTimes(packageName)
        val firstInstallTime = packageTimes?.firstInstallTime ?: 0L
        val lastUpdateTime = packageTimes?.lastUpdateTime ?: 0L
        val isSystemApp = (resolveInfo.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

        return AppInfo(
            appName = label,
            packageName = packageName,
            lastUsedTime = lastUsedTime,
            totalTimeInForeground = totalTimeInForeground,
            launchCount = launchCount,
            firstInstallTime = firstInstallTime,
            isSystemApp = isSystemApp,
            searchAliases =
                resolveSearchAliases(
                    displayLabel = label,
                    packageName = packageName,
                    labelResourceIds = listOf(resolveInfo.activityInfo.labelRes, resolveInfo.activityInfo.applicationInfo.labelRes),
                    nonLocalizedLabels = listOf(resolveInfo.activityInfo.nonLocalizedLabel, resolveInfo.activityInfo.applicationInfo.nonLocalizedLabel),
                    isEnglishLocale = isEnglishLocale,
                ),
            hasLaunchIntent = true,
            userHandleId = null,
            componentName = "${resolveInfo.activityInfo.packageName}/${resolveInfo.activityInfo.name}",
            lastUpdateTime = lastUpdateTime,
        )
    }

    private fun createNonLaunchableAppInfo(
        applicationInfo: ApplicationInfo,
        usageMap: Map<String, UsageStats>,
        launchCounts: Map<String, Int>,
        packageTimesByName: Map<String, PackageTimes>,
        isEnglishLocale: Boolean,
    ): AppInfo {
        val packageName = applicationInfo.packageName
        val label =
            runCatching { packageManager.getApplicationLabel(applicationInfo).toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: applicationInfo.nonLocalizedLabel
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: formatPackageNameAsLabel(packageName)
        val stats = usageMap[packageName]
        val lastUsedTime = stats?.lastTimeUsed ?: 0L
        val totalTimeInForeground = stats?.totalTimeInForeground ?: 0L
        val launchCount = resolveLaunchCount(stats, launchCounts[packageName] ?: 0)
        val packageTimes = packageTimesByName[packageName] ?: readPackageTimes(packageName)
        val firstInstallTime = packageTimes?.firstInstallTime ?: 0L
        val lastUpdateTime = packageTimes?.lastUpdateTime ?: 0L
        val isSystemApp = (applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

        return AppInfo(
            appName = label,
            packageName = packageName,
            lastUsedTime = lastUsedTime,
            totalTimeInForeground = totalTimeInForeground,
            launchCount = launchCount,
            firstInstallTime = firstInstallTime,
            isSystemApp = isSystemApp,
            searchAliases =
                resolveSearchAliases(
                    displayLabel = label,
                    packageName = packageName,
                    labelResourceIds = listOf(applicationInfo.labelRes),
                    nonLocalizedLabels = listOf(applicationInfo.nonLocalizedLabel),
                    isEnglishLocale = isEnglishLocale,
                ),
            hasLaunchIntent = false,
            userHandleId = null,
            componentName = null,
            lastUpdateTime = lastUpdateTime,
        )
    }

    private fun resolveLaunchCount(
        usageStats: UsageStats?,
        localLaunchCount: Int,
    ): Int {
        if (usageStats == null) return localLaunchCount
        val usageLaunchCount =
            runCatching {
                (AppLaunchCountGetter?.invoke(usageStats) as? Int) ?: 0
            }.getOrDefault(0)
        return if (usageLaunchCount > 0) usageLaunchCount else localLaunchCount
    }

    private fun extractAppLabel(
        resolveInfo: ResolveInfo,
        packageName: String,
    ): String =
        runCatching { resolveInfo.loadLabel(packageManager).toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: resolveInfo.activityInfo.nonLocalizedLabel
                ?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: resolveInfo.activityInfo.applicationInfo.nonLocalizedLabel
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: formatPackageNameAsLabel(packageName)

    private fun formatPackageNameAsLabel(packageName: String): String =
        packageName
            .substringAfterLast(".")
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }

    /**
     * Resolves a bounded set of alternate package-provided labels while rebuilding the catalog.
     * This keeps PackageManager and Resources work off the query path.
     */
    private fun resolveSearchAliases(
        displayLabel: String,
        packageName: String,
        labelResourceIds: List<Int>,
        nonLocalizedLabels: List<CharSequence?>,
        isEnglishLocale: Boolean,
    ): List<String> {
        if (isEnglishLocale && nonLocalizedLabels.all { it.isNullOrBlank() }) return emptyList()
        val displayKey = SearchTextNormalizer.normalizeForSearch(displayLabel)
        return buildList {
            // The visible label already comes from the current package resources. On an
            // English device, resolving the same resources again cannot add a useful alias.
            // Skipping it also avoids expensive package-resource work during catalog startup.
            if (!isEnglishLocale) {
                labelResourceIds
                    .asSequence()
                    .filter { it != 0 }
                    .distinct()
                    .mapNotNull { resolveEnglishLabel(packageName, it) }
                    .forEach(::add)
            }
            nonLocalizedLabels.forEach { label -> label?.toString()?.let(::add) }
        }
            .asSequence()
            .map(String::trim)
            .filter { it.isNotBlank() }
            .distinctBy(SearchTextNormalizer::normalizeForSearch)
            .filter { SearchTextNormalizer.normalizeForSearch(it) != displayKey }
            .take(MAX_SEARCH_ALIASES)
            .toList()
    }

    private fun isCurrentLocaleEnglish(): Boolean =
        context.resources.configuration.locales[0]?.language == Locale.ENGLISH.language

    private fun resolveEnglishLabel(
        packageName: String,
        labelResourceId: Int,
    ): String? =
        runCatching {
            val packageResources = packageManager.getResourcesForApplication(packageName)
            val englishConfiguration =
                Configuration(packageResources.configuration).apply {
                    setLocale(Locale.ENGLISH)
                }
            // Do not create a package Context here. Android parses an app's locale-config while
            // doing so, and malformed third-party manifests can make every label lookup slow.
            @Suppress("DEPRECATION")
            Resources(
                packageResources.assets,
                packageResources.displayMetrics,
                englishConfiguration,
            )
                .getText(labelResourceId)
                .toString()
                .takeIf { it.isNotBlank() }
        }.getOrNull()

    private fun queryUsageStatsMap(): Map<String, UsageStats> {
        val manager = usageStatsManager ?: return emptyMap()

        return runCatching {
            val endTime = System.currentTimeMillis()
            val startTime = endTime - TimeUnit.DAYS.toMillis(30)

            manager.queryAndAggregateUsageStats(
                startTime,
                endTime,
            )
        }.getOrDefault(emptyMap())
    }

    private class PackageTimes(
        val firstInstallTime: Long,
        val lastUpdateTime: Long,
    )

    /** Reads both install timestamps with a single PackageManager call. */
    private fun readPackageTimes(packageName: String): PackageTimes? =
        runCatching {
            val packageInfo =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.getPackageInfo(packageName, 0)
                }
            PackageTimes(packageInfo.firstInstallTime, packageInfo.lastUpdateTime)
        }.getOrNull()

    /**
     * The activity's own label resources only matter for aliases. On Android 12+ LauncherActivityInfo
     * already carries them; on older versions the extra lookup can only add an alias on a
     * non-English device, because an activity's non-localized label is already its display label.
     */
    private fun resolveActivityInfoForAliases(
        info: LauncherActivityInfo,
        isEnglishLocale: Boolean,
    ): ActivityInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return info.activityInfo
        if (isEnglishLocale) return null
        return runCatching {
            @Suppress("DEPRECATION")
            packageManager.getActivityInfo(info.componentName, 0)
        }.getOrNull()
    }

    companion object {
        private const val MAX_SEARCH_ALIASES = 2
        private const val DUPLICATE_PACKAGE_EVENT_WINDOW_MS = 1_000L

        private val AppLaunchCountGetter by lazy(LazyThreadSafetyMode.PUBLICATION) {
            runCatching { UsageStats::class.java.getMethod("getAppLaunchCount") }.getOrNull()
        }
    }
}
