package com.tk.quicksearch.searchEngines

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.BrowserApp
import com.tk.quicksearch.search.core.CustomSearchEngine
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.util.PackageConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Handles search engine configuration and management. */
class SearchEngineManager(
    private val context: Context,
    private val userPreferences: UserAppPreferences,
    private val scope: CoroutineScope,
    private val onStateUpdate: ((SearchUiState) -> SearchUiState) -> Unit,
) {
    companion object {
        private val EXCLUDED_BROWSER_PACKAGES = setOf(PackageConstants.COINBASE_PACKAGE)
    }

    var searchTargetsOrder: List<SearchTarget> = emptyList()
        private set

    var disabledSearchTargetIds: Set<String> = emptySet()
        private set

    var isSearchEngineCompactMode: Boolean = false
        private set

    var searchEngineCompactRowCount: Int = 1
        private set

    private var customSearchEngines: List<CustomSearchEngine> = emptyList()

    private val mutationMutex = Mutex()

    var defaultBrowserPackage: String? = null
        private set

    private var isInitialized = false

    private fun loadFromPreferences(quickAnswerAvailable: Boolean = userPreferences.isQuickAnswerAvailable()) {
        val availableEngines = getAvailableEngines(quickAnswerAvailable)
        val availableBrowsers = loadInstalledBrowsers()
        val resolvedPackage = defaultBrowserPackage
        onStateUpdate { it.copy(defaultBrowserPackage = resolvedPackage) }
        customSearchEngines = userPreferences.getCustomSearchEngines()
        resetMissingCustomEngineBrowsers()
        val savedOrder = userPreferences.getSearchEngineOrder()
        searchTargetsOrder =
            loadSearchTargetsOrder(
                savedOrder = savedOrder,
                availableEngines = availableEngines,
                availableBrowsers = availableBrowsers,
                customEngines = customSearchEngines,
                quickAnswerAvailable = quickAnswerAvailable,
            )
        disabledSearchTargetIds =
            loadDisabledSearchTargetIds(
                savedOrder,
                availableEngines,
                availableBrowsers,
                customSearchEngines,
                quickAnswerAvailable,
            )
        isSearchEngineCompactMode = userPreferences.isSearchEngineCompactMode()
        searchEngineCompactRowCount = userPreferences.getSearchEngineCompactRowCount()
    }

    suspend fun ensureInitialized(quickAnswerAvailable: Boolean? = null) = mutationMutex.withLock {
        ensureInitializedLocked(quickAnswerAvailable)
    }

    private fun ensureInitializedLocked(quickAnswerAvailable: Boolean? = null) {
        if (!isInitialized) {
            loadFromPreferences(quickAnswerAvailable ?: userPreferences.isQuickAnswerAvailable())
            isInitialized = true
        }
    }

    suspend fun reloadFromPreferences() = mutationMutex.withLock {
        loadFromPreferences()
        isInitialized = true
    }

    fun getEnabledSearchTargets(): List<SearchTarget> = searchTargetsOrder.filter { it.getId() !in disabledSearchTargetIds }

    fun setSearchTargetEnabled(
        target: SearchTarget,
        enabled: Boolean,
    ) {
        scope.launch(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()
                if (target is SearchTarget.Engine &&
                    target.engine == SearchEngine.DIRECT_SEARCH &&
                    enabled
                ) {
                    val quickAnswerAvailable = userPreferences.isQuickAnswerAvailable()
                    if (!quickAnswerAvailable) {
                        return@withLock
                    }
                }

                val disabled = disabledSearchTargetIds.toMutableSet()
                val id = target.getId()
                if (enabled) {
                    disabled.remove(id)
                } else {
                    disabled.add(id)
                }
                disabledSearchTargetIds = disabled

                val hasEnabledTargets = searchTargetsOrder.any { it.getId() !in disabledSearchTargetIds }
                if (!hasEnabledTargets && isSearchEngineCompactMode) {
                    isSearchEngineCompactMode = false
                    userPreferences.setSearchEngineCompactMode(false)
                }

                userPreferences.setDisabledSearchEngines(disabledSearchTargetIds)
                onStateUpdate { state ->
                    state.copy(
                        disabledSearchTargetIds = disabledSearchTargetIds,
                        isSearchEngineCompactMode = isSearchEngineCompactMode,
                        searchEngineCompactRowCount = searchEngineCompactRowCount,
                    )
                }
            }
        }
    }

    fun reorderSearchTargets(newOrder: List<SearchTarget>) {
        scope.launch(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()
                searchTargetsOrder = newOrder
                userPreferences.setSearchEngineOrder(newOrder.map { it.getId() })
                onStateUpdate { state -> state.copy(searchTargetsOrder = searchTargetsOrder) }
            }
        }
    }

    fun addCustomSearchEngine(
        name: String,
        normalizedTemplate: String,
        faviconBase64: String,
        browserPackage: String? = null,
    ) {
        scope.launch(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()
                val trimmedName = name.trim()
                if (trimmedName.isBlank()) return@withLock
                val resolvedFavicon =
                    faviconBase64.ifBlank {
                        fetchFaviconAsBase64(normalizedTemplate).orEmpty()
                    }

                val customEngine =
                    createCustomSearchEngine(
                        context = context,
                        name = trimmedName,
                        normalizedTemplate = normalizedTemplate,
                        faviconBase64 = resolvedFavicon.ifBlank { null },
                    )?.copy(browserPackage = browserPackage) ?: return@withLock

                if (customSearchEngines.any { it.id == customEngine.id }) {
                    return@withLock
                }

                customSearchEngines = customSearchEngines + customEngine
                userPreferences.setCustomSearchEngines(customSearchEngines)

                val newTarget = SearchTarget.Custom(customEngine)
                searchTargetsOrder = insertCustomTarget(searchTargetsOrder, newTarget)
                disabledSearchTargetIds = disabledSearchTargetIds - newTarget.getId()

                userPreferences.setSearchEngineOrder(searchTargetsOrder.map { it.getId() })
                userPreferences.setDisabledSearchEngines(disabledSearchTargetIds)

                onStateUpdate { state ->
                    state.copy(
                        searchTargetsOrder = searchTargetsOrder,
                        disabledSearchTargetIds = disabledSearchTargetIds,
                    )
                }
            }
        }
    }

    fun updateCustomSearchEngine(
        customId: String,
        name: String,
        urlTemplateInput: String,
        faviconBase64: String?,
        browserPackage: String? = null,
    ) {
        scope.launch(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()

                val trimmedName = name.trim()
                if (trimmedName.isBlank()) return@withLock

                val validated = validateCustomSearchTemplate(urlTemplateInput)
                val normalizedTemplate =
                    (validated as? CustomSearchTemplateValidation.Valid)?.normalizedTemplate
                        ?: return@withLock

                val existing = customSearchEngines.firstOrNull { it.id == customId } ?: return@withLock
                val updated =
                    existing.copy(
                        name = trimmedName,
                        urlTemplate = normalizedTemplate,
                        faviconBase64 = faviconBase64,
                        browserPackage = browserPackage,
                        browserReset = false,
                    )

                customSearchEngines =
                    customSearchEngines.map { custom ->
                        if (custom.id == customId) {
                            updated
                        } else {
                            custom
                        }
                    }
                userPreferences.setCustomSearchEngines(customSearchEngines)

                searchTargetsOrder =
                    searchTargetsOrder.map { target ->
                        if (target is SearchTarget.Custom && target.custom.id == customId) {
                            SearchTarget.Custom(updated)
                        } else {
                            target
                        }
                    }
                userPreferences.setSearchEngineOrder(searchTargetsOrder.map { it.getId() })

                onStateUpdate { state ->
                    state.copy(
                        searchTargetsOrder = searchTargetsOrder,
                    )
                }
            }
        }
    }

    fun deleteCustomSearchEngine(customId: String) {
        scope.launch(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()
                val targetId = "$CUSTOM_ID_PREFIX$customId"

                customSearchEngines = customSearchEngines.filterNot { it.id == customId }
                userPreferences.setCustomSearchEngines(customSearchEngines)

                searchTargetsOrder = searchTargetsOrder.filterNot { it.getId() == targetId }
                disabledSearchTargetIds = disabledSearchTargetIds - targetId

                userPreferences.setSearchEngineOrder(searchTargetsOrder.map { it.getId() })
                userPreferences.setDisabledSearchEngines(disabledSearchTargetIds)

                onStateUpdate { state ->
                    state.copy(
                        searchTargetsOrder = searchTargetsOrder,
                        disabledSearchTargetIds = disabledSearchTargetIds,
                    )
                }
            }
        }
    }

    fun setSearchEngineCompactMode(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()
                val hasEnabledTargets = searchTargetsOrder.any { it.getId() !in disabledSearchTargetIds }
                val resolvedEnabled = if (enabled && !hasEnabledTargets) false else enabled
                isSearchEngineCompactMode = resolvedEnabled
                userPreferences.setSearchEngineCompactMode(resolvedEnabled)
                onStateUpdate { state ->
                    state.copy(
                        isSearchEngineCompactMode = isSearchEngineCompactMode,
                    )
                }
            }
        }
    }

    fun setSearchEngineCompactRowCount(rowCount: Int) {
        scope.launch(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()
                val resolvedRowCount = rowCount.coerceIn(1, 2)
                searchEngineCompactRowCount = resolvedRowCount
                userPreferences.setSearchEngineCompactRowCount(resolvedRowCount)
                onStateUpdate { state ->
                    state.copy(searchEngineCompactRowCount = searchEngineCompactRowCount)
                }
            }
        }
    }

    suspend fun updateSearchTargetsForQuickAnswerAvailability(quickAnswerAvailable: Boolean) = mutationMutex.withLock {
        ensureInitializedLocked()
        val updatedOrder = applyQuickAnswerAvailability(searchTargetsOrder, quickAnswerAvailable)
        searchTargetsOrder = updatedOrder
        if (!quickAnswerAvailable) {
            disabledSearchTargetIds =
                disabledSearchTargetIds
                    .filterNot { it == SearchEngine.DIRECT_SEARCH.name }
                    .toSet()
        }
        userPreferences.setSearchEngineOrder(searchTargetsOrder.map { it.getId() })
        userPreferences.setDisabledSearchEngines(disabledSearchTargetIds)
        onStateUpdate { state ->
            state.copy(
                searchTargetsOrder = searchTargetsOrder,
                disabledSearchTargetIds = disabledSearchTargetIds,
            )
        }
    }

    fun refreshBrowserTargets() {
        scope.launch(Dispatchers.IO) { refreshBrowserTargetsNow() }
    }

    /**
     * Re-checks installed browsers and install-only search engines (for example YouTube), and
     * returns once the updated search targets are published.
     */
    suspend fun refreshBrowserTargetsNow() {
        withContext(Dispatchers.IO) {
            mutationMutex.withLock {
                ensureInitializedLocked()
                val quickAnswerAvailable = userPreferences.isQuickAnswerAvailable()
                val availableEngines = getAvailableEngines(quickAnswerAvailable)
                val availableEngineNames = availableEngines.map { it.name }.toSet()
                val availableBrowsers = loadInstalledBrowsers()
                val resolvedPackage = defaultBrowserPackage
                onStateUpdate { it.copy(defaultBrowserPackage = resolvedPackage) }
                val existingBrowserIds =
                    searchTargetsOrder
                        .filterIsInstance<SearchTarget.Browser>()
                        .map { buildBrowserId(it.app.packageName) }
                        .toSet()
                val orderWithoutUnavailableEngines =
                    searchTargetsOrder.filterNot { target ->
                        target is SearchTarget.Engine && target.engine !in availableEngines
                    }
                val withAvailableEngines =
                    applyQuickAnswerAvailability(
                        mergeMissingEngines(orderWithoutUnavailableEngines, availableEngines),
                        quickAnswerAvailable,
                    )
                resetMissingCustomEngineBrowsers()
                val customById = customSearchEngines.associateBy { it.id }
                val withCurrentCustomEngines =
                    withAvailableEngines.map { target ->
                        (target as? SearchTarget.Custom)?.let { customById[it.custom.id] }?.let(SearchTarget::Custom) ?: target
                    }
                val updatedOrder = mergeBrowsers(withCurrentCustomEngines, availableBrowsers)
                val browserIds =
                    availableBrowsers.map { buildBrowserId(it.packageName) }.toSet()
                val updatedDisabled =
                    disabledSearchTargetIds.toMutableSet().apply {
                        addAll(browserIds - existingBrowserIds)
                    }
                val cleanedDisabled =
                    updatedDisabled
                        .filterNot { id ->
                            when {
                                id.startsWith(BROWSER_ID_PREFIX) -> id !in browserIds
                                id.startsWith(CUSTOM_ID_PREFIX) -> false
                                else -> id !in availableEngineNames
                            }
                        }.toSet()

                if (updatedOrder != searchTargetsOrder || cleanedDisabled != disabledSearchTargetIds) {
                    searchTargetsOrder = updatedOrder
                    disabledSearchTargetIds = cleanedDisabled
                    userPreferences.setSearchEngineOrder(searchTargetsOrder.map { it.getId() })
                    userPreferences.setDisabledSearchEngines(disabledSearchTargetIds)
                    onStateUpdate { state ->
                        state.copy(
                            searchTargetsOrder = searchTargetsOrder,
                            disabledSearchTargetIds = disabledSearchTargetIds,
                        )
                    }
                }
            }
        }
    }

    /** Saves the In-App Browser for custom engines whose browser is uninstalled or has no default. */
    private fun resetMissingCustomEngineBrowsers() {
        val updated =
            customSearchEngines.map {
                val browser = resolveCustomEngineBrowser(context, it.urlTemplate, it.browserPackage)
                if (browser == it.browserPackage) it else it.copy(browserPackage = browser, browserReset = true)
            }
        if (updated == customSearchEngines) return
        customSearchEngines = updated
        userPreferences.setCustomSearchEngines(updated)
    }

    suspend fun refreshDefaultBrowserPackage() = mutationMutex.withLock {
        defaultBrowserPackage = resolveDefaultBrowserPackage(context)
        val resolvedPackage = defaultBrowserPackage
        onStateUpdate { it.copy(defaultBrowserPackage = resolvedPackage) }
    }

    private fun getAvailableEngines(quickAnswerAvailable: Boolean): List<SearchEngine> {
        val packageManager = context.packageManager
        return SearchEngine.visibleEntries().filter { engine ->
            when (engine) {
                SearchEngine.DIRECT_SEARCH -> quickAnswerAvailable
                else ->
                    if (engine.isInstallOnlyEngine()) {
                        engine
                            .getAppPackageCandidates()
                            .any { packageName -> isPackageInstalled(packageManager, packageName) }
                    } else {
                        true
                    }
            }
        }
    }

    private fun loadSearchTargetsOrder(
        savedOrder: List<String>,
        availableEngines: List<SearchEngine>,
        availableBrowsers: List<BrowserApp>,
        customEngines: List<CustomSearchEngine>,
        quickAnswerAvailable: Boolean,
    ): List<SearchTarget> {
        val browserMap = availableBrowsers.associateBy { it.packageName }
        val customMap = customEngines.associateBy { it.id }

        if (savedOrder.isEmpty()) {
            val defaultEngines = availableEngines.map { SearchTarget.Engine(it) }
            val defaultCustomTargets = customEngines.map { SearchTarget.Custom(it) }
            val defaultBrowsers = availableBrowsers.map { SearchTarget.Browser(it) }
            // Default placement keeps browser targets at the end.
            val defaultOrder = defaultEngines + defaultCustomTargets + defaultBrowsers
            userPreferences.setSearchEngineOrder(defaultOrder.map { it.getId() })
            return defaultOrder
        }

        val savedTargets =
            savedOrder.mapNotNull { id ->
                parseSearchTargetId(
                    id = id,
                    availableEngines = availableEngines,
                    browserMap = browserMap,
                    customMap = customMap,
                )
            }
        val aiAdjusted = applyQuickAnswerAvailability(savedTargets, quickAnswerAvailable)
        val withNewEngines = mergeMissingEngines(aiAdjusted, availableEngines)
        val withCustomTargets = mergeMissingCustomTargets(withNewEngines, customEngines)
        val finalOrder = mergeBrowsers(withCustomTargets, availableBrowsers)

        val savedIds = savedOrder
        val finalIds = finalOrder.map { it.getId() }
        if (savedIds != finalIds) {
            userPreferences.setSearchEngineOrder(finalIds)
        }

        return finalOrder
    }

    private fun loadDisabledSearchTargetIds(
        savedOrder: List<String>,
        availableEngines: List<SearchEngine>,
        availableBrowsers: List<BrowserApp>,
        customEngines: List<CustomSearchEngine>,
        quickAnswerAvailable: Boolean,
    ): Set<String> {
        val hasPreference = userPreferences.hasDisabledSearchEnginesPreference()
        val disabledNames = userPreferences.getDisabledSearchEngines()
        val engineNames = availableEngines.map { it.name }.toSet()
        val browserIds =
            availableBrowsers.map { buildBrowserId(it.packageName) }.toSet()
        val customIds = customEngines.map { "$CUSTOM_ID_PREFIX${it.id}" }.toSet()
        val hasBrowserTargetsInOrder = savedOrder.any { it.startsWith(BROWSER_ID_PREFIX) }
        val browserIdsInSavedOrder = savedOrder.filter { it.startsWith(BROWSER_ID_PREFIX) }.toSet()

        val savedDisabled =
            disabledNames
                .filter { id ->
                    when {
                        id.startsWith(BROWSER_ID_PREFIX) -> id in browserIds
                        id.startsWith(CUSTOM_ID_PREFIX) -> id in customIds
                        else -> id in engineNames
                    }
                }.toMutableSet()

        val packageManager = context.packageManager

        if (!hasPreference) {
            val defaultDisabled =
                availableEngines
                    .filter { it.isDefaultDisabledOnFirstRun() }
                    .toMutableSet()

            availableEngines
                .filter { it.shouldDefaultDisableIfAppMissing() }
                .forEach { engine ->
                    val hasInstalledCandidate =
                        engine
                            .getAppPackageCandidates()
                            .any { packageName -> isPackageInstalled(packageManager, packageName) }
                    if (!hasInstalledCandidate) {
                        defaultDisabled.add(engine)
                    }
                }

            val filteredDefault =
                if (quickAnswerAvailable) {
                    defaultDisabled
                } else {
                    defaultDisabled.filterNot { it == SearchEngine.DIRECT_SEARCH }.toSet()
                }

            val disabledIds =
                filteredDefault.map { it.name }.toMutableSet().apply { addAll(browserIds) }
            userPreferences.setDisabledSearchEngines(disabledIds)
            return disabledIds
        }
        val newDefaultDisabledEngines =
            availableEngines
                .filter { engine ->
                    engine.name !in savedOrder &&
                        (engine.isDefaultDisabledOnFirstRun() ||
                            (engine.shouldDefaultDisableIfAppMissing() &&
                                engine
                                    .getAppPackageCandidates()
                                    .none { packageName ->
                                        isPackageInstalled(packageManager, packageName)
                                    }))
                }
                .map { it.name }
                .toSet()
        if (newDefaultDisabledEngines.isNotEmpty()) {
            savedDisabled.addAll(newDefaultDisabledEngines)
            userPreferences.setDisabledSearchEngines(savedDisabled)
        }
        if (!hasBrowserTargetsInOrder) {
            val updated =
                savedDisabled.toMutableSet().apply {
                    addAll(browserIds)
                }
            if (updated != savedDisabled) {
                userPreferences.setDisabledSearchEngines(updated)
            }
            return updated
        }

        val newBrowserIds = browserIds - browserIdsInSavedOrder
        val updatedDisabled =
            savedDisabled.toMutableSet().apply {
                addAll(newBrowserIds)
            }
        if (updatedDisabled != savedDisabled) {
            userPreferences.setDisabledSearchEngines(updatedDisabled)
        }
        return updatedDisabled
    }

    private fun parseSearchTargetId(
        id: String,
        availableEngines: List<SearchEngine>,
        browserMap: Map<String, BrowserApp>,
        customMap: Map<String, CustomSearchEngine>,
    ): SearchTarget? {
        return if (id.startsWith(BROWSER_ID_PREFIX)) {
            val packageName = id.removePrefix(BROWSER_ID_PREFIX)
            val browser = browserMap[packageName] ?: return null
            SearchTarget.Browser(browser)
        } else if (id.startsWith(CUSTOM_ID_PREFIX)) {
            val customId = id.removePrefix(CUSTOM_ID_PREFIX)
            val custom = customMap[customId] ?: return null
            SearchTarget.Custom(custom)
        } else {
            val engine = availableEngines.firstOrNull { it.name == id } ?: return null
            SearchTarget.Engine(engine)
        }
    }

    private fun mergeMissingEngines(
        order: List<SearchTarget>,
        availableEngines: List<SearchEngine>,
    ): List<SearchTarget> {
        val existingEngines =
            order.filterIsInstance<SearchTarget.Engine>().map { it.engine }.toSet()
        val missingEngines =
            availableEngines.filter { it !in existingEngines }.map { SearchTarget.Engine(it) }
        if (missingEngines.isEmpty()) return order

        // Keep browser targets at the end: insert newly introduced engines before browsers.
        val firstBrowserIndex = order.indexOfFirst { it is SearchTarget.Browser }
        return if (firstBrowserIndex >= 0) {
            order.toMutableList().apply { addAll(firstBrowserIndex, missingEngines) }
        } else {
            order + missingEngines
        }
    }

    private fun mergeMissingCustomTargets(
        order: List<SearchTarget>,
        customEngines: List<CustomSearchEngine>,
    ): List<SearchTarget> {
        val existingCustomIds =
            order.filterIsInstance<SearchTarget.Custom>().map { it.custom.id }.toSet()
        val missingCustomTargets =
            customEngines
                .filter { it.id !in existingCustomIds }
                .map { SearchTarget.Custom(it) }
        return order + missingCustomTargets
    }

    private fun mergeBrowsers(
        order: List<SearchTarget>,
        availableBrowsers: List<BrowserApp>,
    ): List<SearchTarget> {
        val browserMap = availableBrowsers.associateBy { it.packageName }
        val cleanedOrder =
            order.mapNotNull { target ->
                when (target) {
                    is SearchTarget.Browser -> {
                        val refreshed = browserMap[target.app.packageName]
                        refreshed?.let { SearchTarget.Browser(it) }
                    }

                    else -> {
                        target
                    }
                }
            }

        val existingPackages =
            cleanedOrder
                .filterIsInstance<SearchTarget.Browser>()
                .map { it.app.packageName }
                .toSet()
        val missingBrowsers =
            availableBrowsers
                .filter { it.packageName !in existingPackages }
                .map { SearchTarget.Browser(it) }

        return appendMissingBrowsers(cleanedOrder, missingBrowsers)
    }

    private fun appendMissingBrowsers(
        order: List<SearchTarget>,
        browsersToInsert: List<SearchTarget>,
    ): List<SearchTarget> {
        val newBrowsers = browsersToInsert.filterIsInstance<SearchTarget.Browser>()
        if (newBrowsers.isEmpty()) return order

        // Preserve user-configured placement of existing browser targets and only append new ones.
        val insertIndex = order.indexOfLast { it is SearchTarget.Browser }.let { index ->
            if (index >= 0) {
                index + 1
            } else {
                order.size
            }
        }
        return order.toMutableList().apply { addAll(insertIndex, newBrowsers) }
    }

    private fun buildBrowserId(packageName: String): String = "$BROWSER_ID_PREFIX$packageName"

    private fun insertCustomTarget(
        order: List<SearchTarget>,
        target: SearchTarget.Custom,
    ): List<SearchTarget> {
        if (order.any { it.getId() == target.getId() }) return order

        val firstBrowserIndex = order.indexOfFirst { it is SearchTarget.Browser }
        return order.toMutableList().apply {
            if (firstBrowserIndex >= 0) {
                add(firstBrowserIndex, target)
            } else {
                add(target)
            }
        }
    }

    private fun loadInstalledBrowsers(): List<BrowserApp> {
        val packageManager = context.packageManager
        val browserCategoryIntent =
            Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_BROWSER) }
        val webViewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))

        defaultBrowserPackage = resolveDefaultBrowserPackage(context)
        val browserPackages =
            buildSet {
                addAll(queryActivityPackages(packageManager, browserCategoryIntent))
                addAll(queryActivityPackages(packageManager, webViewIntent))
                defaultBrowserPackage?.let { add(it) }
            }

        return browserPackages
            .filterNot { it in EXCLUDED_BROWSER_PACKAGES }
            .mapNotNull { packageName ->
                val label =
                    runCatching {
                        val appInfo =
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                packageManager.getApplicationInfo(
                                    packageName,
                                    PackageManager.ApplicationInfoFlags.of(0),
                                )
                            } else {
                                @Suppress("DEPRECATION")
                                packageManager.getApplicationInfo(packageName, 0)
                            }
                        packageManager.getApplicationLabel(appInfo).toString()
                    }.getOrNull()
                val displayLabel =
                    when (packageName) {
                        PackageConstants.BRAVE_BROWSER_PACKAGE ->
                            context.getString(R.string.browser_brave_name)
                        else -> label
                    }
                displayLabel?.let { BrowserApp(packageName = packageName, label = it) }
            }.sortedBy { it.label.lowercase() } +
            BrowserApp(
                packageName = IN_APP_BROWSER_PACKAGE,
                label = context.getString(R.string.browser_in_app_name),
            )
    }

    private fun queryActivityPackages(
        packageManager: PackageManager,
        intent: Intent,
    ): Set<String> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()

    private fun isPackageInstalled(
        packageManager: PackageManager,
        packageName: String,
    ): Boolean = packageManager.getLaunchIntentForPackage(packageName) != null

    private fun applyQuickAnswerAvailability(
        order: List<SearchTarget>,
        quickAnswerAvailable: Boolean,
    ): List<SearchTarget> {
        val hasQuickAnswer =
            order.any { it is SearchTarget.Engine && it.engine == SearchEngine.DIRECT_SEARCH }
        val withoutQuickAnswer =
            order.filterNot {
                it is SearchTarget.Engine && it.engine == SearchEngine.DIRECT_SEARCH
            }
        return when {
            quickAnswerAvailable && hasQuickAnswer -> order
            quickAnswerAvailable -> listOf(SearchTarget.Engine(SearchEngine.DIRECT_SEARCH)) + withoutQuickAnswer
            else -> withoutQuickAnswer
        }
    }
}
