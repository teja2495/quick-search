package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.featureFlags.FeatureFlag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One decision model is used everywhere, so every screen that shows it reads this shared value. */
internal object DecisionModelStore {
    data class Snapshot(
        val isLoaded: Boolean = false,
        /** The user's own pick, or null to follow the default. */
        val selection: LlmModelSelection? = null,
        val modelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>> = emptyMap(),
    )

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot = _snapshot.asStateFlow()

    /** Publishes the saved pick and lists right away, then refreshes the live lists of [providerIds]. */
    suspend fun load(
        context: Context,
        providerIds: Set<QuickAnswerLlmProviderId>,
    ) = withContext(Dispatchers.IO) {
        val preferences = UserAppPreferences(context)
        DecisionModelCatalogCache.restore(context)
        val selection = preferences.getDecisionModelSelection()
        val saved =
            providerIds
                .associateWith { DecisionModelCatalogCache.get(it) ?: DecisionModelCatalog.knownModels(it) }
                .filterValues { it.isNotEmpty() }
        _snapshot.update {
            it.copy(isLoaded = true, selection = selection, modelsByProvider = it.modelsByProvider + saved)
        }
        coroutineScope {
            providerIds
                .filter(DecisionModelCatalog::hasLiveCatalog)
                .map { providerId ->
                    async {
                        val models = fetch(context, preferences, providerId)
                        _snapshot.update { it.copy(modelsByProvider = it.modelsByProvider + (providerId to models)) }
                    }
                }.awaitAll()
        }
    }

    /** Falls back to the last saved list, and to an empty one so a failed load stops the spinner. */
    private suspend fun fetch(
        context: Context,
        preferences: UserAppPreferences,
        providerId: QuickAnswerLlmProviderId,
    ): List<LlmTextModel> {
        val apiKey = preferences.getLlmApiKey(providerId)?.trim().orEmpty()
        val fetched =
            if (apiKey.isEmpty()) {
                null
            } else {
                DecisionModelCatalogCache
                    .fetchIfNeeded(context, providerId, LlmModelCatalogCache.SETTINGS_MAX_AGE_MS) {
                        DecisionModelCatalog.fetch(providerId, apiKey)
                    }.getOrNull()
            }
        return fetched ?: DecisionModelCatalogCache.get(providerId) ?: DecisionModelCatalog.knownModels(providerId)
    }

    suspend fun select(
        context: Context,
        selection: LlmModelSelection,
    ) {
        _snapshot.update { it.copy(selection = selection) }
        withContext(Dispatchers.IO) { UserAppPreferences(context).setDecisionModelSelection(selection) }
    }
}

internal data class DecisionModelState(
    val selection: LlmModelSelection?,
    val isLoading: Boolean,
    val providerIds: Set<QuickAnswerLlmProviderId>,
    val modelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>>,
    val onSelect: (LlmModelSelection) -> Unit,
) {
    val selectedModelName: String?
        get() =
            selection?.let { selected ->
                modelsByProvider[selected.providerId]?.firstOrNull { it.id == selected.modelId }?.displayName
                    ?: selected.modelId
            }
}

/** The decision model in use, or null when no configured provider has a Decisions API. */
@Composable
internal fun rememberDecisionModelState(configuredProviderIds: Set<QuickAnswerLlmProviderId>): DecisionModelState? {
    if (!FeatureFlag.DECISION_MODEL.isEnabled) return null
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val providerIds =
        remember(configuredProviderIds) { configuredProviderIds.filterTo(mutableSetOf(), DecisionModelCatalog::supports) }
    val snapshot by DecisionModelStore.snapshot.collectAsState()
    LaunchedEffect(providerIds) {
        if (providerIds.isNotEmpty()) DecisionModelStore.load(context, providerIds)
    }
    if (providerIds.isEmpty()) return null
    return remember(context, scope, providerIds, snapshot) {
        val selection =
            if (snapshot.isLoaded) {
                DecisionModelCatalog.resolveSelection(snapshot.selection, providerIds, snapshot.modelsByProvider)
            } else {
                null
            }
        DecisionModelState(
            selection = selection,
            isLoading = selection == null && providerIds.any { it !in snapshot.modelsByProvider },
            providerIds = providerIds,
            modelsByProvider = snapshot.modelsByProvider,
            onSelect = { scope.launch { DecisionModelStore.select(context, it) } },
        )
    }
}

/** The selected decision model and its provider, on one line. */
@Composable
internal fun decisionModelSummary(state: DecisionModelState): String {
    val selection = state.selection
    val name = state.selectedModelName
    return if (selection == null || name == null) {
        stringResource(R.string.settings_select_model)
    } else {
        stringResource(R.string.common_dot_separated, name, aiProviderDisplayName(selection.providerId))
    }
}

@Composable
internal fun DecisionModelPickerDialog(
    state: DecisionModelState,
    onDismiss: () -> Unit,
) {
    val providerId = state.selection?.providerId ?: state.providerIds.first()
    ModelPickerDialog(
        selectedModelId = state.selection?.modelId.orEmpty(),
        models = state.modelsByProvider[providerId].orEmpty(),
        groundingEnabled = false,
        onGroundingChange = {},
        onModelSelected = { state.onSelect(LlmModelSelection(providerId, it)) },
        onProviderModelSelected = { id, modelId -> state.onSelect(LlmModelSelection(id, modelId)) },
        onDismiss = onDismiss,
        showGroundingToggle = false,
        selectedProviderId = providerId,
        modelsByProvider = state.modelsByProvider,
        configuredProviderIds = state.providerIds,
        featuredModels = { _, models -> models },
    )
}
