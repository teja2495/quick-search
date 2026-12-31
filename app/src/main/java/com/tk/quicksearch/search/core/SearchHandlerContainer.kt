package com.tk.quicksearch.search.core

import com.tk.quicksearch.tools.placeFinder.PlaceFinderHandler
import com.tk.quicksearch.tools.speedTest.Ndt7SpeedTestClient
import kotlinx.coroutines.flow.Flow
import android.app.Application
import android.content.Context
import com.tk.quicksearch.app.ReleaseNotesHandler
import com.tk.quicksearch.app.navigation.NavigationHandler
import com.tk.quicksearch.search.appShortcuts.AppShortcutManagementHandler
import com.tk.quicksearch.search.appShortcuts.AppShortcutSearchHandler
import com.tk.quicksearch.search.appSettings.AppSettingsRepository
import com.tk.quicksearch.search.appSettings.AppSettingsSearchHandler
import com.tk.quicksearch.search.apps.AppManagementService
import com.tk.quicksearch.search.apps.AppSearchManager
import com.tk.quicksearch.search.apps.IconPackService
import com.tk.quicksearch.search.calendar.CalendarManagementHandler
import com.tk.quicksearch.search.common.PinningHandler
import com.tk.quicksearch.search.contacts.actions.ContactActionHandler
import com.tk.quicksearch.search.contacts.ContactManagementHandler
import com.tk.quicksearch.search.contacts.MessagingHandler
import com.tk.quicksearch.search.data.appShortcutRepository.AppShortcutRepository
import com.tk.quicksearch.search.data.AppsRepository
import com.tk.quicksearch.search.data.CalendarRepository
import com.tk.quicksearch.search.data.ContactRepository
import com.tk.quicksearch.search.data.FileSearchRepository
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.data.bookmarks.BookmarkRepository
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsManagementHandler
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsRepository
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsSearchHandler
import com.tk.quicksearch.search.files.FileManagementHandler
import com.tk.quicksearch.search.files.FileSearchHandler
import com.tk.quicksearch.search.noted.NotedIntegration
import com.tk.quicksearch.search.webSuggestions.WebSuggestionHandler
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.searchEngines.AliasHandler
import com.tk.quicksearch.searchEngines.SearchEngineManager
import com.tk.quicksearch.searchEngines.SecondarySearchOrchestrator
import com.tk.quicksearch.tools.aiTools.CurrencyConverterHandler
import com.tk.quicksearch.tools.aiTools.DictionaryHandler
import com.tk.quicksearch.tools.aiTools.WeatherHandler
import com.tk.quicksearch.tools.aiTools.WorldClockHandler
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerHandler
import com.tk.quicksearch.tools.tasker.AutomationApp
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

