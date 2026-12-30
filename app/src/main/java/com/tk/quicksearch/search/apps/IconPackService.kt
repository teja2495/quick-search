package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.folders.isFolderResult
import android.app.Application
import com.tk.quicksearch.search.core.IconPackInfo
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.widgets.utils.requestAppIconWidgetsRefresh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles icon pack selection and management operations.
 */
class IconPackService(
    private val application: Application,
    private val userPreferences: UserAppPreferences,
    private val scope: CoroutineScope,
    private val onStateUpdate: ((SearchUiState) -> SearchUiState) -> Unit,
) {
    var selectedIconPackPackage: String? = userPreferences.getSelectedIconPackPackage()
        private set

    var availableIconPacks: List<IconPackInfo> = emptyList()
        private set

    /** Re-reads the saved selection (e.g. after a backup import) and revalidates it. */
    fun reloadFromPreferences() {
        selectedIconPackPackage = userPreferences.getSelectedIconPackPackage()
        refreshIconPacks()
    }

    fun refreshIconPacks() {
        scope.launch(Dispatchers.IO) {
            val packs = IconPackManager.findInstalledIconPacks(application)
            val normalizedSelection =
                selectedIconPackPackage?.takeIf { pkg ->
                    packs.any { it.packageName == pkg }
                }

            if (normalizedSelection == null && selectedIconPackPackage != null) {
                userPreferences.setSelectedIconPackPackage(null)
                requestAppIconWidgetsRefresh(application)
            }

            selectedIconPackPackage = normalizedSelection
            availableIconPacks = packs
            onStateUpdate { state ->
                state.copy(
                    availableIconPacks = packs,
                    selectedIconPackPackage = normalizedSelection,
                )
            }
        }
    }

    /**
     * [onIconPackApplied] runs just before a newly selected pack (not the system icons) is shown, so
     * settings the pack should override change together with the icons.
     */
    fun setIconPackPackage(
        packageName: String?,
        visiblePackageNames: Collection<String> = emptyList(),
        onIconPackApplied: () -> Unit = {},
    ) {
        scope.launch(Dispatchers.IO) {
            val normalizedSelection =
                packageName?.takeIf { pkg ->
                    availableIconPacks.any { it.packageName == pkg }
                }

            if (selectedIconPackPackage == normalizedSelection) return@launch

            val iconOverridesToClear =
                findIconOverridesReplacedByPack(
                    iconPackPackage = normalizedSelection,
                    overriddenPackages = userPreferences.getAppIconOverridePackageNames(),
                ) { iconPackPackage, appPackage ->
                    IconPackManager.hasExplicitIcon(
                        context = application,
                        iconPackPackage = iconPackPackage,
                        targetPackage = appPackage,
                    )
                }

            if (iconOverridesToClear.isNotEmpty()) {
                userPreferences.clearAppIconOverrides(iconOverridesToClear)
                invalidateAppIconCache()
            }

            val packagesToPrefetch =
                visiblePackageNames
                    .asSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .toList()

            if (packagesToPrefetch.isNotEmpty()) {
                prefetchAppIcons(
                    context = application,
                    packageNames = packagesToPrefetch,
                    iconPackPackage = normalizedSelection,
                    maxCount = packagesToPrefetch.size.coerceAtMost(30),
                    // Applying a pack turns the forced shape off; going back to system icons keeps it.
                    forceCircularMask =
                        normalizedSelection == null &&
                            userPreferences.getAppIconShape() == AppIconShape.CIRCLE,
                )
            }

            selectedIconPackPackage = normalizedSelection
            userPreferences.setSelectedIconPackPackage(normalizedSelection)
            if (normalizedSelection != null) onIconPackApplied()
            requestAppIconWidgetsRefresh(application)

            onStateUpdate { state ->
                state.copy(selectedIconPackPackage = normalizedSelection)
            }
        }
    }

    fun resetAllAppIconsToDefault() {
        scope.launch(Dispatchers.IO) {
            val overriddenPackages = userPreferences.getAppIconOverridePackageNames()
            if (overriddenPackages.isNotEmpty()) {
                userPreferences.clearAppIconOverrides(overriddenPackages)
            }

            val alreadyUsingSystemIcons = selectedIconPackPackage == null
            if (!alreadyUsingSystemIcons) {
                selectedIconPackPackage = null
                userPreferences.setSelectedIconPackPackage(null)
            }

            if (!alreadyUsingSystemIcons || overriddenPackages.isNotEmpty()) {
                invalidateAppIconCache()
                requestAppIconWidgetsRefresh(application)
            }

            onStateUpdate { state ->
                state.copy(selectedIconPackPackage = null)
            }
        }
    }

    private var searchResultIconPrefetchJob: kotlinx.coroutines.Job? = null

    fun prefetchSearchResultIcons(
        searchResults: List<com.tk.quicksearch.search.models.AppInfo>,
    ) {
        searchResultIconPrefetchJob?.cancel()
        if (searchResults.isEmpty()) return
        val requests = searchResults.filterNot { it.isFolderResult() }.map { AppIconRequest(it.packageName, it.userHandleId) }
        val iconPack = selectedIconPackPackage
        searchResultIconPrefetchJob =
            scope.launch(Dispatchers.IO) {
                prefetchAppIconRequests(
                    context = application,
                    requests = requests,
                    iconPackPackage = iconPack,
                    maxCount = requests.size.coerceAtMost(15),
                    forceCircularMask = userPreferences.getAppIconShape() == AppIconShape.CIRCLE,
                    parallelism = 4,
                )
            }
    }

    fun prefetchTopCatalogAppIcons(
        apps: List<com.tk.quicksearch.search.models.AppInfo>,
        maxCount: Int = 30,
    ) {
        if (apps.isEmpty() || maxCount <= 0) return
        val requests =
            apps
                .asSequence()
                .filter { it.hasLaunchIntent && !it.isArchived }
                .take(maxCount)
                .map { AppIconRequest(it.packageName, it.userHandleId) }
                .toList()
        if (requests.isEmpty()) return
        val iconPack = selectedIconPackPackage
        scope.launch(Dispatchers.IO) {
            prefetchAppIconRequests(
                context = application,
                requests = requests,
                iconPackPackage = iconPack,
                maxCount = requests.size,
                forceCircularMask = userPreferences.getAppIconShape() == AppIconShape.CIRCLE,
                parallelism = 2,
            )
        }
    }

    fun prefetchVisibleAppIcons(
        pinnedApps: List<com.tk.quicksearch.search.models.AppInfo>,
        recents: List<com.tk.quicksearch.search.models.AppInfo>,
        searchResults: List<com.tk.quicksearch.search.models.AppInfo>,
        forceCircularMask: Boolean,
    ) {
        val iconPack = selectedIconPackPackage ?: return
        // Same cache-key inputs as the grid's rememberAppIcon (shape, work profile), or nothing hits.
        val requests =
            (pinnedApps + recents + searchResults.take(10)) // 10 is default GRID_ITEM_COUNT
                .filterNot { it.isFolderResult() }
                .map { AppIconRequest(it.packageName, it.userHandleId) }
        if (requests.isEmpty()) return

        scope.launch(Dispatchers.IO) {
            prefetchAppIconRequests(
                context = application,
                requests = requests,
                iconPackPackage = iconPack,
                maxCount = 30,
                forceCircularMask = forceCircularMask,
            )
        }
    }
}

internal fun findIconOverridesReplacedByPack(
    iconPackPackage: String?,
    overriddenPackages: Set<String>,
    hasExplicitIcon: (iconPackPackage: String, appPackage: String) -> Boolean,
): Set<String> {
    if (iconPackPackage == null || overriddenPackages.isEmpty()) return emptySet()

    return overriddenPackages.filterTo(mutableSetOf()) { appPackage ->
        hasExplicitIcon(iconPackPackage, appPackage)
    }
}
