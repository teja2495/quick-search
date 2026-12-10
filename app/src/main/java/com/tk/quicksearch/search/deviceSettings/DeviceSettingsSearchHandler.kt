package com.tk.quicksearch.search.deviceSettings

import android.content.Context
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.searchHistory.RecentSearchEntry
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import java.util.Locale

internal const val DEVICE_SETTINGS_RESULT_LIMIT = 25

data class DeviceSettingsSearchResults(
    val pinned: List<DeviceSetting>,
    val excluded: List<DeviceSetting>,
    val results: List<DeviceSetting>,
)

class DeviceSettingsSearchHandler(
    private val context: Context,
    private val repository: DeviceSettingsRepository,
    private val userPreferences: UserAppPreferences,
    private val showToastCallback: (Int) -> Unit,
    private val isLowRamDevice: Boolean = false,
) {
    private class CatalogSnapshot(
        val settings: List<DeviceSetting> = emptyList(),
        val sortedSettings: List<DeviceSetting> = emptyList(),
        val settingsById: Map<String, DeviceSetting> = emptyMap(),
        val preparedCatalog: List<PreparedDeviceSettingData> = emptyList(),
    )

    @Volatile private var catalog = CatalogSnapshot()
    private val loadLock = Any()
    private val searchTextCache = SearchTextCache()

    suspend fun loadShortcuts() {
        synchronized(loadLock) {
            publishCatalog(repository.loadShortcuts())
        }
    }

    /** Preloads the resolved settings catalog and prepared search index off the main thread. */
    fun prewarm() {
        ensureLoaded()
    }

    /**
     * Loads the catalog once (one PackageManager lookup per setting); callers racing at startup wait
     * for the first load instead of repeating it.
     */
    private fun ensureLoaded() {
        if (catalog.settings.isNotEmpty()) return
        synchronized(loadLock) {
            if (catalog.settings.isEmpty()) {
                publishCatalog(repository.loadShortcuts())
            }
        }
    }

    private fun publishCatalog(settings: List<DeviceSetting>) {
        val prepared = DeviceSettingsSearchAlgorithm.prepareCatalog(settings)
        val sorted = prepared.sortedBy { it.alphabeticalKey }.map { it.setting }
        val byId = HashMap<String, DeviceSetting>(settings.size)
        for (setting in settings) {
            byId[setting.id] = setting
        }
        catalog =
            CatalogSnapshot(
                settings = settings,
                sortedSettings = sorted,
                settingsById = byId,
                preparedCatalog = prepared,
            )
        searchTextCache.clear()
    }

    suspend fun getSettingsByIds(ids: Set<String>): Map<String, DeviceSetting> {
        if (ids.isEmpty()) return emptyMap()
        ensureLoaded()
        val byId = catalog.settingsById
        val result = LinkedHashMap<String, DeviceSetting>(ids.size)
        for (id in ids) {
            byId[id]?.let { result[id] = it }
        }
        return result
    }

    fun getAvailableSettings(): List<DeviceSetting> = catalog.sortedSettings

    suspend fun getPinnedAndExcludedOnly(): DeviceSettingsSearchResults {
        val pinnedIds = userPreferences.getPinnedSettingIds()
        val excludedIds = userPreferences.getExcludedSettingIds()
        // Nothing to look up: leave the catalog for post-home prewarm or the first settings query.
        if (pinnedIds.isEmpty() && excludedIds.isEmpty()) {
            return DeviceSettingsSearchResults(emptyList(), emptyList(), emptyList())
        }
        ensureLoaded()

        val settings = catalog.settings
        val pinned =
            settings
                .filter { pinnedIds.contains(it.id) && !excludedIds.contains(it.id) }
                .sortedByPinnedOrder(
                    order = userPreferences.getPinnedSettingOrder(),
                    fallbackSelector = { it.title.lowercase(Locale.getDefault()) },
                ) { it.id }
        val excluded =
            settings.filter { excludedIds.contains(it.id) }.sortedBy {
                it.title.lowercase(Locale.getDefault())
            }

        return DeviceSettingsSearchResults(pinned, excluded, emptyList())
    }

    fun getSettingsState(
        query: String,
        isSettingsSectionEnabled: Boolean,
    ): DeviceSettingsSearchResults {
        // Cache preference reads to avoid repeated SharedPreferences lookups
        val pinnedIds = userPreferences.getPinnedSettingIds()
        val excludedIds = userPreferences.getExcludedSettingIds()
        val settings = catalog.settings

        val pinned =
            settings
                .filter { pinnedIds.contains(it.id) && !excludedIds.contains(it.id) }
                .sortedByPinnedOrder(
                    order = userPreferences.getPinnedSettingOrder(),
                    fallbackSelector = { it.title.lowercase(Locale.getDefault()) },
                ) { it.id }
        val excluded =
            settings.filter { excludedIds.contains(it.id) }.sortedBy {
                it.title.lowercase(Locale.getDefault())
            }

        val results =
            if (query.isNotBlank() && isSettingsSectionEnabled) {
                val recencyIndex = userPreferences.getRecentResultRecencyIndex()
                searchSettingsInternal(
                    queryContext = SearchQueryContext.fromRawQuery(query),
                    excludedIds = excludedIds,
                    recentSettingScores = recencyIndex.settingScores,
                    settingOpenCounts = recencyIndex.settingOpenCounts,
                    secondaryRankingSignal = userPreferences.getSecondaryRankingSignal(),
                )
            } else {
                emptyList()
            }

        return DeviceSettingsSearchResults(pinned, excluded, results)
    }

    fun searchSettings(
        queryContext: SearchQueryContext,
        recentSettingScores: Map<String, Int> = getRecentSettingScores(),
        settingOpenCounts: Map<String, Int> = getSettingOpenCounts(),
        secondaryRankingSignal: com.tk.quicksearch.search.models.SecondaryRankingSignal =
            userPreferences.getSecondaryRankingSignal(),
        enableFuzzyMatching: Boolean = false,
        resultLimit: Int = DEVICE_SETTINGS_RESULT_LIMIT,
    ): List<DeviceSetting> {
        ensureLoaded()
        return searchSettingsInternal(
            queryContext = queryContext,
            excludedIds = userPreferences.getExcludedSettingIds(),
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            enableFuzzyMatching = enableFuzzyMatching,
            resultLimit = resultLimit,
        )
    }

    private fun searchSettingsInternal(
        queryContext: SearchQueryContext,
        excludedIds: Set<String>,
        recentSettingScores: Map<String, Int>,
        settingOpenCounts: Map<String, Int>,
        secondaryRankingSignal: com.tk.quicksearch.search.models.SecondaryRankingSignal,
        enableFuzzyMatching: Boolean = false,
        resultLimit: Int = DEVICE_SETTINGS_RESULT_LIMIT,
    ): List<DeviceSetting> {
        // Direct nickname matching already happens inside searchPrepared via nicknameCache;
        // matchingNicknameIds only needs trigger matches that wouldn't otherwise match title/nickname.
        val rawTriggerMatches =
            userPreferences.findSettingsWithMatchingTrigger(queryContext.normalizedQuery)
        val triggerMatches =
            if (rawTriggerMatches.isEmpty() || excludedIds.isEmpty()) {
                rawTriggerMatches
            } else {
                rawTriggerMatches.filterNotTo(HashSet(rawTriggerMatches.size)) { excludedIds.contains(it) }
            }

        val nicknameCache = userPreferences.getAllSettingNicknames()

        return DeviceSettingsSearchAlgorithm.searchPrepared(
            preparedCatalog = catalog.preparedCatalog,
            queryContext = queryContext,
            excludedIds = excludedIds,
            matchingNicknameIds = triggerMatches,
            nicknameCache = nicknameCache,
            recentSettingScores = recentSettingScores,
            settingOpenCounts = settingOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            resultLimit = resultLimit,
            enableFuzzyMatching = enableFuzzyMatching,
            isLowRamDevice = isLowRamDevice,
            textCache = searchTextCache,
        )
    }

    fun openSetting(setting: DeviceSetting) {
        userPreferences.addRecentItem(RecentSearchEntry.Setting(setting.id))
        runCatching {
            val intent = repository.buildIntent(setting)
            context.startActivity(intent)
        }.onFailure { showToastCallback(R.string.common_error_unable_to_open) }
    }

    private fun getRecentSettingScores(): Map<String, Int> =
        userPreferences.getRecentResultRecencyIndex().settingScores

    private fun getSettingOpenCounts(): Map<String, Int> =
        userPreferences.getRecentResultRecencyIndex().settingOpenCounts
}

private fun <T, K> List<T>.sortedByPinnedOrder(
    order: List<K>,
    fallbackSelector: (T) -> String,
    keySelector: (T) -> K,
): List<T> {
    val orderIndex = order.withIndex().associate { it.value to it.index }
    return sortedWith(
        compareBy<T> { orderIndex[keySelector(it)] ?: Int.MAX_VALUE }
            .thenBy(fallbackSelector),
    )
}