internal class SearchHandlerContainer(
    private val application: Application,
    private val appContext: Context,
    private val userPreferences: UserAppPreferences,
    private val scope: CoroutineScope,
    private val repository: AppsRepository,
    private val contactRepository: ContactRepository,
    private val fileRepository: FileSearchRepository,
    private val calendarRepository: CalendarRepository,
    private val notesRepository: NotesRepository,
    private val appShortcutRepository: AppShortcutRepository,
    private val settingsShortcutRepository: DeviceSettingsRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val permissionManager: PermissionManager,
    private val searchOperations: SearchOperations,
    private val startupDispatcher: CoroutineDispatcher,
    private val updateUiState: ((SearchUiState) -> SearchUiState) -> Unit,
    private val updateResultsState: ((SearchResultsState) -> SearchResultsState) -> Unit,
    private val updateConfigState: ((SearchUiConfigState) -> SearchUiConfigState) -> Unit,
    private val refreshSecondarySearches: () -> Unit,
    private val refreshAppShortcutsState: () -> Unit,
    private val refreshAppSuggestions: () -> Unit,
    private val refreshDerivedState: () -> Unit,
    private val showToast: (Int) -> Unit,
    private val currentStateProvider: () -> SearchUiState,
    private val isLowRamDevice: Boolean,
    private val onQuickAnswerHandlerCreated: (Flow<QuickAnswerState>) -> Unit,
    private val getDirectDialEnabled: () -> Boolean,
    private val getHasSeenDirectDialChoice: () -> Boolean,
    private val clearQuery: () -> Unit,
    private val externalNavigation: () -> Unit,
    private val onRequestQuickAnswer: (query: String, addToSearchHistory: Boolean) -> Unit,
    private val showFormattedToast: (Int, String?) -> Unit,
) {
    val appManager by lazy {
        // Pin, hide and reorder refresh the whole app catalog; keep that off the main thread.
        AppManagementService(
            userPreferences,
            scope,
            AppManagementService.backgroundRefresher(scope, refreshAppSuggestions),
        )
    }

    val contactManager by lazy {
        ContactManagementHandler(
            userPreferences,
            scope,
            refreshSecondarySearches,
            updateUiState,
        )
    }

    val fileManager by lazy {
        FileManagementHandler(
            userPreferences,
            scope,
            refreshSecondarySearches,
            updateUiState,
        )
    }

    val settingsManager by lazy {
        DeviceSettingsManagementHandler(
            userPreferences,
            scope,
            refreshSecondarySearches,
            updateUiState,
        )
    }

    val calendarManager by lazy {
        CalendarManagementHandler(
            userPreferences,
            scope,
            refreshSecondarySearches,
            updateUiState,
        )
    }

    val reminderManager by lazy {
        ReminderManagementHandler(
            userPreferences,
            scope,
            refreshSecondarySearches,
            updateUiState,
        )
    }

    val appShortcutManager by lazy {
        AppShortcutManagementHandler(
            userPreferences,
            scope,
            refreshAppShortcutsState,
            updateUiState,
        )
    }

    val searchEngineManager by lazy {
        SearchEngineManager(
            appContext,
            userPreferences,
            scope,
            updateUiState,
        )
    }

    val sectionManager by lazy {
        SectionManager(userPreferences, permissionManager, scope, updateUiState)
    }

    val iconPackHandler by lazy {
        IconPackService(application, userPreferences, scope, updateUiState)
    }

    val messagingHandler by lazy {
        MessagingHandler(application, userPreferences, updateUiState)
    }

    val releaseNotesHandler by lazy {
        ReleaseNotesHandler(application, userPreferences, updateUiState)
    }

    val pinningHandler by lazy {
        PinningHandler(
            scope = scope,
            permissionManager = permissionManager,
            contactRepository = contactRepository,
            fileRepository = fileRepository,
            notesRepository = notesRepository,
            reminderRepository = ReminderRepository(application),
            userPreferences = userPreferences,
            uiStateUpdater = updateUiState,
        )
    }

    val webSuggestionHandler by lazy {
        WebSuggestionHandler(
            scope = scope,
            userPreferences = userPreferences,
            uiStateUpdater = updateUiState,
        )
    }

    val currencyConverterHandler by lazy {
        CurrencyConverterHandler(appContext)
    }

    val worldClockHandler by lazy { WorldClockHandler() }

    val dictionaryHandler by lazy { DictionaryHandler(appContext) }
    val weatherHandler by lazy { WeatherHandler(appContext, userPreferences) }
    val placeFinderHandler by lazy { PlaceFinderHandler(appContext, userPreferences) }
    val speedTestClient by lazy { Ndt7SpeedTestClient() }

    val appSearchManager by lazy {
        AppSearchManager(
            context = appContext,
            repository = repository,
            userPreferences = userPreferences,
            scope = scope,
            onAppsUpdated = {
                refreshDerivedState()
            },
            onLoadingStateChanged = { isLoading, error ->
                updateConfigState { it.copy(isLoading = isLoading, errorMessage = error) }
            },
            showToastCallback = showToast,
            isLowRamDevice = isLowRamDevice,
        )
    }

    val settingsSearchHandler by lazy {
        DeviceSettingsSearchHandler(
            context = appContext,
            repository = settingsShortcutRepository,
            userPreferences = userPreferences,
            showToastCallback = showToast,
            isLowRamDevice = isLowRamDevice,
        )
    }

    val appShortcutSearchHandler by lazy {
        AppShortcutSearchHandler(
            repository = appShortcutRepository,
            userPreferences = userPreferences,
            isLowRamDevice = isLowRamDevice,
            isDefaultHomeApp = { appContext.cachedDefaultHomeAppStatus() },
        )
    }

    val appSettingsSearchHandler by lazy {
        AppSettingsSearchHandler(
            repository = appSettingsRepository,
            userPreferences = userPreferences,
            isLowRamDevice = isLowRamDevice,
        )
    }

    val fileSearchHandler by lazy {
        FileSearchHandler(fileRepository = fileRepository, userPreferences = userPreferences)
    }

    val quickAnswerHandler by lazy {
        QuickAnswerHandler(
            context = appContext,
            userPreferences = userPreferences,
            scope = scope,
            showToastCallback = showToast,
        ).also { onQuickAnswerHandlerCreated(it.quickAnswerState) }
    }

    val aliasHandler by lazy {
        AliasHandler(
            userPreferences = userPreferences,
            scope = scope,
            uiStateUpdater = updateUiState,
            quickAnswerHandler = quickAnswerHandler,
            searchTargetsProvider = { searchEngineManager.searchTargetsOrder },
            installedAutomationApps = { AutomationApp.installed(appContext) },
            hasNotificationAccess = { NotificationDotsPermission.hasNotificationListenerAccess(appContext) },
        )
    }

    private val reminderRepository by lazy { ReminderRepository(appContext) }
    private val bookmarkRepository by lazy { BookmarkRepository(appContext) }

    val unifiedSearchHandler by lazy {
        UnifiedSearchHandler(
            context = appContext,
            contactRepository = contactRepository,
            calendarRepository = calendarRepository,
            fileRepository = fileRepository,
            notesRepository = notesRepository,
            userPreferences = userPreferences,
            settingsSearchHandler = settingsSearchHandler,
            appSettingsSearchHandler = appSettingsSearchHandler,
            appShortcutSearchHandler = appShortcutSearchHandler,
            fileSearchHandler = fileSearchHandler,
            searchOperations = searchOperations,
            reminderRepository = reminderRepository,
            bookmarkRepository = bookmarkRepository,
        )
    }

    val secondarySearchOrchestrator by lazy {
        SecondarySearchOrchestrator(
            scope = scope,
            unifiedSearchHandler = unifiedSearchHandler,
            webSuggestionHandler = webSuggestionHandler,
            sectionManager = sectionManager,
            resultsStateUpdater = updateResultsState,
            currentStateProvider = currentStateProvider,
            isNotedAvailable = { NotedIntegration.isAvailable },
        )
    }

    val navigationHandler: NavigationHandler by lazy {
        NavigationHandler(
            application = application,
            userPreferences = userPreferences,
            settingsSearchHandler = settingsSearchHandler,
            currentQueryProvider = { currentStateProvider().query },
            onRequestQuickAnswer = onRequestQuickAnswer,
            onClearQuery = clearQuery,
            onExternalNavigation = externalNavigation,
            onAppLaunched = { appInfo -> appSearchManager.recordAppLaunch(appInfo) },
            showToastCallback = showFormattedToast,
        )
    }

    val contactActionHandler: ContactActionHandler by lazy {
        ContactActionHandler(
            context = application,
            userPreferences = userPreferences,
            getPrimaryContactButton = { messagingHandler.primaryContactButton },
            getSecondaryContactButton = { messagingHandler.secondaryContactButton },
            getDirectDialEnabled = getDirectDialEnabled,
            getHasSeenDirectDialChoice = getHasSeenDirectDialChoice,
            getCurrentState = currentStateProvider,
            uiStateUpdater = updateUiState,
            clearQuery = clearQuery,
            showToastCallback = showToast,
        )
    }

    private fun shouldPrewarmSection(section: SearchSection): Boolean {
        if (isLowRamDevice) return false
        val enabledInResults = section !in sectionManager.disabledSections
        val enabledInTopMatches =
            userPreferences.isTopMatchesEnabled() &&
                section !in userPreferences.getDisabledTopMatchesSections() &&
                section in userPreferences.getTopMatchesSectionOrder()
        return enabledInResults || enabledInTopMatches
    }

    /**
     * Loads notes and builds the normalized note search index ahead of the first keystroke.
     * Skipped on low-RAM devices, or when Notes is disabled in both regular search and Top Matches.
     */
    fun prewarmNoteSearch() {
        if (!shouldPrewarmSection(SearchSection.NOTES)) return
        notesRepository.prewarmSearchIndex()
    }

    /**
     * Parses reminders and prepares their due-time search index ahead of the first keystroke.
     * Skipped on low-RAM devices, or when Reminders is disabled in both regular search and Top Matches.
     */
    fun prewarmReminderSearch() {
        if (!shouldPrewarmSection(SearchSection.REMINDERS)) return
        reminderRepository.prewarmSearchIndex()
    }

    /**
     * Loads bookmarks from Room and prepares their normalized search index ahead of the first
     * keystroke. Skipped on low-RAM devices, or when Bookmarks is disabled in both regular search
     * and Top Matches.
     */
    fun prewarmBookmarkSearch() {
        if (!shouldPrewarmSection(SearchSection.BOOKMARKS)) return
        bookmarkRepository.prewarmSearchIndex()
    }

    /**
     * Loads the contacts search snapshot ahead of the first contact query. Skipped on low-RAM
     * devices, or when Contacts is disabled in both regular search and Top Matches. Call on IO.
     */
    fun prewarmContactSearch() {
        if (!shouldPrewarmSection(SearchSection.CONTACTS)) return
        contactRepository.prewarmSearchSnapshot()
    }

    /**
     * Starts loading the file name index in the background ahead of the first file query. Skipped
     * on low-RAM devices, or when Files is disabled in both regular search and Top Matches.
     */
    fun prewarmFileSearch() {
        if (!shouldPrewarmSection(SearchSection.FILES)) return
        fileRepository.prewarmSearchIndex()
    }

    /**
     * Starts loading the calendar search rows in the background ahead of the first calendar query.
     * Skipped on low-RAM devices, or when Calendar is disabled in both regular search and Top Matches.
     */
    fun prewarmCalendarSearch() {
        if (!shouldPrewarmSection(SearchSection.CALENDAR)) return
        calendarRepository.prewarmSearchRows(
            includePastEvents = userPreferences.getIncludePastCalendarEvents(),
        )
    }

    /**
     * Resolves system-settings intents and builds the prepared search catalog ahead of the first
     * query. Skipped on low-RAM devices, or when Device Settings is disabled everywhere. Call on IO.
     */
    fun prewarmDeviceSettingsSearch() {
        if (!shouldPrewarmSection(SearchSection.SETTINGS)) return
        settingsSearchHandler.prewarm()
    }

    /**
     * Loads the searchable app-settings catalog and builds its prepared search index ahead of the
     * first query. Skipped on low-RAM devices, or when App Settings is disabled everywhere. Call on IO.
     */
    fun prewarmAppSettingsSearch() {
        if (!shouldPrewarmSection(SearchSection.APP_SETTINGS)) return
        appSettingsSearchHandler.prewarm()
    }
}
