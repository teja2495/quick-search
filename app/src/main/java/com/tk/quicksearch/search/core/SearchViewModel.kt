package com.tk.quicksearch.search.core
import com.tk.quicksearch.search.nudge.NudgeCoordinator
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.app.startup.StartupTrace
import com.tk.quicksearch.app.LauncherIconManager
import com.tk.quicksearch.search.apps.AppSuggestionSelector
import com.tk.quicksearch.shared.ui.components.AppMessages
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tk.quicksearch.app.AppUpdateState
import com.tk.quicksearch.search.appSettings.AppSettingsRepository
import com.tk.quicksearch.search.data.appShortcutRepository.AppShortcutRepository
import com.tk.quicksearch.search.data.AppsRepository
import com.tk.quicksearch.search.data.CalendarRepository
import com.tk.quicksearch.search.data.ContactRepository
import com.tk.quicksearch.search.data.FileSearchRepository
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.data.userAppPreferences.StartupPreferencesFacade
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.noted.NotedEndAlias
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsRepository
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.other.OtherSearchItemId
import com.tk.quicksearch.search.other.ScreenTimeRepository
import com.tk.quicksearch.search.startup.StartupHomeSurfaceSnapshot
import com.tk.quicksearch.search.startup.StartupSurfaceStore
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import com.tk.quicksearch.shared.util.isLowRamDevice
import com.tk.quicksearch.tools.extensions.ExtensionResult
import com.tk.quicksearch.tools.extensions.ExtensionSearchCoordinator
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import com.tk.quicksearch.tools.quickAnswer.QuickSearchHelp
import com.tk.quicksearch.tools.speedTest.SpeedTestStatus
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.jvm.JvmName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
class SearchViewModel(
        application: Application,
) : AndroidViewModel(application),
    SearchViewModelPreferencesApi,
    SearchViewModelNavigationApi,
    SearchViewModelManagementApi,
    SearchViewModelContactActionsApi,
    SearchViewModelSearchEngineApi {
    internal val appContext = application.applicationContext
    internal val userPreferences = UserAppPreferences(appContext)
    private val startupSurfaceStore = StartupSurfaceStore(appContext)
    private val initialState =
        StartupTrace.section("QS.Startup.ViewModel.InitialState") {
            userPreferences.applyDefaultLauncherPreferencesIfNeeded(
                appContext.cachedDefaultHomeAppStatus(),
            )
            SearchViewModelInitialStateFactory.create(
                appContext = appContext,
                startupPreferencesReader = userPreferences,
                startupSurfaceStore = startupSurfaceStore,
                inMemoryRetainedQuery = inMemoryRetainedQuery,
            )
        }
    private val instantStartupSurfaceEnabled = initialState.instantStartupSurfaceEnabled
    private val initialResultsState = initialState.resultsState
    private val initialConfigState = initialState.configState
    private val repository by lazy { AppsRepository(appContext) }
    private val appShortcutRepository by lazy {
        AppShortcutRepository.getInstance(appContext)
    }
    private val calendarRepository by lazy { CalendarRepository(appContext) }
    private val contactRepository by lazy { ContactRepository(appContext) }
    private val fileRepository by lazy { FileSearchRepository(appContext) }
    private val notesRepository by lazy { NotesRepository(appContext) }
    internal val screenTimeRepository by lazy { ScreenTimeRepository(appContext) }
    internal var screenTimeSearchJob: Job? = null
    @Volatile
    internal var hasScreenTimeResultForCurrentSearch = false
    private val settingsShortcutRepository by lazy {
        DeviceSettingsRepository(appContext)
    }
    private val appSettingsRepository by lazy {
        AppSettingsRepository(appContext)
    }
    internal val launcherIconManager by lazy { LauncherIconManager(appContext) }
    private val contactPreferences by lazy {
        com.tk.quicksearch.search.data.preferences.ContactPreferences(
                appContext,
        )
    }
    private val permissionManager by lazy {
        PermissionManager(contactRepository, calendarRepository, fileRepository, userPreferences) {
            com.tk.quicksearch.search.noted.NotedIntegration.ensureChecked(appContext)
        }
    }
    private val searchOperations by lazy { SearchOperations(contactRepository) }
    // UI state is split into four flows so typing only copies SearchResultsState. The other three
    // change on settings or permission updates. [uiState] combines them for consumers.
    // Hot path — updated on every keystroke
    internal val _resultsState = MutableStateFlow(initialResultsState)
    val resultsState: StateFlow<SearchResultsState> = _resultsState.asStateFlow()
    // Updated only when OS grants/revokes a permission
    private val _permissionState = MutableStateFlow(initialState.permissionState)
    val permissionState: StateFlow<SearchPermissionState> = _permissionState.asStateFlow()
    // Updated only when the user changes settings
    private val _featureState =
            MutableStateFlow(initialState.featureState)
    val featureState: StateFlow<SearchFeatureState> = _featureState.asStateFlow()
    // Updated only when appearance/display prefs change
    internal val _configState = MutableStateFlow(initialConfigState)
    val configState: StateFlow<SearchUiConfigState> = _configState.asStateFlow()
    // Emits once after each external navigation action (app launch, contact open, etc.)
    // UI collects this to trigger auto-close when the setting is enabled.
    private val _externalNavigationEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val externalNavigationEvent: SharedFlow<Unit> = _externalNavigationEvent.asSharedFlow()
    /** Read-only aggregate of the four sub-state flows, rebuilt whenever any of them changes. */
    val uiState: StateFlow<SearchUiState> =
            combine(
                            _resultsState,
                            _permissionState,
                            _featureState,
                            _configState,
                    ) { results, permissions, features, config ->
                        SearchUiState(
                                results = results,
                                permissions = permissions,
                                features = features,
                                config = config,
                        )
                    }
                    .stateIn(
                            scope = viewModelScope,
                            started = SharingStarted.Eagerly,
                            initialValue =
                                            SearchUiState(
                                            results = initialResultsState,
                                            permissions = initialState.permissionState,
                                            features = initialState.featureState,
                                            config = initialConfigState,
                                    ),
                    )
    internal enum class ActiveInformationCard {
        QUICK_ANSWER,
        CALCULATOR,
        CURRENCY_CONVERTER,
        WORD_CLOCK,
        DICTIONARY,
        WEATHER,
        SPEED_TEST,
        PLACE_FINDER,
        EXTENSION,
    }
    private val startupDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val runtimeState =
            SearchRuntimeState(
                    prefCache =
                            SearchPreferenceCache(
                                    clearQueryOnLaunch = initialConfigState.clearQueryOnLaunch,
                            ),
                    clearQueryOnLaunch = initialConfigState.clearQueryOnLaunch,
                    appGridColumns = AppColumns.Default,
                    wallpaperBackgroundAlpha = UiPreferences.DEFAULT_WALLPAPER_BACKGROUND_ALPHA,
                    wallpaperBlurRadius = UiPreferences.DEFAULT_WALLPAPER_BLUR_RADIUS,
                    overlayThemeIntensity = UiPreferences.DEFAULT_OVERLAY_THEME_INTENSITY,
                    fontScaleMultiplier = UiPreferences.DEFAULT_FONT_SCALE_MULTIPLIER,
                    useSystemFont = false,
            )
    private val startupState = SearchViewModelStartupState()
    private var cachedAllSearchableApps: List<AppInfo>
        get() = runtimeState.cachedAllSearchableApps
        set(value) {
            runtimeState.cachedAllSearchableApps = value
        }
    private var startupConfig: StartupPreferencesFacade.StartupConfig?
        get() = runtimeState.startupConfig
        set(value) {
            runtimeState.startupConfig = value
        }
    private val hasStartedStartupPhases: AtomicBoolean
        get() = runtimeState.hasStartedStartupPhases
    private var resumeNeedsStaticDataRefresh: Boolean
        get() = startupState.resumeNeedsStaticDataRefresh
        set(value) {
            startupState.resumeNeedsStaticDataRefresh = value
        }
    private var lastBrowserTargetRefreshMs: Long
        get() = startupState.lastBrowserTargetRefreshMs
        set(value) {
            startupState.lastBrowserTargetRefreshMs = value
        }
    private val uiStateMutationLock = ReentrantLock()
    internal fun updateResultsState(updater: (SearchResultsState) -> SearchResultsState) {
        uiStateMutationLock.withLock {
            val currentResults = _resultsState.value
            val updatedResults = updater(currentResults)
            if (updatedResults === currentResults) return
            val nextResults =
                    if (isStartupComplete) {
                        visibilityStateResolver.applyToResults(
                                results = updatedResults,
                                permissions = _permissionState.value,
                                features = _featureState.value,
                                config = _configState.value,
                        )
                    } else {
                        updatedResults
                    }
            if (nextResults != currentResults) _resultsState.value = nextResults
            if ((nextResults.contactResults.isNotEmpty() || nextResults.pinnedContacts.isNotEmpty()) &&
                _permissionState.value.hasContactPermission && !_configState.value.showContactActionHint &&
                !userPreferences.hasSeenContactActionHint()
            ) _configState.value = _configState.value.copy(showContactActionHint = true)
        }
    }
    private fun updatePermissionState(updater: (SearchPermissionState) -> SearchPermissionState) {
        uiStateMutationLock.withLock { _permissionState.update(updater) }
    }
    private fun updateFeatureState(updater: (SearchFeatureState) -> SearchFeatureState) {
        uiStateMutationLock.withLock { _featureState.update(updater) }
    }
    internal fun updateConfigState(updater: (SearchUiConfigState) -> SearchUiConfigState) {
        uiStateMutationLock.withLock { _configState.update(updater) }
    }
    private fun updateUiState(updater: (SearchUiState) -> SearchUiState) {
        uiStateMutationLock.withLock {
            val currentResults = _resultsState.value
            val currentPermissions = _permissionState.value
            val currentFeatures = _featureState.value
            val currentConfig = _configState.value
            // Apply a whole-state updater, then split the result back into the four flows.
            val before =
                    SearchUiState(
                            results = currentResults,
                            permissions = currentPermissions,
                            features = currentFeatures,
                            config = currentConfig,
                    )
            val withHint =
                    SearchStateExtractor.applyContactActionHint(
                            updated = updater(before),
                            hasSeenContactActionHint = userPreferences.hasSeenContactActionHint(),
                    )
            val after = if (isStartupComplete) applyVisibilityStates(withHint) else withHint
            // Write back each sub-state only if it actually changed
            val newResults = SearchStateExtractor.extractResultsState(after)
            if (newResults != currentResults) _resultsState.value = newResults
            val newPermissions = SearchStateExtractor.extractPermissionState(after)
            if (newPermissions != currentPermissions) _permissionState.value = newPermissions
            val newFeatures = SearchStateExtractor.extractFeatureState(after)
            if (newFeatures != currentFeatures) _featureState.value = newFeatures
            val newConfig = SearchStateExtractor.extractConfigState(after)
            if (newConfig != currentConfig) _configState.value = newConfig
        }
    }
    private fun currentSearchState(): SearchUiState =
        SearchUiState(
            results = _resultsState.value,
            permissions = _permissionState.value,
            features = _featureState.value,
            config = _configState.value,
        )

    private val handlers: SearchHandlerContainer by lazy { SearchHandlerContainer(application = application, appContext = appContext, userPreferences = userPreferences, scope = viewModelScope, repository = repository, contactRepository = contactRepository, fileRepository = fileRepository, calendarRepository = calendarRepository, notesRepository = notesRepository, appShortcutRepository = appShortcutRepository, settingsShortcutRepository = settingsShortcutRepository, appSettingsRepository = appSettingsRepository, permissionManager = permissionManager, searchOperations = searchOperations, startupDispatcher = startupDispatcher, updateUiState = this::updateUiState, updateResultsState = this::updateResultsState, updateConfigState = this::updateConfigState, refreshSecondarySearches = this::refreshSecondarySearches, refreshAppShortcutsState = this::refreshAppShortcutsState, refreshAppSuggestions = this::refreshAppSuggestions, refreshDerivedState = this::refreshDerivedState, showToast = this::showToast, currentStateProvider = ::currentSearchState, isLowRamDevice = isLowRamDevice(appContext), onQuickAnswerHandlerCreated = { aiFlow -> specialFlowsDelegate.setupQuickAnswerStateListener(aiFlow) }, getDirectDialEnabled = { directDialEnabled }, getHasSeenDirectDialChoice = { hasSeenDirectDialChoice }, clearQuery = this::onNavigationTriggered, externalNavigation = { _externalNavigationEvent.tryEmit(Unit) }, onRequestQuickAnswer = { query, addToSearchHistory -> shouldRecordPendingQuickAnswerQueryInHistory = addToSearchHistory; handlers.quickAnswerHandler.requestQuickAnswer(query) }, showFormattedToast = { resId, formatArg -> showToast(runCatching { if (formatArg != null) getApplication<Application>().getString(resId, formatArg) else getApplication<Application>().getString(resId) }.getOrElse { getApplication<Application>().getString(resId) }) }) }
    private val startupCoordinator by lazy { SearchStartupCoordinator(scope = viewModelScope, hasStartedStartupPhases = hasStartedStartupPhases, updateStartupPhase = { phase -> updateConfigState { it.copy(startupPhase = phase) } }, shouldReserveKeyboardStartupWindow = { openKeyboardOnLaunch }, loadCacheAndMinimalPrefsBlock = this::loadCacheAndMinimalPrefs, loadRemainingStartupPreferencesBlock = this::loadRemainingStartupPreferences, launchDeferredInitializationBlock = this::launchDeferredInitialization, onStartBackgroundPrefetchBlock = { startupLifecycleDelegate.startStartupBackgroundPrefetch() }, onKeyboardWindowEndBlock = { startupLifecycleDelegate.publishPendingSnapshotSuggestions() }) }
    private val toolCoordinator by lazy { SearchToolCoordinator(appContext = appContext, scope = viewModelScope, workerDispatcher = Dispatchers.Default, userPreferences = userPreferences, currencyConverterHandler = handlers.currencyConverterHandler, worldClockHandler = handlers.worldClockHandler, dictionaryHandler = handlers.dictionaryHandler, weatherHandler = handlers.weatherHandler, placeFinderHandler = { handlers.placeFinderHandler }, speedTestClient = { handlers.speedTestClient }, toolAliasStateProvider = { ToolAliasState(lockedToolMode = lockedToolMode, lockedCurrencyConverterAlias = lockedCurrencyConverterAlias, lockedWorldClockAlias = lockedWorldClockAlias, lockedDictionaryAlias = lockedDictionaryAlias, lockedWeatherAlias = lockedWeatherAlias, lockedPlaceFinderAlias = lockedPlaceFinderAlias, lockedCustomToolId = lockedCustomToolId) }, hasApiKeyProvider = { _featureState.value.hasApiKey }, currentResultsProvider = { _resultsState.value }, currentQueryProvider = { _resultsState.value.query }, clearInformationCardsExcept = this::clearInformationCardsExcept, updateResultsState = this::updateResultsState, showToast = this::showToast, setQuery = this::onQueryChange) }
    private val extensionCoordinator by lazy { ExtensionSearchCoordinator(scope = viewModelScope, workerDispatcher = Dispatchers.Default, appContext = appContext, lockedExtension = { lockedExtension }, currentQuery = { _resultsState.value.query }, currentResults = { _resultsState.value }, clearInformationCardsExcept = this::clearInformationCardsExcept, updateResultsState = this::updateResultsState) }
    private val queryCoordinator by lazy { SearchQueryCoordinator(scope = viewModelScope, workerDispatcher = Dispatchers.Default, handlers = handlers, toolCoordinator = toolCoordinator, extensionCoordinator = extensionCoordinator, userPreferences = userPreferences, appSearchDebounceMs = APP_SEARCH_DEBOUNCE_MS, aliasStateProvider = { SearchQueryAliasState(lockedShortcutTarget = lockedShortcutTarget, lockedAliasSearchSection = lockedAliasSearchSection, lockedToolMode = lockedToolMode, lockedCurrencyConverterAlias = lockedCurrencyConverterAlias, lockedWorldClockAlias = lockedWorldClockAlias, lockedDictionaryAlias = lockedDictionaryAlias, lockedWeatherAlias = lockedWeatherAlias, lockedPlaceFinderAlias = lockedPlaceFinderAlias, lockedCustomToolId = lockedCustomToolId, lockedTaskerIntentId = lockedTaskerIntentId, lockedExtension = lockedExtension) }, updateAliasState = { state -> lockedShortcutTarget = state.lockedShortcutTarget; lockedAliasSearchSection = state.lockedAliasSearchSection; lockedToolMode = state.lockedToolMode; lockedCurrencyConverterAlias = state.lockedCurrencyConverterAlias; lockedWorldClockAlias = state.lockedWorldClockAlias; lockedDictionaryAlias = state.lockedDictionaryAlias; lockedWeatherAlias = state.lockedWeatherAlias; lockedPlaceFinderAlias = state.lockedPlaceFinderAlias; lockedCustomToolId = state.lockedCustomToolId; lockedTaskerIntentId = state.lockedTaskerIntentId; lockedExtension = state.lockedExtension }, currentResultsStateProvider = { _resultsState.value }, updateUiState = this::updateUiState, updateResultsState = this::updateResultsState, clearInformationCardsExcept = this::clearInformationCardsExcept, getSearchableAppsSnapshot = this::getSearchableAppsSnapshot, getGridItemCount = this::getGridItemCount, loadAppShortcuts = this::loadAppShortcuts, refreshRecentItems = this::refreshRecentItems, refreshAliasRecentItems = this::refreshAliasRecentItems, setAliasFileTypeFilter = { historyDelegate.setAliasFileTypeFilter(it) }) }
    internal val visibilityStateResolver by lazy { SearchVisibilityStateResolver() }
    internal val appSuggestionSelector by lazy { AppSuggestionSelector() }
    private val historyDelegate by lazy { SearchHistoryDelegate(scope = viewModelScope, userPreferences = userPreferences, contactRepository = contactRepository, fileRepository = fileRepository, settingsSearchHandler = handlers.settingsSearchHandler, appShortcutSearchHandler = handlers.appShortcutSearchHandler, appSettingsSearchHandler = handlers.appSettingsSearchHandler, calendarRepository = calendarRepository, notesRepository = notesRepository, reminderRepository = ReminderRepository(appContext), featureStateProvider = { _featureState.value }, configStateProvider = { _configState.value }, currentQueryProvider = { uiState.value.query }, updateResultsState = this::updateResultsState, updateUiState = this::updateUiState) }
    private val contactActionsDelegate by lazy { SearchContactActionsDelegate(appContext = appContext, scope = viewModelScope, userPreferences = userPreferences, contactPreferences = contactPreferences, contactRepository = contactRepository, contactActionHandler = handlers.contactActionHandler, permissionStateProvider = { _permissionState.value }, quickAnswerActiveProvider = { isQuickAnswerActive() }, currentQueryProvider = { uiState.value.query }, updateResultsState = this::updateResultsState, updateConfigState = this::updateConfigState, showToastRes = this::showToast, setDirectDialEnabled = this::setDirectDialEnabled, handleOptionalPermissionChange = this::handleOptionalPermissionChange) }
    private val staticDataDelegate by lazy { SearchStaticDataDelegate(scope = viewModelScope, userPreferences = userPreferences, repository = repository, appShortcutRepository = appShortcutRepository, contactRepository = contactRepository, fileRepository = fileRepository, calendarRepository = calendarRepository, handlersProvider = { handlers }, resultsStateProvider = { _resultsState.value }, hasCalendarPermission = this::hasCalendarPermission, updateUiState = this::updateUiState, updateResultsState = this::updateResultsState, updatePermissionState = this::updatePermissionState, showToastRes = this::showToast, refreshRecentItems = this::refreshRecentItems) }
    private val dataRefreshController by lazy { SearchDataRefreshController(scope = viewModelScope, appContext = appContext, staticDataDelegate = staticDataDelegate, stepsProvider = { dataRefreshSteps(_featureState.value.disabledSections, _permissionState.value) }, refreshNotes = { managementApiDelegate.refreshNotes() }, showToastRes = this::showToast) }
    /** Progress of Settings > Refresh Data while it runs, otherwise null. */
    val dataRefreshProgress: StateFlow<DataRefreshProgress?> get() = dataRefreshController.progress
    /** Reloads every search data source one after another; ignored while a refresh is running. */
    fun refreshAllData() = dataRefreshController.refreshAll()
    private val legacyPreferenceState =
        SearchViewModelLegacyPreferenceState(clearQueryOnLaunch = initialConfigState.clearQueryOnLaunch)
    private val preferencesStateAccess =
        SearchViewModelPreferencesStateAccess(
            state = legacyPreferenceState,
            computeEffectiveIsDarkMode = this::computeEffectiveIsDarkMode,
            applyLauncherIconSelection = { selection ->
                if (selection == null) {
                    applyLauncherIconSelection()
                } else {
                    applyLauncherIconSelection(selection)
                }
            },
            saveStartupSurfaceSnapshotCallback = this::saveStartupSurfaceSnapshotAsync,
        )
    private val preferencesDelegate by lazy { SearchPreferencesDelegate(scope = viewModelScope, applicationProvider = { getApplication() }, userPreferences = userPreferences, quickAnswerHandler = handlers.quickAnswerHandler, searchEngineManager = handlers.searchEngineManager, iconPackHandler = handlers.iconPackHandler, secondarySearchOrchestrator = handlers.secondarySearchOrchestrator, resultsStateProvider = { _resultsState.value }, updateUiState = this::updateUiState, updateConfigState = this::updateConfigState, updateFeatureState = this::updateFeatureState, updateResultsState = this::updateResultsState, refreshAppSuggestions = { refreshAppSuggestions() }, refreshApps = { refreshApps(forceUiUpdate = true) }, refreshRecentItems = this::refreshRecentItems, refreshCalendarEvents = this::loadPinnedAndExcludedCalendarEvents, stateAccess = preferencesStateAccess) }
    private val startupLifecycleStateAccess =
        SearchViewModelStartupLifecycleStateAccess(
            startupState = startupState,
            directDialEnabledProvider = { legacyPreferenceState.directDialEnabled },
            setDirectDialEnabled = { legacyPreferenceState.directDialEnabled = it },
        )
    private val startupLifecycleDelegate by lazy { SearchStartupLifecycleDelegate(scope = viewModelScope, applicationProvider = { getApplication() }, repository = repository, userPreferences = userPreferences, handlersProvider = { handlers }, resultsStateProvider = { _resultsState.value }, permissionStateProvider = { _permissionState.value }, configStateProvider = { _configState.value }, stateAccess = startupLifecycleStateAccess, getStartupConfig = { startupConfig }, setStartupConfig = { startupConfig = it }, setPrefCache = { prefCache = it }, readStartupPreferencesSnapshot = this::startupPreferencesSnapshot, readLoadedPreferencesSnapshot = this::loadedPreferencesSnapshot, updatePermissionState = this::updatePermissionState, updateFeatureState = this::updateFeatureState, updateResultsState = this::updateResultsState, updateUiState = this::updateUiState, updateConfigState = this::updateConfigState, applyVisibilityStates = this::applyVisibilityStates, hasContactPermission = this::hasContactPermission, hasFilePermission = this::hasFilePermission, hasCalendarPermission = this::hasCalendarPermission, clearQuery = this::clearQuery, refreshApps = { refreshApps() }, refreshAppSuggestions = { refreshAppSuggestions() }, warmSearchableAppsSnapshot = this::warmSearchableAppsSnapshot, refreshSettingsState = { refreshSettingsState() }, refreshAppShortcutsState = { refreshAppShortcutsState() }, refreshAppShortcutsStateFromBackground = { staticDataDelegate.refreshAppShortcutsStateFromBackground() }, refreshDerivedState = this::refreshDerivedState, refreshPostStartupState = this::refreshPostStartupState, saveStartupSurfaceSnapshotAsync = this::saveStartupSurfaceSnapshotAsync, applyPreferenceCacheToLegacyVars = this::applyPreferenceCacheToLegacyVars, applyLauncherIconSelection = this::applyLauncherIconSelection, refreshRecentItems = this::refreshRecentItems, computeRecentItems = historyDelegate::computeRecentItems, publishPrefetchedRecentItems = historyDelegate::publishPrefetchedRecentItems, awaitRecentItemsReady = historyDelegate::awaitRecentItemsReady, getGridItemCount = this::getGridItemCount, selectSuggestedApps = this::extractSuggestedApps, shouldShowSearchBarWelcome = this::shouldShowSearchBarWelcome, loadApps = { staticDataDelegate.loadAppsForStartup() }, loadSettingsShortcuts = this::loadSettingsShortcuts, loadAppSettings = { handlers.appSettingsSearchHandler.loadSettings() }, loadAppShortcuts = { staticDataDelegate.loadAppShortcutsForStartup() }, startupDispatcher = startupDispatcher, loadPinnedAndExcludedCalendarEvents = this::loadPinnedAndExcludedCalendarEvents, fetchCalendarHomeData = staticDataDelegate::fetchCalendarHomeData, publishCalendarHomeData = staticDataDelegate::publishCalendarHomeData, setDirectDialEnabled = this::setDirectDialEnabled, isQueryActive = { _resultsState.value.query.isNotBlank() }, rerunCurrentQuery = { queryCoordinator.rerunCurrentQuery() }, rerunCurrentQueryResolvingAliases = { queryCoordinator.rerunCurrentQueryResolvingAliases() }, startupSnapshotProvider = { initialState.startupSnapshot }, startFolderAvailabilityObserver = this::startFolderAvailabilityObserver) }
    internal val derivedStateDelegate: SearchDerivedStateDelegate by lazy { SearchDerivedStateDelegate(scope = viewModelScope, appContext = appContext, applicationProvider = { getApplication() }, startupSurfaceStore = startupSurfaceStore, userPreferences = userPreferences, handlersProvider = { handlers }, appSuggestionSelector = appSuggestionSelector, instantStartupSurfaceEnabled = instantStartupSurfaceEnabled, cachedAllSearchableAppsProvider = { cachedAllSearchableApps }, setCachedAllSearchableApps = { cachedAllSearchableApps = it }, resultsStateProvider = { _resultsState.value }, permissionStateProvider = { _permissionState.value }, featureStateProvider = { _featureState.value }, configStateProvider = { _configState.value }, updateResultsState = this::updateResultsState, updatePermissionState = this::updatePermissionState, updateConfigState = this::updateConfigState) }
    internal val nudgeCoordinator by lazy { NudgeCoordinator(scope = viewModelScope, userPreferences = userPreferences, onNudgeChanged = { nudge -> updateFeatureState { it.copy(nudge = nudge) } }) }
    private val specialFlowsDelegate by lazy { SearchViewModelSpecialFlowsDelegate(scope = viewModelScope, userPreferences = userPreferences, clearQuickAnswerState = { handlers.quickAnswerHandler.clearQuickAnswerState() }, cancelInactiveTools = toolCoordinator::cancelInactive, shouldRecordPendingQuickAnswerQueryInHistory = { shouldRecordPendingQuickAnswerQueryInHistory }, setShouldRecordPendingQuickAnswerQueryInHistory = { shouldRecordPendingQuickAnswerQueryInHistory = it }, updateResultsState = this::updateResultsState, updateConfigState = this::updateConfigState, updateFeatureState = this::updateFeatureState, resultsStateProvider = { _resultsState.value }) }
    private val taskerIntentDelegate by lazy { SearchTaskerIntentDelegate(scope = viewModelScope, appContext = appContext, userPreferences = userPreferences, aliasHandler = { handlers.aliasHandler }, quickAnswerHandler = { handlers.quickAnswerHandler }, featureStateProvider = { _featureState.value }, currentQueryProvider = { _resultsState.value.query }, lockedTaskerIntentIdProvider = { lockedTaskerIntentId }, updateFeatureState = this::updateFeatureState, clearQuery = this::clearQuery, showToast = this::showToast) }
    override val preferencesApiDelegate by lazy { SearchViewModelPreferencesApiDelegate(preferencesDelegate = preferencesDelegate, webSuggestionHandler = handlers.webSuggestionHandler, iconPackHandler = handlers.iconPackHandler, configStateProvider = { _configState.value }) }
    override val navigationApiDelegate by lazy { SearchViewModelNavigationApiDelegate(applicationProvider = { getApplication() }, navigationHandler = { handlers.navigationHandler }, userPreferences = userPreferences, resultsStateProvider = { _resultsState.value }, currentQueryProvider = { uiState.value.query }, onQueryChange = this::onQueryChange, updateResultsState = this::updateResultsState, onNavigationTriggered = this::onNavigationTriggered, showToastText = this::showToast) }
    override val managementApiDelegate by lazy { SearchViewModelManagementApiDelegate(scope = viewModelScope, userPreferences = userPreferences, resultsStateProvider = { _resultsState.value }, permissionStateProvider = { _permissionState.value }, historyDelegate = historyDelegate, staticDataDelegate = staticDataDelegate, appManager = { handlers.appManager }, contactManager = { handlers.contactManager }, fileManager = { handlers.fileManager }, settingsManager = { handlers.settingsManager }, calendarManager = { handlers.calendarManager }, reminderManager = { handlers.reminderManager }, appShortcutManager = { handlers.appShortcutManager }, notesRepository = { notesRepository }, appSearchManager = { handlers.appSearchManager }, updateUiState = this::updateUiState, updateFeatureState = this::updateFeatureState, legacyPreferenceState = legacyPreferenceState, lockedAliasSearchSectionProvider = { lockedAliasSearchSection }, refreshRecentItems = this::refreshRecentItems, refreshSecondarySearches = this::refreshSecondarySearches, refreshAppResults = { refreshAppSuggestions() }) }
    override val contactActionsApiDelegate by lazy { SearchViewModelContactActionsApiDelegate(userPreferences = userPreferences, resultsStateProvider = { _resultsState.value }, contactActionsDelegate = contactActionsDelegate, contactActionHandler = { handlers.contactActionHandler }, historyDelegate = historyDelegate, legacyPreferenceState = legacyPreferenceState, lockedAliasSearchSectionProvider = { lockedAliasSearchSection }, updateUiState = this::updateUiState) }
    override val searchEngineApiDelegate by lazy { SearchViewModelSearchEngineApiDelegate(scope = viewModelScope, userPreferences = userPreferences, aliasHandler = { handlers.aliasHandler }, sectionManager = { handlers.sectionManager }, messagingHandler = { handlers.messagingHandler }, searchEngineManager = { handlers.searchEngineManager }, quickAnswerHandler = { handlers.quickAnswerHandler }, releaseNotesHandler = { handlers.releaseNotesHandler }, permissionStateProvider = { _permissionState.value }, configStateProvider = { _configState.value }, updatePermissionState = this::updatePermissionState, updateConfigState = this::updateConfigState) }
    private var prefCache = SearchPreferenceCache(clearQueryOnLaunch = initialConfigState.clearQueryOnLaunch)
    private var enabledFileTypes by legacyPreferenceState::enabledFileTypes
    @set:JvmName("setShowFoldersLegacy")
    private var showFolders by legacyPreferenceState::showFolders
    @set:JvmName("setShowSystemFilesLegacy")
    private var showSystemFiles by legacyPreferenceState::showSystemFiles
    @set:JvmName("setFolderWhitelistPatternsLegacy")
    private var folderWhitelistPatterns by legacyPreferenceState::folderWhitelistPatterns
    @set:JvmName("setFolderBlacklistPatternsLegacy")
    private var folderBlacklistPatterns by legacyPreferenceState::folderBlacklistPatterns
    private var excludedFileExtensions by legacyPreferenceState::excludedFileExtensions
    @set:JvmName("setOneHandedModeLegacy")
    private var oneHandedMode by legacyPreferenceState::oneHandedMode
    @set:JvmName("setBottomSearchBarEnabledLegacy")
    private var bottomSearchBarEnabled by legacyPreferenceState::bottomSearchBarEnabled
    @set:JvmName("setUnifiedPinnedItemsEnabledLegacy")
    private var unifiedPinnedItemsEnabled by legacyPreferenceState::unifiedPinnedItemsEnabled
    @set:JvmName("setSearchHintsEnabledLegacy")
    private var searchHintsEnabled by legacyPreferenceState::searchHintsEnabled
    @set:JvmName("setSettingsIconEnabledLegacy")
    private var settingsIconEnabled by legacyPreferenceState::settingsIconEnabled
    @set:JvmName("setTopResultIndicatorEnabledLegacy")
    private var topResultIndicatorEnabled by legacyPreferenceState::topResultIndicatorEnabled
    @set:JvmName("setOpenTopResultUsingKeyboardEnabledLegacy")
    private var openTopResultUsingKeyboardEnabled by legacyPreferenceState::openTopResultUsingKeyboardEnabled
    @set:JvmName("setAccentColorModeLegacy")
    private var accentColorMode by legacyPreferenceState::accentColorMode
    @set:JvmName("setCustomAccentColorArgbLegacy")
    private var customAccentColorArgb by legacyPreferenceState::customAccentColorArgb
    private var openKeyboardOnLaunch by legacyPreferenceState::openKeyboardOnLaunch
    @set:JvmName("setOverlayModeEnabledLegacy")
    private var overlayModeEnabled by legacyPreferenceState::overlayModeEnabled
    private var autoCloseOverlay by legacyPreferenceState::autoCloseOverlay
    private var directDialEnabled by legacyPreferenceState::directDialEnabled
    @set:JvmName("setAssistantLaunchVoiceModeEnabledLegacy")
    private var assistantLaunchVoiceModeEnabled by legacyPreferenceState::assistantLaunchVoiceModeEnabled
    private var hasSeenDirectDialChoice by legacyPreferenceState::hasSeenDirectDialChoice
    @set:JvmName("setAppSuggestionsEnabledLegacy")
    private var appSuggestionsEnabled by legacyPreferenceState::appSuggestionsEnabled
    @set:JvmName("setShowAppLabelsLegacy")
    private var showAppLabels by legacyPreferenceState::showAppLabels
    @set:JvmName("setAppGridColumnsLegacy")
    private var appGridColumns by legacyPreferenceState::appGridColumns
    @set:JvmName("setAppIconSizeStepLegacy")
    private var appIconSizeStep by legacyPreferenceState::appIconSizeStep
    @set:JvmName("setAppIconShapeLegacy")
    private var appIconShape by legacyPreferenceState::appIconShape
    @set:JvmName("setLauncherAppIconLegacy")
    internal var launcherAppIcon by legacyPreferenceState::launcherAppIcon
    @set:JvmName("setThemedIconsEnabledLegacy")
    private var themedIconsEnabled by legacyPreferenceState::themedIconsEnabled
    @set:JvmName("setDeviceThemeEnabledLegacy")
    private var deviceThemeEnabled by legacyPreferenceState::deviceThemeEnabled
    @set:JvmName("setAmoledThemeEnabledLegacy")
    private var amoledThemeEnabled by legacyPreferenceState::amoledThemeEnabled
    @set:JvmName("setSearchChromeBlurEnabledLegacy")
    private var searchChromeBlurEnabled by legacyPreferenceState::searchChromeBlurEnabled
    @set:JvmName("setMaskUnsupportedIconPackIconsLegacy")
    private var maskUnsupportedIconPackIcons by legacyPreferenceState::maskUnsupportedIconPackIcons
    @set:JvmName("setWallpaperBackgroundAlphaLegacy")
    private var wallpaperBackgroundAlpha by legacyPreferenceState::wallpaperBackgroundAlpha
    @set:JvmName("setWallpaperBlurRadiusLegacy")
    private var wallpaperBlurRadius by legacyPreferenceState::wallpaperBlurRadius
    @set:JvmName("setAppThemeLegacy")
    private var appTheme by legacyPreferenceState::appTheme
    @set:JvmName("setOverlayThemeIntensityLegacy")
    private var overlayThemeIntensity by legacyPreferenceState::overlayThemeIntensity
    @set:JvmName("setFontScaleMultiplierLegacy")
    private var fontScaleMultiplier by legacyPreferenceState::fontScaleMultiplier
    @set:JvmName("setUseSystemFontLegacy")
    private var useSystemFont by legacyPreferenceState::useSystemFont
    @set:JvmName("setHomeTextColorOverrideLegacy")
    private var homeTextColorOverride by legacyPreferenceState::homeTextColorOverride
    @set:JvmName("setBackgroundSourceLegacy")
    private var backgroundSource by legacyPreferenceState::backgroundSource
    @set:JvmName("setCustomImageUriLegacy")
    private var customImageUri by legacyPreferenceState::customImageUri
    private var lockedShortcutTarget by legacyPreferenceState::lockedShortcutTarget
    private var lockedAliasSearchSection by legacyPreferenceState::lockedAliasSearchSection
    private var lockedToolMode by legacyPreferenceState::lockedToolMode
    private var lockedCurrencyConverterAlias by legacyPreferenceState::lockedCurrencyConverterAlias
    private var lockedWorldClockAlias by legacyPreferenceState::lockedWorldClockAlias
    private var lockedDictionaryAlias by legacyPreferenceState::lockedDictionaryAlias
    private var lockedWeatherAlias by legacyPreferenceState::lockedWeatherAlias
    private var lockedPlaceFinderAlias by legacyPreferenceState::lockedPlaceFinderAlias
    private var lockedCustomToolId by legacyPreferenceState::lockedCustomToolId
    private var lockedTaskerIntentId by legacyPreferenceState::lockedTaskerIntentId
    private var lockedExtension by legacyPreferenceState::lockedExtension
    private var clearQueryOnLaunch by legacyPreferenceState::clearQueryOnLaunch
    @set:JvmName("setAmazonDomainLegacy")
    private var amazonDomain by legacyPreferenceState::amazonDomain
    private var pendingNavigationClear: Boolean
        get() = startupState.pendingNavigationClear
        set(value) {
            startupState.pendingNavigationClear = value
        }
    private var isStartupComplete: Boolean
        get() = startupState.isStartupComplete
        set(value) {
            startupState.isStartupComplete = value
        }
    private fun applyPreferenceCacheToLegacyVars() {
        legacyPreferenceState.applyPreferenceCacheToLegacyVars(prefCache)
    }
    private fun startupPreferencesSnapshot() = SearchStartupPreferencesSnapshot(oneHandedMode = oneHandedMode, bottomSearchBarEnabled = bottomSearchBarEnabled, unifiedPinnedItemsEnabled = unifiedPinnedItemsEnabled, topResultIndicatorEnabled = topResultIndicatorEnabled, openTopResultUsingKeyboardEnabled = openTopResultUsingKeyboardEnabled, accentColorMode = accentColorMode, customAccentColorArgb = customAccentColorArgb, openKeyboardOnLaunch = openKeyboardOnLaunch, clearQueryOnLaunch = clearQueryOnLaunch, autoCloseOverlay = autoCloseOverlay, backgroundSource = backgroundSource, wallpaperBackgroundAlpha = wallpaperBackgroundAlpha, wallpaperBlurRadius = wallpaperBlurRadius, appTheme = appTheme, overlayThemeIntensity = overlayThemeIntensity, useSystemFont = useSystemFont, appIconSizeStep = appIconSizeStep, appIconShape = appIconShape, launcherAppIcon = launcherAppIcon, themedIconsEnabled = themedIconsEnabled, deviceThemeEnabled = deviceThemeEnabled, amoledThemeEnabled = amoledThemeEnabled, searchChromeBlurEnabled = searchChromeBlurEnabled, maskUnsupportedIconPackIcons = maskUnsupportedIconPackIcons, customImageUri = customImageUri)
    private fun loadedPreferencesSnapshot() = SearchLoadedPreferencesSnapshot(enabledFileTypes = enabledFileTypes, oneHandedMode = oneHandedMode, bottomSearchBarEnabled = bottomSearchBarEnabled, unifiedPinnedItemsEnabled = unifiedPinnedItemsEnabled, searchHintsEnabled = userPreferences.isSearchHintsEnabled(), cardLayoutEnabled = userPreferences.isCardLayoutEnabled(), settingsIconEnabled = userPreferences.isSettingsIconEnabled(), topResultIndicatorEnabled = topResultIndicatorEnabled, openTopResultUsingKeyboardEnabled = openTopResultUsingKeyboardEnabled, openKeyboardOnLaunch = openKeyboardOnLaunch, clearQueryOnLaunch = clearQueryOnLaunch, autoCloseOverlay = autoCloseOverlay, overlayModeEnabled = overlayModeEnabled, appSuggestionsEnabled = appSuggestionsEnabled, showAllAppsButton = userPreferences.shouldShowAllAppsButton(), includeNonLaunchableAppsInSearch = userPreferences.shouldIncludeNonLaunchableAppsInSearch(), selectedAppSuggestionTab = userPreferences.getSelectedAppSuggestionTab(), enabledAppSuggestionTabs = userPreferences.getEnabledAppSuggestionTabs(), showAppLabels = showAppLabels, appGridColumns = appGridColumns, appIconSizeStep = appIconSizeStep, appIconShape = appIconShape, launcherAppIcon = launcherAppIcon, themedIconsEnabled = themedIconsEnabled, deviceThemeEnabled = deviceThemeEnabled, amoledThemeEnabled = amoledThemeEnabled, searchChromeBlurEnabled = searchChromeBlurEnabled, maskUnsupportedIconPackIcons = maskUnsupportedIconPackIcons, backgroundSource = backgroundSource, wallpaperBackgroundAlpha = wallpaperBackgroundAlpha, wallpaperBlurRadius = wallpaperBlurRadius, appTheme = appTheme, overlayThemeIntensity = overlayThemeIntensity, fontScaleMultiplier = fontScaleMultiplier, useSystemFont = useSystemFont, customImageUri = customImageUri, showFolders = showFolders, showSystemFiles = showSystemFiles, folderWhitelistPatterns = folderWhitelistPatterns, folderBlacklistPatterns = folderBlacklistPatterns, excludedFileExtensions = excludedFileExtensions, amazonDomain = amazonDomain, directDialEnabled = directDialEnabled, assistantLaunchVoiceModeEnabled = assistantLaunchVoiceModeEnabled)
    private fun onNavigationTriggered() {
        pendingNavigationClear = true
        _externalNavigationEvent.tryEmit(Unit)
    }
    private fun showToast(messageResId: Int) {
        AppMessages.show(getApplication(), messageResId)
    }
    private fun showToast(message: String) {
        AppMessages.show(getApplication(), message)
    }
    private fun hasContactPermission(): Boolean = contactRepository.hasPermission()
    private fun hasFilePermission(): Boolean = fileRepository.hasPermission()
    private fun hasCalendarPermission(): Boolean = calendarRepository.hasPermission()
    @set:JvmName("setWallpaperAvailableLegacy")
    private var wallpaperAvailable: Boolean
        get() = startupState.wallpaperAvailable
        set(value) {
            startupState.wallpaperAvailable = value
        }
    private var shouldRecordPendingQuickAnswerQueryInHistory: Boolean
        get() = runtimeState.shouldRecordPendingQuickAnswerQueryInHistory
        set(value) {
            runtimeState.shouldRecordPendingQuickAnswerQueryInHistory = value
        }
    fun setWallpaperAvailable(available: Boolean) {
        startupLifecycleDelegate.setWallpaperAvailable(available)
    }
    fun markStartupCoreSurfaceReady() {
        startupLifecycleDelegate.markStartupCoreSurfaceReady()
    }
    fun handleOnStop() {
        // Nobody is watching a running speed test any more, and it uses a lot of data.
        if (_resultsState.value.speedTestState.status == SpeedTestStatus.Running) toolCoordinator.clearSpeedTest()
        startupLifecycleDelegate.handleOnStop()
    }
    fun handleInAppBrowserClosed() = startupLifecycleDelegate.handleInAppBrowserClosed()
    private val folderAvailabilityObserverStarted = AtomicBoolean(false)
    internal fun startFolderAvailabilityObserver() {
        if (folderAvailabilityObserverStarted.compareAndSet(false, true)) {
            managementApiDelegate.folderManager.observeAvailability(uiState)
        }
    }
    init {
        StartupTrace.section("QS.Startup.ViewModel.Init") {
            setupStartupHomeSurfaceCacheListener()
            setupReminderChangeListener()
            setupScreenTimeQueryListener()
        }
    }

    /**
     * Screen Time follows the query in state, not just typed text: clearing it on launch, an alias
     * or another action also changes it, and a pinned card hidden by a non-matching query must
     * come back. Posted to the main thread so the first load doesn't run during init.
     */
    private fun setupScreenTimeQueryListener() {
        viewModelScope.launch(Dispatchers.Main) {
            _resultsState.map { it.query }.distinctUntilChanged().collect { refreshScreenTimeResult(it) }
        }
    }

    /** Reminders also change from notification actions and settings, so refresh whenever they do. */
    private fun setupReminderChangeListener() {
        viewModelScope.launch {
            ReminderRepository.changes.drop(1).collect {
                handlers.pinningHandler.refreshPinnedReminders()
                handlers.secondarySearchOrchestrator.refreshSections(_resultsState.value.query, setOf(SearchSection.REMINDERS, SearchSection.NOTED))
                // The reminders shortcut's list with no query reloads on its own path.
                if (_resultsState.value.query.isBlank() && lockedAliasSearchSection == SearchSection.REMINDERS) {
                    refreshAliasRecentItems(SearchSection.REMINDERS)
                }
            }
        }
    }

    @OptIn(FlowPreview::class)
    private fun setupStartupHomeSurfaceCacheListener() {
        if (!instantStartupSurfaceEnabled) return
        viewModelScope.launch(Dispatchers.Default) {
            _resultsState
                .map { results ->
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
                    ).bounded()
                }
                .distinctUntilChanged()
                .drop(1)
                .debounce(100L)
                .collect {
                    if (isStartupComplete) {
                        saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
                    }
                }
        }
    }
    fun startStartupPhasesAfterFirstFrame() {
        startupCoordinator.startStartupPhases()
    }
    fun notifyStartupKeyboardVisible() = startupCoordinator.notifyStartupKeyboardVisible()
    private fun clearInformationCardsExcept(activeCard: ActiveInformationCard) {
        if (activeCard != ActiveInformationCard.EXTENSION) extensionCoordinator.cancel()
        specialFlowsDelegate.clearInformationCardsExcept(activeCard)
    }
    private suspend fun loadCacheAndMinimalPrefs() {
        startupLifecycleDelegate.loadCacheAndMinimalPrefs()
    }
    private suspend fun loadRemainingStartupPreferences() {
        startupLifecycleDelegate.loadRemainingStartupPreferences(this::applyStartupPreferences)
    }
    private fun applyStartupPreferences(prefs: StartupPreferencesFacade.StartupPreferences) {
        startupLifecycleDelegate.applyStartupPreferences(prefs)
    }
    private fun launchDeferredInitialization() {
        startupLifecycleDelegate.launchDeferredInitialization()
    }
    private fun shouldShowSearchBarWelcome(): Boolean =
        specialFlowsDelegate.shouldShowSearchBarWelcome()
    fun requestSearchBarWelcomeAnimationFromOnboarding() {
        specialFlowsDelegate.requestSearchBarWelcomeAnimationFromOnboarding()
    }
    fun onSearchBarWelcomeAnimationCompleted() {
        specialFlowsDelegate.onSearchBarWelcomeAnimationCompleted()
    }
    private fun refreshRecentItems() = historyDelegate.refreshRecentItems()
    private fun refreshAliasRecentItems(section: SearchSection?) =
        historyDelegate.refreshAliasRecentItems(section)
    private fun loadApps() = staticDataDelegate.loadApps()
    private fun loadSettingsShortcuts() = staticDataDelegate.loadSettingsShortcuts()
    private fun loadAppShortcuts() = staticDataDelegate.loadAppShortcuts()
    fun showUnavailableShortcutTrigger(matches: (com.tk.quicksearch.search.data.preferences.ResultTrigger) -> Boolean): Boolean =
        staticDataDelegate.showUnavailableShortcutTrigger(matches)
    private fun refreshSettingsState(updateResults: Boolean = true) =
        staticDataDelegate.refreshSettingsState(updateResults)
    private fun refreshAppShortcutsState(updateResults: Boolean = true) =
        staticDataDelegate.refreshAppShortcutsState(updateResults)
    private fun loadPinnedAndExcludedCalendarEvents() =
        staticDataDelegate.loadPinnedAndExcludedCalendarEvents()
    fun loadExcludedItemsForSettings(onlyIfNotLoaded: Boolean) = staticDataDelegate.loadExcludedItemsForSettings(onlyIfNotLoaded)
    fun refreshCalendarEvents() {
        viewModelScope.launch(Dispatchers.IO) { loadPinnedAndExcludedCalendarEvents() }
    }
    internal val autoOpenQueryTracker = AutoOpenQueryTracker()

    /** Text heard by voice search, as the user speaks and once more when they finish. */
    fun onVoiceQueryChange(newQuery: String) {
        autoOpenQueryTracker.onSpoken(newQuery)
        onQueryChange(newQuery)
    }

    fun onQueryChange(newQuery: String) {
        val isNewQuery = newQuery != uiState.value.query
        inMemoryRetainedQuery = newQuery
        queryCoordinator.onQueryChange(newQuery)
        // Re-applying the same query must not open it again.
        if (isNewQuery) NotedEndAlias.openIfTriggered(appContext, newQuery, ::onNavigationTriggered)
        // Clears only if nothing was typed while Noted saved it.
        NotedEndAlias.sendIfTriggered(appContext, newQuery) { if (uiState.value.query == newQuery) clearQuery() }
    }

    /** The voice assistant's query. Aliases are only for typing. */
    fun onSpokenQueryChange(newQuery: String) {
        inMemoryRetainedQuery = newQuery
        queryCoordinator.onSpokenQueryChange(newQuery)
    }

    fun toggleOtherSearchItemPin(itemId: OtherSearchItemId) = toggleOtherItemPin(itemId)

    fun excludeOtherSearchItem(itemId: OtherSearchItemId) = excludeOtherItem(itemId)

    fun removeExcludedOtherSearchItem(itemId: OtherSearchItemId) = removeExcludedOtherItem(itemId)

    override fun clearAllExclusions() {
        managementApiDelegate.clearAllExclusions()
        clearAllExcludedOtherItems()
    }
    fun submitAiFollowUp(followUpQuestion: String) {
        val trimmedQuestion = followUpQuestion.trim()
        val currentAiState = _resultsState.value.QuickAnswerState
        val previousQuestion = currentAiState.activeQuery?.trim().orEmpty()
        val previousAnswer = currentAiState.answer?.trim().orEmpty()
        if (
            trimmedQuestion.isEmpty() ||
                currentAiState.status != QuickAnswerStatus.Success ||
                previousQuestion.isEmpty() ||
                previousAnswer.isEmpty()
        ) {
            return
        }

        inMemoryRetainedQuery = trimmedQuestion
        updateResultsState { state ->
            state.copy(
                query = trimmedQuestion,
                searchResults = emptyList(),
                appShortcutResults = emptyList(),
                contactResults = emptyList(),
                fileResults = emptyList(),
                settingResults = emptyList(),
                appSettingResults = emptyList(),
                calendarEvents = emptyList(),
                reminderResults = emptyList(),
                noteResults = emptyList(),
                webSuggestions = emptyList(),
                webSuggestionsLoading = false,
                webSuggestionWasSelected = false,
                isAppSearchInProgress = false,
                isSecondarySearchInProgress = false,
                secondarySearchSectionsInProgress = emptySet(),
            )
        }
        handlers.quickAnswerHandler.requestAiFollowUp(
            query = trimmedQuestion,
            previousQuestion = previousQuestion,
            previousAnswer = previousAnswer,
            isQuickSearchHelp = currentAiState.isQuickSearchHelp,
        )
    }
    /** Answers [query] from [source] whichever source is selected, recorded in history like a Quick Answer tap. */
    fun requestQuickAnswerFromSource(query: String, source: QuickAnswerSource) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return
        shouldRecordPendingQuickAnswerQueryInHistory = true
        handlers.quickAnswerHandler.requestQuickAnswer(trimmedQuery, source)
    }

    fun askQuickSearch() {
        val query = _resultsState.value.query.trim()
        if (QuickSearchHelp.questionOrNull(query) == null) return
        handlers.quickAnswerHandler.requestQuickSearchHelp(query)
    }
    fun requestNotificationSummary() = handlers.quickAnswerHandler.requestNotificationSummary(_resultsState.value.query)
    fun summarizeNotifications() { queryCoordinator.summarizeNotifications() }
    fun executeCurrencyConversion() = toolCoordinator.executeCurrencyConversion()
    fun executeWorldClockLookup() = toolCoordinator.executeWorldClockLookup()
    fun submitWorldClockQuery(): Boolean = toolCoordinator.submitWorldClockQuery()
    fun executeDictionaryLookup() = toolCoordinator.executeDictionaryLookup()
    fun executeWeatherLookup() {
        val currentState = _resultsState.value
        if (currentState.isWeatherAliasMode && currentState.query.isBlank()) {
            val configuredLocation = _featureState.value.weatherLocation.trim()
            if (configuredLocation.isNotEmpty()) {
                onQueryChange(configuredLocation)
            }
        }
        toolCoordinator.executeWeatherLookup()
    }
    fun executeSpeedTest() = toolCoordinator.executeSpeedTest()
    fun executePlaceFinder() = toolCoordinator.executePlaceFinder()
    fun executeSpokenPlaceSearch() = toolCoordinator.executePlaceFinder(requiresAlias = false)
    fun executeExtensionSearch() = extensionCoordinator.execute()
    fun executeSpokenExtensionSearch(type: ExtensionType) = extensionCoordinator.execute(type)
    fun selectExtensionResult(result: ExtensionResult) = extensionCoordinator.select(result)
    fun acceptSpeedTestConsent() = toolCoordinator.acceptSpeedTestConsent()
    fun executeCustomToolSearch() {
        taskerIntentDelegate.executeCustomToolSearch(lockedCustomToolId)
    }
    fun executeTaskerIntent() = taskerIntentDelegate.executeTaskerIntent(lockedTaskerIntentId)
    fun addTaskerIntentTool(alias: String, name: String, broadcastAction: String, app: com.tk.quicksearch.tools.tasker.AutomationApp) = taskerIntentDelegate.addTaskerIntentTool(alias, name, broadcastAction, app)
    fun deleteTaskerIntentTool(id: String) = taskerIntentDelegate.deleteTaskerIntentTool(id)
    fun activateSearchSectionFilter(section: SearchSection) =
            queryCoordinator.activateSearchSectionFilter(section)
    fun activateGestureSearchTarget(targetId: String) {
        _featureState.value.searchTargetsOrder.firstOrNull { it.getId() == targetId }
            ?.let(queryCoordinator::activateGestureSearchTarget)
    }
    fun activateGestureTool(featureId: String) = queryCoordinator.activateGestureTool(featureId)
    fun clearDetectedShortcut() = queryCoordinator.clearDetectedShortcut()
    fun clearQuery() = queryCoordinator.clearQuery()
    fun consumeRetainedQuerySelectionRequest() {
        if (_configState.value.selectRetainedQuery) {
            updateConfigState { it.copy(selectRetainedQuery = false) }
        }
    }

    /**
     * Remembers that the keyboard was open while leaving the search surface for another in-app
     * page, so returning to search can bring it back. The search field is rebuilt from scratch on
     * every navigation, so this cannot live in the composable itself.
     */
    fun setSearchKeyboardRestoreRequest(restore: Boolean) {
        if (_configState.value.restoreSearchKeyboard != restore) {
            updateConfigState { it.copy(restoreSearchKeyboard = restore) }
        }
    }

    fun consumeSearchKeyboardRestoreRequest() = setSearchKeyboardRestoreRequest(false)

    /**
     * True after search was left for another in-app page (Settings, Widgets). The rebuilt search
     * field then skips its launch auto-focus, so only [setSearchKeyboardRestoreRequest] decides
     * whether the keyboard comes back.
     */
    var searchLeftForInAppPage = false
        private set

    fun setSearchLeftForInAppPage(left: Boolean) {
        searchLeftForInAppPage = left
    }
    fun onSettingsImported() {
        startupLifecycleDelegate.onSettingsImported(
                applyStartupPreferences = { prefs ->
                    startupLifecycleDelegate.applyStartupPreferences(prefs, fromSettingsImport = true)
                },
                handleOnResume = this::handleOnResume,
                onAfterSettingsImportMain = {
                    val q = _resultsState.value.query
                    if (q.isNotBlank()) {
                        queryCoordinator.onQueryChange(q)
                    }
                },
        )
        managementApiDelegate.refreshNotes()
    }
    fun handleOnResume() {
        startupLifecycleDelegate.handleOnResume()
        nudgeCoordinator.onResume()
    }
    fun onUpdateStateChanged(state: AppUpdateState) = nudgeCoordinator.onUpdateStateChanged(state)
    companion object {
        @Volatile private var inMemoryRetainedQuery: String = ""
        // App search runs completely in-memory on Dispatchers.Default with cancellation + version
        // guards, so dispatch immediately on every keystroke instead of sleeping before searching.
        private const val APP_SEARCH_DEBOUNCE_MS = 0L
    }
    internal fun refreshAppUsageMetadata() = startupLifecycleDelegate.refreshAppUsageMetadata()
    fun handleOptionalPermissionChange() = startupLifecycleDelegate.handleOptionalPermissionChange()
    internal fun refreshPermissionSnapshotForVisiblePage() = startupLifecycleDelegate.refreshPermissionSnapshotForVisiblePage()
    fun refreshPermissionSnapshotAtLaunch() = startupLifecycleDelegate.refreshPermissionSnapshotAtLaunch()
    override fun onCleared() {
        queryCoordinator.cancel()
        repository.stopPackageChangeMonitoring()
        super.onCleared()
    }
}
