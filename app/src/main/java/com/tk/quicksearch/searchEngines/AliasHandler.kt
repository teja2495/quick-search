package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchSectionRegistry
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.tools.notificationSummary.NotificationSummarySetting
import com.tk.quicksearch.tools.placeFinder.PlaceFinderSetting
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerHandler
import com.tk.quicksearch.searchEngines.AliasValidator.hasExactAliasConflict
import com.tk.quicksearch.searchEngines.AliasValidator.hasTriggerAliasConflict
import com.tk.quicksearch.searchEngines.AliasValidator.isValidGeneralAliasCode
import com.tk.quicksearch.searchEngines.AliasValidator.normalizeShortcutCodeInput
import com.tk.quicksearch.searchEngines.AliasValidator.splitAliasCodes
import com.tk.quicksearch.tools.tasker.AutomationApp
import com.tk.quicksearch.tools.tasker.TaskerIntegration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AliasHandler(
    private val userPreferences: UserAppPreferences,
    private val scope: CoroutineScope,
    private val uiStateUpdater: ((SearchUiState) -> SearchUiState) -> Unit,
    private val quickAnswerHandler: QuickAnswerHandler,
    private val searchTargetsProvider: () -> List<SearchTarget>,
    private val installedAutomationApps: () -> Set<AutomationApp>,
    private val hasNotificationAccess: () -> Boolean,
) {
    data class FeatureAliasDefinition(
        val featureId: String,
        val toolType: SearchToolType? = null,
        val standaloneMode: StandaloneFeatureAliasMode? = null,
        val requiresLlmApiKey: Boolean = false,
        /** Set for a tool whose alias stops working, and types normally, while the tool is off. */
        val requiredSetting: BooleanSetting? = null,
        val extension: ExtensionType? = null,
        /** The alias can't be removed, and the tool counts as off until it has one. */
        val aliasRequired: Boolean = false,
    )

    enum class StandaloneFeatureAliasMode {
        CURRENCY_CONVERTER,
        WORD_CLOCK,
        DICTIONARY,
        WEATHER,
        PLACE_FINDER,
    }

    companion object {
        const val CURRENCY_CONVERTER_ALIAS_FEATURE_ID = "currency_converter_mode"
        const val WORD_CLOCK_ALIAS_FEATURE_ID = "word_clock_mode"
        const val DICTIONARY_ALIAS_FEATURE_ID = "dictionary_mode"
        const val WEATHER_ALIAS_FEATURE_ID = "weather_mode"
        const val DEFAULT_WEATHER_ALIAS = "wtr"
        const val PLACE_FINDER_ALIAS_FEATURE_ID = "place_finder_mode"
        const val DEFAULT_PLACE_FINDER_ALIAS = "plc"
        const val NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID = "notification_summary_mode"
        const val DEFAULT_NOTIFICATION_SUMMARY_ALIAS = "nsm"
        const val SEARCH_SECTION_APPS_ALIAS_ID = SearchSectionRegistry.SEARCH_SECTION_APPS_ALIAS_ID
        const val SEARCH_SECTION_APP_SHORTCUTS_ALIAS_ID =
            SearchSectionRegistry.SEARCH_SECTION_APP_SHORTCUTS_ALIAS_ID
        const val SEARCH_SECTION_CONTACTS_ALIAS_ID =
            SearchSectionRegistry.SEARCH_SECTION_CONTACTS_ALIAS_ID
        const val SEARCH_SECTION_FILES_ALIAS_ID = SearchSectionRegistry.SEARCH_SECTION_FILES_ALIAS_ID
        const val SEARCH_SECTION_SETTINGS_ALIAS_ID =
            SearchSectionRegistry.SEARCH_SECTION_SETTINGS_ALIAS_ID
        const val SEARCH_SECTION_CALENDAR_ALIAS_ID =
            SearchSectionRegistry.SEARCH_SECTION_CALENDAR_ALIAS_ID
        const val SEARCH_SECTION_NOTES_ALIAS_ID =
            SearchSectionRegistry.SEARCH_SECTION_NOTES_ALIAS_ID
        const val SEARCH_SECTION_APP_SETTINGS_ALIAS_ID =
            SearchSectionRegistry.SEARCH_SECTION_APP_SETTINGS_ALIAS_ID
        // Centralized feature-alias trigger map.
        // Add new feature aliases here so trigger behavior stays in one place.
        val FEATURE_ALIAS_DEFINITIONS: List<FeatureAliasDefinition> =
            SearchToolType.entries.mapNotNull { tool ->
                tool.aliasFeatureId?.let { FeatureAliasDefinition(featureId = it, toolType = tool) }
            } + listOf(
                FeatureAliasDefinition(
                    featureId = CURRENCY_CONVERTER_ALIAS_FEATURE_ID,
                    standaloneMode = StandaloneFeatureAliasMode.CURRENCY_CONVERTER,
                    requiresLlmApiKey = true,
                ),
                FeatureAliasDefinition(
                    featureId = WORD_CLOCK_ALIAS_FEATURE_ID,
                    standaloneMode = StandaloneFeatureAliasMode.WORD_CLOCK,
                ),
                FeatureAliasDefinition(
                    featureId = DICTIONARY_ALIAS_FEATURE_ID,
                    standaloneMode = StandaloneFeatureAliasMode.DICTIONARY,
                ),
                FeatureAliasDefinition(
                    featureId = WEATHER_ALIAS_FEATURE_ID,
                    standaloneMode = StandaloneFeatureAliasMode.WEATHER,
                ),
                FeatureAliasDefinition(
                    featureId = PLACE_FINDER_ALIAS_FEATURE_ID,
                    standaloneMode = StandaloneFeatureAliasMode.PLACE_FINDER,
                    requiresLlmApiKey = true,
                    requiredSetting = PlaceFinderSetting,
                ),
                // Has no mode: the alias on its own runs the summary.
                FeatureAliasDefinition(
                    featureId = NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID,
                    requiresLlmApiKey = true,
                    requiredSetting = NotificationSummarySetting,
                    aliasRequired = true,
                ),
            ) + ExtensionType.entries.map {
                FeatureAliasDefinition(
                    featureId = it.aliasFeatureId,
                    requiredSetting = it.setting,
                    extension = it,
                    aliasRequired = true,
                )
            }

        private val DEFAULT_ALIAS_FEATURE_IDS =
            setOf(WEATHER_ALIAS_FEATURE_ID, PLACE_FINDER_ALIAS_FEATURE_ID, NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID)

        val TOOL_ALIAS_IDS = FEATURE_ALIAS_DEFINITIONS.mapTo(linkedSetOf()) { it.featureId }
        private val FEATURE_ALIAS_DEFINITIONS_BY_ID: Map<String, FeatureAliasDefinition> =
            FEATURE_ALIAS_DEFINITIONS.associateBy { it.featureId }
        private val SWITCHABLE_FEATURE_ALIASES = FEATURE_ALIAS_DEFINITIONS.filter { it.requiredSetting != null }
        private val REQUIRED_ALIAS_IDS: Map<BooleanSetting?, String> =
            FEATURE_ALIAS_DEFINITIONS.filter { it.aliasRequired }.associate { it.requiredSetting to it.featureId }
        private val NOTIFICATION_SUMMARY_TARGET = AliasTarget.Feature(NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID)
        val SEARCH_SECTION_ALIAS_IDS = SearchSectionRegistry.searchSectionAliasIds

        /** The alias the tool behind [setting] can't be on without, or null when it doesn't need one. */
        fun requiredAliasIdFor(setting: BooleanSetting?): String? = REQUIRED_ALIAS_IDS[setting]

        /** The alias suggested for a tool that needs one, or empty when it has none or the word is taken. */
        fun defaultRequiredAlias(
            aliasId: String,
            aliasCodes: Map<String, String>,
        ): String =
            DEFAULT_NOTIFICATION_SUMMARY_ALIAS.takeIf {
                aliasId == NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID && !hasExactAliasConflict(it, aliasCodes)
            }.orEmpty()

        /** Whether the tool behind [setting] needs an alias it doesn't have, so it counts as off. */
        fun isRequiredAliasMissing(
            setting: BooleanSetting?,
            aliasCodes: Map<String, String>,
        ): Boolean = requiredAliasIdFor(setting)?.let { aliasCodes[it].isNullOrEmpty() } == true

        // File types the Files alias filter chips offer; each alias opens Files with that chip selected.
        val FILE_TYPE_ALIAS_IDS: Map<FileType, String> =
            listOf(FileType.DOCUMENTS, FileType.PICTURES, FileType.VIDEOS, FileType.AUDIO, FileType.APKS)
                .associateWith { "file_type_${it.name.lowercase()}" }
    }

    // Written from IO (startup load, setAlias) and read on Main per keystroke. Each map is
    // replaced, never mutated, so readers always see a complete snapshot.
    @Volatile private var aliasCodes: Map<String, String> = emptyMap()
    @Volatile private var aliasEnabled: Map<String, Boolean> = emptyMap()

    @Volatile private var isInitialized = false
    private val loadLock = Any()

    // PackageManager lookups are binder calls; resolve once per load and on resume, never per keystroke.
    @Volatile private var automationApps: Set<AutomationApp> = emptySet()

    /** The app each saved automation action targets, by tool ID. */
    @Volatile private var automationToolApps: Map<String, AutomationApp> = emptyMap()

    @Volatile private var cachedPrefixAliases: CachedAliasMap<AliasTarget>? = null

    /**
     * Alias lookup tables keyed on every input they are built from. The inputs are immutable
     * snapshots that are replaced on change, so a reference mismatch means the table is stale.
     */
    private class CachedAliasMap<T>(
        val targets: List<SearchTarget>,
        val aliasCodes: Map<String, String>,
        val aliasEnabled: Map<String, Boolean>,
        val hasLlmApiKey: Boolean,
        val automationApps: Set<AutomationApp>,
        val unavailableFeatureIds: Set<String>,
        val aliases: Map<String, T>,
    ) {
        fun matches(
            targets: List<SearchTarget>,
            aliasCodes: Map<String, String>,
            aliasEnabled: Map<String, Boolean>,
            hasLlmApiKey: Boolean,
            automationApps: Set<AutomationApp>,
            unavailableFeatureIds: Set<String>,
        ): Boolean =
            this.targets === targets &&
                this.aliasCodes === aliasCodes &&
                this.aliasEnabled === aliasEnabled &&
                this.hasLlmApiKey == hasLlmApiKey &&
                this.automationApps == automationApps &&
                this.unavailableFeatureIds == unavailableFeatureIds
    }

    /** Re-checks which automation apps are installed. Call off the main thread. */
    fun refreshInstalledAutomationApps() {
        automationApps = installedAutomationApps()
    }

    private fun loadFromPreferences() {
        automationApps = installedAutomationApps()
        val targets =
            searchTargetsProvider().ifEmpty {
                SearchEngine.visibleEntries().map { SearchTarget.Engine(it) }
            }
        val codes = HashMap<String, String>(targets.size + TOOL_ALIAS_IDS.size + 16)
        targets.forEach { codes[it.getId()] = storedSearchTargetAlias(it) }
        TOOL_ALIAS_IDS.forEach { codes[it] = loadToolAlias(it) }
        val disabledCustomTools = userPreferences.getDisabledCustomTools()
        userPreferences.getCustomTools().forEach { tool ->
            if (tool.id !in disabledCustomTools) codes[tool.id] = normalizedStoredAlias(tool.id)
        }
        // With no automation app the settings page is hidden, so its aliases must not block others.
        if (automationApps.isNotEmpty()) {
            val automationTools = userPreferences.getTaskerIntentTools()
            automationToolApps = automationTools.associate { it.id to it.app }
            automationTools.forEach { codes[it.id] = normalizedStoredAlias(it.id) }
        }
        for (sectionAliasId in SEARCH_SECTION_ALIAS_IDS + FILE_TYPE_ALIAS_IDS.values) {
            codes[sectionAliasId] = userPreferences.getAliasCodeAllowSingleChar(sectionAliasId).orEmpty()
        }

        seedDefaultAlias(PLACE_FINDER_ALIAS_FEATURE_ID, DEFAULT_PLACE_FINDER_ALIAS, codes)
        if (canSeedNotificationSummaryAlias()) {
            seedDefaultAlias(NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID, DEFAULT_NOTIFICATION_SUMMARY_ALIAS, codes)
        }

        aliasCodes = codes
        aliasEnabled = codes.mapValues { it.value.isNotEmpty() }
    }

    private fun storedSearchTargetAlias(target: SearchTarget): String =
        when (target) {
            is SearchTarget.Engine -> userPreferences.getAliasCode(target.engine)
            is SearchTarget.Browser, is SearchTarget.Custom -> userPreferences.getAliasCode(target.getId()).orEmpty()
        }

    private fun normalizedStoredAlias(id: String): String {
        val alias = userPreferences.getAliasCode(id).orEmpty().trim()
        return if (isValidGeneralAliasCode(alias)) normalizeShortcutCodeInput(alias) else ""
    }

    private fun loadToolAlias(toolAliasId: String): String {
        val storedAlias = userPreferences.getAliasCode(toolAliasId)
        val persistedAlias =
            storedAlias
                ?: if (toolAliasId == WEATHER_ALIAS_FEATURE_ID) DEFAULT_WEATHER_ALIAS else ""
        if (storedAlias == null && persistedAlias.isNotEmpty()) {
            userPreferences.setAliasCode(toolAliasId, persistedAlias)
        }
        val normalizedAlias =
            if (isValidGeneralAliasCode(persistedAlias)) {
                normalizeShortcutCodeInput(persistedAlias)
            } else {
                ""
            }
        if (persistedAlias.isNotBlank() && normalizedAlias.isEmpty()) {
            userPreferences.clearAliasCode(toolAliasId)
        } else if (persistedAlias != normalizedAlias && normalizedAlias.isNotEmpty()) {
            userPreferences.setAliasCodeAllowSingleChar(toolAliasId, normalizedAlias)
        }
        return normalizedAlias
    }

    /** Gives the tool its first alias, unless the user already uses that word for something else. */
    private fun seedDefaultAlias(
        featureId: String,
        alias: String,
        codes: MutableMap<String, String>,
    ): Boolean {
        if (userPreferences.getAliasCode(featureId) != null) return false
        if (hasExactAliasConflict(alias, codes.filterValues { it.isNotBlank() })) return false
        if (hasTriggerAliasConflict(alias, userPreferences.getAllTriggerWordsById().values)) return false
        userPreferences.setAliasCode(featureId, alias)
        codes[featureId] = alias
        return true
    }

    private fun canSeedNotificationSummaryAlias(): Boolean =
        userPreferences.getAliasCode(NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID) == null &&
            userPreferences.isBooleanSettingEnabled(NotificationSummarySetting) &&
            hasNotificationAccess()

    /**
     * Gives Notification Summary its default alias once notification access has been granted, which
     * can happen while the app is in the background. Call off the main thread.
     */
    fun seedNotificationSummaryAlias() {
        ensureInitialized()
        if (!canSeedNotificationSummaryAlias()) return
        synchronized(loadLock) {
            val codes = aliasCodes.toMutableMap()
            if (!seedDefaultAlias(NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID, DEFAULT_NOTIFICATION_SUMMARY_ALIAS, codes)) return
            aliasCodes = codes
            aliasEnabled = aliasEnabled + (NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID to true)
        }
        uiStateUpdater { it.copy(shortcutCodes = aliasCodes, shortcutEnabled = aliasEnabled) }
    }

    private fun ensureInitialized() {
        if (isInitialized) return
        synchronized(loadLock) {
            if (!isInitialized) {
                loadFromPreferences()
                isInitialized = true
            }
        }
    }

    fun reloadFromPreferences(): ShortcutsState {
        synchronized(loadLock) {
            loadFromPreferences()
            isInitialized = true
        }
        return ShortcutsState(
            shortcutsEnabled = true,
            shortcutCodes = aliasCodes,
            shortcutEnabled = aliasEnabled,
        )
    }

    fun getInitialAliasState(): AliasesState {
        ensureInitialized()
        return AliasesState(
            aliasesEnabled = true,
            aliasCodes = aliasCodes,
            aliasEnabled = aliasEnabled,
        )
    }

    fun getInitialState(): ShortcutsState {
        val aliasState = getInitialAliasState()
        return ShortcutsState(
            shortcutsEnabled = aliasState.aliasesEnabled,
            shortcutCodes = aliasState.aliasCodes,
            shortcutEnabled = aliasState.aliasEnabled,
        )
    }

    private fun setAliasInternal(
        targetId: String,
        code: String,
        target: SearchTarget?,
    ) {
        scope.launch(Dispatchers.IO) {
            val normalizedCode = normalizeShortcutCodeInput(code)
            val engineTarget = (target as? SearchTarget.Engine)?.engine
                ?: SearchEngine.values().firstOrNull { it.name == targetId }
            val isSearchSectionAlias =
                targetId in SEARCH_SECTION_ALIAS_IDS || targetId in FILE_TYPE_ALIAS_IDS.values

            if (normalizedCode.isEmpty()) {
                if (engineTarget != null) {
                    userPreferences.setAliasCode(engineTarget, "")
                } else if (targetId in DEFAULT_ALIAS_FEATURE_IDS) {
                    // Stored as empty, so the default alias doesn't come back.
                    userPreferences.setAliasCode(targetId, "")
                } else {
                    userPreferences.clearAliasCode(targetId)
                }
                aliasCodes = aliasCodes.toMutableMap().apply { put(targetId, "") }
                aliasEnabled = aliasEnabled.toMutableMap().apply { put(targetId, false) }
                uiStateUpdater {
                    it.copy(
                        shortcutCodes = aliasCodes,
                        shortcutEnabled = aliasEnabled,
                    )
                }
                return@launch
            }

            val isValidCode = isValidGeneralAliasCode(normalizedCode)
            if (!isValidCode) {
                return@launch
            }

            val existingAliasesForValidation =
                aliasCodes
                    .filterKeys { it != targetId }
                    .filterValues { it.isNotBlank() }
            val isConflictFree = !hasExactAliasConflict(normalizedCode, existingAliasesForValidation)
            if (!isConflictFree) {
                return@launch
            }
            if (hasTriggerAliasConflict(normalizedCode, userPreferences.getAllTriggerWordsById().values)) {
                return@launch
            }

            if (engineTarget != null) {
                userPreferences.setAliasCode(engineTarget, normalizedCode)
            } else if (isSearchSectionAlias) {
                userPreferences.setAliasCodeAllowSingleChar(targetId, normalizedCode)
            } else {
                userPreferences.setAliasCode(targetId, normalizedCode)
            }
            aliasCodes = aliasCodes.toMutableMap().apply { put(targetId, normalizedCode) }
            aliasEnabled = aliasEnabled.toMutableMap().apply { put(targetId, true) }
            uiStateUpdater {
                it.copy(
                    shortcutCodes = aliasCodes,
                    shortcutEnabled = aliasEnabled,
                )
            }
        }
    }

    fun getAlias(target: SearchTarget): String {
        val id = target.getId()
        return aliasCodes[id]
            ?: when (target) {
                is SearchTarget.Engine -> userPreferences.getAliasCode(target.engine)
                is SearchTarget.Browser -> userPreferences.getAliasCode(id).orEmpty()
                is SearchTarget.Custom -> userPreferences.getAliasCode(id).orEmpty()
            }
    }

    fun getAlias(
        targetId: String,
        defaultCode: String = "",
    ): String = aliasCodes[targetId] ?: userPreferences.getAliasCode(targetId) ?: defaultCode

    fun setAlias(
        target: SearchTarget,
        code: String,
    ) = setAliasInternal(target.getId(), code, target)

    fun setAlias(
        targetId: String,
        code: String,
    ) = setAliasInternal(targetId, code, null)

    fun getFeatureAliasDefinition(featureId: String): FeatureAliasDefinition? =
        FEATURE_ALIAS_DEFINITIONS_BY_ID[featureId]

    fun detectAliasAtStart(query: String): Pair<String, AliasTarget>? {
        if (query.isBlank()) return null
        // A leading alias needs a word followed by whitespace; skip building the table otherwise.
        if (query.trimStart().none { it.isWhitespace() }) return null
        ensureInitialized()

        val match = AliasParser.detectPrefixAlias(query, leadingAliases()) ?: return null
        // It takes no query, so with anything after it the word is ordinary text.
        if (match.target == NOTIFICATION_SUMMARY_TARGET && match.queryWithoutAlias.isNotBlank()) return null
        return Pair(match.queryWithoutAlias, match.target)
    }

    /** False while the alias's tool lacks an AI provider key or a required alias, or is turned off. */
    fun isFeatureAliasAvailable(definition: FeatureAliasDefinition): Boolean =
        (!definition.requiresLlmApiKey || quickAnswerHandler.hasAnyLlmApiKeyCached()) &&
            definition.requiredSetting?.let(userPreferences::isBooleanSettingEnabled) != false &&
            (!definition.aliasRequired || getAlias(definition.featureId).isNotEmpty())

    private fun leadingAliases(): Map<String, AliasTarget> {
        val targets = searchTargetsProvider()
        val codes = aliasCodes
        val enabled = aliasEnabled
        val hasLlmApiKey = quickAnswerHandler.isQuickAnswerAvailableCached()
        val installedApps = automationApps
        val unavailableFeatures =
            SWITCHABLE_FEATURE_ALIASES.filterNot(::isFeatureAliasAvailable).mapTo(HashSet()) { it.featureId }
        cachedPrefixAliases?.let { cached ->
            if (cached.matches(targets, codes, enabled, hasLlmApiKey, installedApps, unavailableFeatures)) {
                return cached.aliases
            }
        }
        val aliases = HashMap<String, AliasTarget>(codes.size + 16)
        collectLeadingSearchTargetAliases(aliases, targets, codes, enabled, hasLlmApiKey)
        collectLeadingFeatureAliases(aliases, codes, unavailableFeatures)
        collectLeadingSectionAliases(aliases, codes, enabled)
        collectLeadingCustomToolAliases(aliases, codes, enabled)
        collectLeadingTaskerIntentAliases(aliases, codes, enabled, installedApps)
        cachedPrefixAliases =
            CachedAliasMap(targets, codes, enabled, hasLlmApiKey, installedApps, unavailableFeatures, aliases)
        return aliases
    }

    /** Detects any alias typed as the last word of the query (Alias after Query). */
    fun detectAliasAtEnd(query: String): Pair<String, AliasTarget>? {
        val len = query.length
        if (len == 0) return null
        if (!userPreferences.isAliasSuffixEnabled()) return null
        val requireTrailingSpace = userPreferences.isAliasTriggerAfterSpaceEnabled()
        // The parser needs this trailing space too; skip building the table without it.
        if (requireTrailingSpace && !query[len - 1].isWhitespace()) return null
        ensureInitialized()

        // Trailing aliases use the same table as leading ones, so every alias works at either end.
        val match = AliasParser.detectSuffixAlias(
            query,
            leadingAliases(),
            requireTrailingSpace = requireTrailingSpace,
        ) ?: return null
        if (match.target == NOTIFICATION_SUMMARY_TARGET) return null
        return Pair(match.queryWithoutAlias, match.target)
    }

    private fun collectLeadingSearchTargetAliases(
        aliases: MutableMap<String, AliasTarget>,
        targetsSnapshot: List<SearchTarget>,
        codes: Map<String, String>,
        enabled: Map<String, Boolean>,
        hasLlmApiKey: Boolean,
    ) {
        val targets =
            targetsSnapshot.ifEmpty {
                SearchEngine.visibleEntries().map { SearchTarget.Engine(it) }
            }
        for (target in targets) {
            if (target is SearchTarget.Engine &&
                target.engine == SearchEngine.DIRECT_SEARCH &&
                !hasLlmApiKey
            ) {
                continue
            }
            val id = target.getId()
            val code = codes[id] ?: storedSearchTargetAlias(target)
            if (enabled[id] == false || code.isEmpty()) continue

            splitAliasCodes(code).forEach { aliases[it] = AliasTarget.Search(target) }
        }
    }

    private fun collectLeadingFeatureAliases(
        aliases: MutableMap<String, AliasTarget>,
        codes: Map<String, String>,
        unavailableFeatureIds: Set<String>,
    ) {
        TOOL_ALIAS_IDS.forEach { featureAliasId ->
            if (featureAliasId in unavailableFeatureIds) return@forEach
            val code = codes[featureAliasId] ?: userPreferences.getAliasCode(featureAliasId).orEmpty()
            if (code.isNotEmpty()) {
                splitAliasCodes(code).forEach {
                    aliases[it] = AliasTarget.Feature(featureAliasId)
                }
            }
        }
    }

    private fun collectLeadingCustomToolAliases(
        aliases: MutableMap<String, AliasTarget>,
        codes: Map<String, String>,
        enabled: Map<String, Boolean>,
    ) {
        codes.forEach { (id, alias) ->
            if (id.startsWith("custom_tool:") && alias.isNotEmpty() && enabled[id] == true) {
                splitAliasCodes(alias).forEach { aliases[it] = AliasTarget.Feature(id) }
            }
        }
    }

    private fun collectLeadingTaskerIntentAliases(
        aliases: MutableMap<String, AliasTarget>,
        codes: Map<String, String>,
        enabled: Map<String, Boolean>,
        installedApps: Set<AutomationApp>,
    ) {
        if (installedApps.isEmpty()) return
        val toolApps = automationToolApps
        codes.forEach { (id, alias) ->
            if (id.startsWith(TaskerIntegration.TOOL_ID_PREFIX) && toolApps[id] in installedApps && alias.isNotEmpty() && enabled[id] == true) {
                splitAliasCodes(alias).forEach { aliases[it] = AliasTarget.Feature(id) }
            }
        }
    }

    private fun collectLeadingSectionAliases(
        aliases: MutableMap<String, AliasTarget>,
        codes: Map<String, String>,
        enabled: Map<String, Boolean>,
    ) {
        SearchSectionRegistry.orderedDefinitions.forEach { definition ->
            putSectionAlias(
                aliases = aliases,
                aliasId = definition.aliasTargetId,
                section = definition.section,
                codes = codes,
                enabled = enabled,
            )
        }
        FILE_TYPE_ALIAS_IDS.forEach { (fileType, aliasId) ->
            if (enabled[aliasId] != true) return@forEach
            splitAliasCodes(codes[aliasId].orEmpty()).forEach {
                aliases[it] = AliasTarget.Section(SearchSection.FILES, fileType)
            }
        }
    }

    private fun putSectionAlias(
        aliases: MutableMap<String, AliasTarget>,
        aliasId: String,
        section: SearchSection,
        codes: Map<String, String>,
        enabled: Map<String, Boolean>,
    ) {
        if (enabled[aliasId] != true) return
        splitAliasCodes(codes[aliasId].orEmpty()).forEach { aliases[it] = AliasTarget.Section(section) }
    }

    data class AliasesState(
        val aliasesEnabled: Boolean,
        val aliasCodes: Map<String, String>,
        val aliasEnabled: Map<String, Boolean>,
    )

    data class ShortcutsState(
        val shortcutsEnabled: Boolean,
        val shortcutCodes: Map<String, String>,
        val shortcutEnabled: Map<String, Boolean>,
    )
}
