package com.tk.quicksearch.search.appShortcuts

import com.tk.quicksearch.search.data.appShortcutRepository.AppShortcutRepository
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.isShortcutDisabled
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.appShortcutRepository.isUserCreatedShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.removeSystemShortcutsForPackage
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutDisplayName
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import java.util.Locale

private const val MIN_QUERY_LENGTH = 2
internal const val APP_SHORTCUT_RESULT_LIMIT = 25
private const val CHROME_PACKAGE = "com.android.chrome"
private const val BRAVE_PACKAGE = "com.brave.browser"

data class AppShortcutSearchResults(
    val pinned: List<StaticShortcut>,
    val excluded: List<StaticShortcut>,
    val results: List<StaticShortcut>,
)

class AppShortcutSearchHandler(
    private val repository: AppShortcutRepository,
    private val userPreferences: UserAppPreferences,
    private val isLowRamDevice: Boolean = false,
    private val isDefaultHomeApp: () -> Boolean = { false },
) {
    private class CatalogSnapshot(
        val shortcuts: List<StaticShortcut>,
        val prepared: Array<PreparedAppShortcutData>,
        val localeTag: String,
    ) {
        companion object {
            val EMPTY = CatalogSnapshot(emptyList(), emptyArray(), "")
        }
    }

    // Written on IO, read on Main and Default.
    @Volatile
    private var catalogSnapshot: CatalogSnapshot = CatalogSnapshot.EMPTY

    @Volatile
    private var hasRefreshedFromSystem = false
    private val searchTextCache = SearchTextCache()
    private val searchMatcher = CachedSearchMatcher(searchTextCache)
    private val combinedFieldsCache = AppShortcutCombinedFieldsCache()
    private val catalogLock = Any()

    private val currentShortcuts: List<StaticShortcut>
        get() = catalogSnapshot.shortcuts

    fun getAvailableShortcuts(): List<StaticShortcut> = mergeIconOverrides(currentShortcuts)

    /**
     * True when a load is still worth starting: nothing is in memory and no system refresh has
     * finished yet. Cheap enough for every keystroke, unlike [getAvailableShortcuts].
     */
    fun needsInitialLoad(): Boolean = currentShortcuts.isEmpty() && !hasRefreshedFromSystem

    /** True once shortcuts have been loaded into memory from cache or system. */
    fun hasLoadedShortcuts(): Boolean = currentShortcuts.isNotEmpty()

    /** Keys of the shortcuts from the last system refresh, or null until one has finished. */
    fun refreshedShortcutKeysOrNull(): Set<String>? =
        if (hasRefreshedFromSystem) {
            val prepared = catalogSnapshot.prepared
            HashSet<String>(prepared.size * 2).apply {
                for (entry in prepared) add(entry.key)
            }
        } else {
            null
        }

    fun removeUnavailablePackage(packageName: String): Boolean {
        repository.markPackageUnavailable(packageName)
        synchronized(catalogLock) {
            val current = catalogSnapshot
            val updated = removeSystemShortcutsForPackage(current.shortcuts, packageName)
            if (updated.size == current.shortcuts.size) return false
            val updatedPrepared =
                if (current.prepared.size == current.shortcuts.size) {
                    current.prepared
                        .filterNot { it.shortcut.packageName == packageName && !isUserCreatedShortcut(it.shortcut) }
                        .toTypedArray()
                } else {
                    PreparedAppShortcutData.buildAlignedCatalog(updated, searchTextCache)
                }
            catalogSnapshot = CatalogSnapshot(updated, updatedPrepared, current.localeTag)
            return true
        }
    }

    fun markPackageAvailable(packageName: String) {
        repository.markPackageAvailable(packageName)
    }

    suspend fun loadCachedShortcutsOnly(): Boolean {
        val cached = repository.loadCachedShortcuts() ?: return false
        updateCatalog(normalizeShortcuts(cached))
        return true
    }

    suspend fun refreshShortcutsFromSystem(): Boolean {
        val loaded = runCatching { repository.loadStaticShortcuts() }.getOrNull() ?: return false
        updateCatalog(normalizeShortcuts(loaded))
        hasRefreshedFromSystem = true
        return true
    }

    suspend fun getShortcutsByKeys(keys: Set<String>): Map<String, StaticShortcut> {
        if (keys.isEmpty()) return emptyMap()
        // Only the cache here: a full system scan belongs to the guarded startup/refresh load.
        if (currentShortcuts.isEmpty()) {
            loadCachedShortcutsOnly()
        }
        val disabledIds = userPreferences.getDisabledAppShortcutIds()
        val snapshot = catalogSnapshot
        val raw = LinkedHashMap<String, StaticShortcut>(minOf(keys.size, snapshot.shortcuts.size))
        for (entry in snapshot.prepared) {
            if (keys.contains(entry.key) &&
                !disabledIds.contains(entry.key) &&
                !disabledIds.contains(entry.allAppKey)
            ) {
                raw[entry.key] = entry.shortcut
            }
        }
        return mergeIconOverridesByKey(raw)
    }

    suspend fun getPinnedAndExcludedOnly(): AppShortcutSearchResults {
        if (currentShortcuts.isEmpty()) {
            val cached = repository.loadCachedShortcuts()
            if (cached != null) {
                updateCatalog(normalizeShortcuts(cached))
            }
        }

        val pinnedIds = userPreferences.getPinnedAppShortcutIds()
        val excludedIds = userPreferences.getExcludedAppShortcutIds()
        val disabledIds = userPreferences.getDisabledAppShortcutIds()
        val snapshot = catalogSnapshot

        val pinned =
            buildPinnedList(
                snapshot = snapshot,
                pinnedIds = pinnedIds,
                excludedIds = excludedIds,
                disabledIds = disabledIds,
            )

        val excluded = buildExcludedList(snapshot = snapshot, excludedIds = excludedIds)

        return AppShortcutSearchResults(
            mergeIconOverrides(pinned),
            mergeIconOverrides(excluded),
            emptyList(),
        )
    }

    fun getShortcutsState(
        query: String,
        isSectionEnabled: Boolean,
    ): AppShortcutSearchResults {
        val pinnedIds = userPreferences.getPinnedAppShortcutIds()
        val excludedIds = userPreferences.getExcludedAppShortcutIds()
        val disabledIds = userPreferences.getDisabledAppShortcutIds()
        val snapshot = catalogSnapshot

        val pinned =
            buildPinnedList(
                snapshot = snapshot,
                pinnedIds = pinnedIds,
                excludedIds = excludedIds,
                disabledIds = disabledIds,
            )

        val excluded = buildExcludedList(snapshot = snapshot, excludedIds = excludedIds)

        val results =
            if (query.isNotBlank() && isSectionEnabled) {
                val recencyIndex = userPreferences.getRecentResultRecencyIndex()
                searchShortcutsInternal(
                    snapshot = snapshot,
                    queryContext = SearchQueryContext.fromRawQuery(query),
                    excludedIds = excludedIds,
                    disabledIds = disabledIds,
                    recentShortcutScores = recencyIndex.appShortcutScores,
                    shortcutOpenCounts = recencyIndex.appShortcutOpenCounts,
                    secondaryRankingSignal = userPreferences.getSecondaryRankingSignal(),
                )
            } else {
                emptyList()
            }

        return AppShortcutSearchResults(
            mergeIconOverrides(pinned),
            mergeIconOverrides(excluded),
            results,
        )
    }

    fun searchShortcuts(
        queryContext: SearchQueryContext,
        recentShortcutScores: Map<String, Int> = getRecentShortcutScores(),
        shortcutOpenCounts: Map<String, Int> = getShortcutOpenCounts(),
        secondaryRankingSignal: com.tk.quicksearch.search.models.SecondaryRankingSignal =
            userPreferences.getSecondaryRankingSignal(),
        enableFuzzyMatching: Boolean = false,
        resultLimit: Int = APP_SHORTCUT_RESULT_LIMIT,
        ensureActive: () -> Unit = {},
    ): List<StaticShortcut> =
        searchShortcutsInternal(
            snapshot = catalogSnapshot,
            queryContext = queryContext,
            excludedIds = userPreferences.getExcludedAppShortcutIds(),
            disabledIds = userPreferences.getDisabledAppShortcutIds(),
            recentShortcutScores = recentShortcutScores,
            shortcutOpenCounts = shortcutOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            enableFuzzyMatching = enableFuzzyMatching,
            resultLimit = resultLimit,
            ensureActive = ensureActive,
        )

    private fun searchShortcutsInternal(
        snapshot: CatalogSnapshot,
        queryContext: SearchQueryContext,
        excludedIds: Set<String>,
        disabledIds: Set<String>,
        recentShortcutScores: Map<String, Int>,
        shortcutOpenCounts: Map<String, Int>,
        secondaryRankingSignal: com.tk.quicksearch.search.models.SecondaryRankingSignal,
        enableFuzzyMatching: Boolean = false,
        resultLimit: Int = APP_SHORTCUT_RESULT_LIMIT,
        ensureActive: () -> Unit = {},
    ): List<StaticShortcut> =
        mergeIconOverrides(
            AppShortcutSearchAlgorithm.search(
                fullList = snapshot.shortcuts,
                queryContext = queryContext,
                excludedIds = excludedIds,
                disabledIds = disabledIds,
                shortcutNicknames = userPreferences.getAllAppShortcutNicknames(),
                recentShortcutScores = recentShortcutScores,
                shortcutOpenCounts = shortcutOpenCounts,
                secondaryRankingSignal = secondaryRankingSignal,
                resultLimit = resultLimit,
                enableFuzzyMatching = enableFuzzyMatching,
                isLowRamDevice = isLowRamDevice,
                matcher = searchMatcher,
                textCache = searchTextCache,
                combinedFieldsCache = combinedFieldsCache,
                alignedPreparedData = snapshot.prepared,
                ensureActive = ensureActive,
            ),
        )

    private fun updateCatalog(normalized: List<StaticShortcut>) {
        val locale = Locale.getDefault()
        val localeTag = locale.toLanguageTag()
        synchronized(catalogLock) {
            val previous = catalogSnapshot
            if (previous.localeTag == localeTag && hasSameSearchCatalog(previous.shortcuts, normalized)) {
                val refreshedPrepared =
                    Array(normalized.size) { index ->
                        previous.prepared[index].withUpdatedShortcut(normalized[index])
                    }
                catalogSnapshot = CatalogSnapshot(normalized, refreshedPrepared, localeTag)
                return
            }
            searchTextCache.clear()
            combinedFieldsCache.clear()
            val prepared = PreparedAppShortcutData.buildAlignedCatalog(normalized, searchTextCache, locale)
            catalogSnapshot = CatalogSnapshot(normalized, prepared, localeTag)
        }
    }

    private fun hasSameSearchCatalog(
        previous: List<StaticShortcut>,
        updated: List<StaticShortcut>,
    ): Boolean {
        if (previous.size != updated.size) return false
        for (index in previous.indices) {
            val a = previous[index]
            val b = updated[index]
            if (a.packageName != b.packageName ||
                a.id != b.id ||
                a.appLabel != b.appLabel ||
                a.shortLabel != b.shortLabel ||
                a.longLabel != b.longLabel ||
                a.enabled != b.enabled
            ) {
                return false
            }
        }
        return true
    }

    private fun buildPinnedList(
        snapshot: CatalogSnapshot,
        pinnedIds: Set<String>,
        excludedIds: Set<String>,
        disabledIds: Set<String>,
    ): List<StaticShortcut> {
        if (pinnedIds.isEmpty() || snapshot.prepared.isEmpty()) return emptyList()
        val pinnedEntries = ArrayList<PreparedAppShortcutData>(minOf(pinnedIds.size, snapshot.prepared.size))
        for (entry in snapshot.prepared) {
            if (pinnedIds.contains(entry.key) &&
                !excludedIds.contains(entry.key) &&
                !disabledIds.contains(entry.key) &&
                !disabledIds.contains(entry.allAppKey)
            ) {
                pinnedEntries.add(entry)
            }
        }
        if (pinnedEntries.size <= 1) return pinnedEntries.map { it.shortcut }
        val order = userPreferences.getPinnedAppShortcutOrder()
        val orderIndex =
            if (order.isEmpty()) {
                emptyMap()
            } else {
                HashMap<String, Int>(order.size * 2).apply {
                    order.forEachIndexed { index, id -> put(id, index) }
                }
            }
        pinnedEntries.sortWith(
            compareBy<PreparedAppShortcutData> { orderIndex[it.key] ?: Int.MAX_VALUE }
                .thenBy { it.alphabeticalKey },
        )
        return pinnedEntries.map { it.shortcut }
    }

    private fun buildExcludedList(
        snapshot: CatalogSnapshot,
        excludedIds: Set<String>,
    ): List<StaticShortcut> {
        if (excludedIds.isEmpty() || snapshot.prepared.isEmpty()) return emptyList()
        val excludedEntries = ArrayList<PreparedAppShortcutData>(minOf(excludedIds.size, snapshot.prepared.size))
        for (entry in snapshot.prepared) {
            if (excludedIds.contains(entry.key)) {
                excludedEntries.add(entry)
            }
        }
        if (excludedEntries.size > 1) {
            excludedEntries.sortBy { it.alphabeticalKey }
        }
        return excludedEntries.map { it.shortcut }
    }

    private fun mergeIconOverrides(shortcuts: List<StaticShortcut>): List<StaticShortcut> {
        if (shortcuts.isEmpty()) return shortcuts
        val overrides = userPreferences.getAllAppShortcutIconOverrides()
        if (overrides.isEmpty()) return shortcuts
        var copied: ArrayList<StaticShortcut>? = null
        for (index in shortcuts.indices) {
            val shortcut = shortcuts[index]
            val overrideIcon =
                if (isUserCreatedShortcut(shortcut)) null else overrides[shortcutKey(shortcut)]
            if (overrideIcon != null) {
                if (copied == null) {
                    copied = ArrayList(shortcuts.size)
                    for (j in 0 until index) copied.add(shortcuts[j])
                }
                copied.add(shortcut.copy(iconBase64 = overrideIcon))
            } else {
                copied?.add(shortcut)
            }
        }
        return copied ?: shortcuts
    }

    private fun mergeIconOverridesByKey(map: Map<String, StaticShortcut>): Map<String, StaticShortcut> {
        val overrides = userPreferences.getAllAppShortcutIconOverrides()
        if (overrides.isEmpty() || map.isEmpty()) return map
        return map.mapValues { (key, shortcut) ->
            val overrideIcon = overrides[key] ?: return@mapValues shortcut
            if (isUserCreatedShortcut(shortcut)) shortcut else shortcut.copy(iconBase64 = overrideIcon)
        }
    }

    private fun getRecentShortcutScores(): Map<String, Int> =
        userPreferences.getRecentResultRecencyIndex().appShortcutScores

    private fun getShortcutOpenCounts(): Map<String, Int> =
        userPreferences.getRecentResultRecencyIndex().appShortcutOpenCounts

    private fun normalizeShortcuts(shortcuts: List<StaticShortcut>): List<StaticShortcut> {
        // Chrome/Brave shortcuts are only reliable when served by LauncherApps as the default Home app.
        val hideBrowserShortcuts = !isDefaultHomeApp()
        return shortcuts
            .filterNot {
                hideBrowserShortcuts &&
                    (it.packageName == CHROME_PACKAGE || it.packageName == BRAVE_PACKAGE) &&
                    !isUserCreatedShortcut(it)
            }.distinctBy { shortcutKey(it) }
    }
}
