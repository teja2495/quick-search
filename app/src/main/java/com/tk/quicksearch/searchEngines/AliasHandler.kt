package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchSectionRegistry
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.tools.aiSearch.AiSearchHandler
import com.tk.quicksearch.searchEngines.AliasValidator.hasExactAliasConflict
import com.tk.quicksearch.searchEngines.AliasValidator.hasTriggerAliasConflict
import com.tk.quicksearch.searchEngines.AliasValidator.isValidGeneralAliasCode
import com.tk.quicksearch.searchEngines.AliasValidator.normalizeShortcutCodeInput
import com.tk.quicksearch.searchEngines.AliasValidator.splitAliasCodes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AliasHandler(
    private val userPreferences: UserAppPreferences,
    private val scope: CoroutineScope,
    private val uiStateUpdater: ((SearchUiState) -> SearchUiState) -> Unit,
    private val aiSearchHandler: AiSearchHandler,
    private val searchTargetsProvider: () -> List<SearchTarget>,
    private val isTaskerInstalled: () -> Boolean,
) {
    data class FeatureAliasDefinition(
        val featureId: String,
        val toolType: SearchToolType? = null,
        val standaloneMode: StandaloneFeatureAliasMode? = null,
        val requiresLlmApiKey: Boolean = false,
    )

    enum class StandaloneFeatureAliasMode {
        CURRENCY_CONVERTER,
        WORD_CLOCK,
        DICTIONARY,
        WEATHER,
    }

    companion object {
        const val CURRENCY_CONVERTER_ALIAS_FEATURE_ID = "currency_converter_mode"
        const val WORD_CLOCK_ALIAS_FEATURE_ID = "word_clock_mode"
        const val DICTIONARY_ALIAS_FEATURE_ID = "dictionary_mode"
        const val WEATHER_ALIAS_FEATURE_ID = "weather_mode"
        const val DEFAULT_WEATHER_ALIAS = "wtr"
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
            )

        val TOOL_ALIAS_IDS = FEATURE_ALIAS_DEFINITIONS.mapTo(linkedSetOf()) { it.featureId }
        private val FEATURE_ALIAS_DEFINITIONS_BY_ID: Map<String, FeatureAliasDefinition> =
            FEATURE_ALIAS_DEFINITIONS.associateBy { it.featureId }
        val SEARCH_SECTION_ALIAS_IDS = SearchSectionRegistry.searchSectionAliasIds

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
    @Volatile private var taskerInstalled = false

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
        val taskerInstalled: Boolean,
        val aliases: Map<String, T>,
    ) {
        fun matches(
            targets: List<SearchTarget>,
            aliasCodes: Map<String, String>,
            aliasEnabled: Map<String, Boolean>,
            hasLlmApiKey: Boolean,
            taskerInstalled: Boolean,
        ): Boolean =
            this.targets === targets &&
                this.aliasCodes === aliasCodes &&
                this.aliasEnabled === aliasEnabled &&
                this.hasLlmApiKey == hasLlmApiKey &&
                this.taskerInstalled == taskerInstalled
    }

    /** Re-checks whether Tasker is installed. Call off the main thread. */
    fun refreshTaskerInstalled() {
        taskerInstalled = isTaskerInstalled()
    }

    private fun loadFromPreferences() {
        taskerInstalled = isTaskerInstalled()
        val targets =
            searchTargetsProvider().ifEmpty {
                SearchEngine.values().map { SearchTarget.Engine(it) }
            }
        val codesBuilder = HashMap<String, String>(targets.size + TOOL_ALIAS_IDS.size + 16)
        val enabledBuilder = HashMap<String, Boolean>(targets.size + TOOL_ALIAS_IDS.size + 16)

        for (target in targets) {
            val id = target.getId()
            val code =
                when (target) {
                    is SearchTarget.Engine -> userPreferences.getAliasCode(target.engine)
                    is SearchTarget.Browser -> userPreferences.getAliasCode(id).orEmpty()
                    is SearchTarget.Custom -> userPreferences.getAliasCode(id).orEmpty()
                }
            codesBuilder[id] = code
            enabledBuilder[id] = code.isNotEmpty()
        }

        TOOL_ALIAS_IDS.forEach { loadToolAlias(it, codesBuilder, enabledBuilder) }
        loadCustomToolAliases(codesBuilder, enabledBuilder)
        loadTaskerIntentAliases(codesBuilder, enabledBuilder)

        for (sectionAliasId in SEARCH_SECTION_ALIAS_IDS) {
            val aliasCode = userPreferences.getAliasCodeAllowSingleChar(sectionAliasId).orEmpty()
            codesBuilder[sectionAliasId] = aliasCode
            enabledBuilder[sectionAliasId] = aliasCode.isNotEmpty()
        }
        for (fileTypeAliasId in FILE_TYPE_ALIAS_IDS.values) {
            val aliasCode = userPreferences.getAliasCodeAllowSingleChar(fileTypeAliasId).orEmpty()
            codesBuilder[fileTypeAliasId] = aliasCode
            enabledBuilder[fileTypeAliasId] = aliasCode.isNotEmpty()
        }

        aliasCodes = codesBuilder
        aliasEnabled = enabledBuilder
    }

    private fun loadCustomToolAliases(
        codesBuilder: MutableMap<String, String>,
        enabledBuilder: MutableMap<String, Boolean>,
    ) {
        val customTools = userPreferences.getCustomTools()
        val disabledCustomTools = userPreferences.getDisabledCustomTools()
        customTools.forEach { tool ->
            if (tool.id in disabledCustomTools) return@forEach
            val alias = userPreferences.getAliasCode(tool.id).orEmpty().trim()
            val normalized = if (isValidGeneralAliasCode(alias)) normalizeShortcutCodeInput(alias) else ""
            codesBuilder[tool.id] = normalized
            enabledBuilder[tool.id] = normalized.isNotEmpty()
        }
    }

    private fun loadTaskerIntentAliases(
        codesBuilder: MutableMap<String, String>,
        enabledBuilder: MutableMap<String, Boolean>,
    ) {
        if (!taskerInstalled) return
        userPreferences.getTaskerIntentTools().forEach { tool ->
            val alias = userPreferences.getAliasCode(tool.id).orEmpty().trim()
            val normalized = if (isValidGeneralAliasCode(alias)) normalizeShortcutCodeInput(alias) else ""
            codesBuilder[tool.id] = normalized
            enabledBuilder[tool.id] = normalized.isNotEmpty()
        }
    }

    private fun loadToolAlias(
        toolAliasId: String,
        codesBuilder: MutableMap<String, String>,
        enabledBuilder: MutableMap<String, Boolean>,
    ) {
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
        codesBuilder[toolAliasId] = normalizedAlias
        enabledBuilder[toolAliasId] = normalizedAlias.isNotEmpty()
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
                } else if (targetId == WEATHER_ALIAS_FEATURE_ID) {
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

    fun isAliasEnabled(target: SearchTarget): Boolean {
        val id = target.getId()
        return aliasEnabled[id] ?: getAlias(target).isNotEmpty()
    }

    fun getFeatureAliasDefinition(featureId: String): FeatureAliasDefinition? =
        FEATURE_ALIAS_DEFINITIONS_BY_ID[featureId]

    fun detectAliasAtStart(query: String): Pair<String, AliasTarget>? {
        // A leading alias needs a word followed by whitespace; skip building the table otherwise.
        if (!hasWhitespaceAfterFirstToken(query)) return null
        ensureInitialized()

        val match = AliasParser.detectPrefixAlias(query, leadingAliases()) ?: return null
        return Pair(match.queryWithoutAlias, match.target)
    }

    private fun hasWhitespaceAfterFirstToken(query: String): Boolean {
        val len = query.length
        var i = 0
        while (i < len && query[i].isWhitespace()) i++
        if (i == len) return false
        while (i < len) {
            if (query[i].isWhitespace()) return true
            i++
        }
        return false
    }

    private fun leadingAliases(): Map<String, AliasTarget> {
        val targets = searchTargetsProvider()
        val codes = aliasCodes
        val enabled = aliasEnabled
        val hasLlmApiKey = aiSearchHandler.hasLlmApiKeyCached()
        val tasker = taskerInstalled
        cachedPrefixAliases?.let { cached ->
            if (cached.matches(targets, codes, enabled, hasLlmApiKey, tasker)) return cached.aliases
        }
        val aliases = HashMap<String, AliasTarget>(codes.size + 16)
        collectLeadingSearchTargetAliases(aliases, targets, codes, enabled, hasLlmApiKey)
        collectLeadingFeatureAliases(aliases, codes)
        collectLeadingSectionAliases(aliases, codes, enabled)
        collectLeadingCustomToolAliases(aliases, codes, enabled)
        collectLeadingTaskerIntentAliases(aliases, codes, enabled, tasker)
        cachedPrefixAliases = CachedAliasMap(targets, codes, enabled, hasLlmApiKey, tasker, aliases)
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
                SearchEngine.values().map { SearchTarget.Engine(it) }
            }
        for (target in targets) {
            if (target is SearchTarget.Engine &&
                target.engine == SearchEngine.DIRECT_SEARCH &&
                !hasLlmApiKey
            ) {
                continue
            }
            val id = target.getId()
            val code =
                codes[id]
                    ?: when (target) {
                        is SearchTarget.Engine -> userPreferences.getAliasCode(target.engine)
                        is SearchTarget.Browser -> userPreferences.getAliasCode(id).orEmpty()
                        is SearchTarget.Custom -> userPreferences.getAliasCode(id).orEmpty()
                    }
            if (enabled[id] == false || code.isEmpty()) continue

            splitAliasCodes(code).forEach { aliases[it] = AliasTarget.Search(target) }
        }
    }

    private fun collectLeadingFeatureAliases(
        aliases: MutableMap<String, AliasTarget>,
        codes: Map<String, String>,
    ) {
        TOOL_ALIAS_IDS.forEach { featureAliasId ->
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
        tasker: Boolean,
    ) {
        if (!tasker) return
        codes.forEach { (id, alias) ->
            if (id.startsWith("tasker_intent:") && alias.isNotEmpty() && enabled[id] == true) {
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
