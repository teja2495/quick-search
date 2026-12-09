package com.tk.quicksearch.search.core

import android.content.Context
import android.os.SystemClock
import com.tk.quicksearch.search.appShortcuts.AppShortcutSearchHandler
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.appSettings.AppSettingsSearchHandler
import com.tk.quicksearch.search.apps.AppSearchPerformanceLogger
import com.tk.quicksearch.search.contacts.ContactSearchPolicy
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.prefetchShortcutIcons
import com.tk.quicksearch.search.data.CalendarRepository
import com.tk.quicksearch.search.data.preferences.CalendarPreferences
import com.tk.quicksearch.search.data.ContactRepository
import com.tk.quicksearch.search.data.FileSearchRepository
import com.tk.quicksearch.search.data.withQueryCancellation
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsSearchHandler
import com.tk.quicksearch.search.files.FileExtensionQuery
import com.tk.quicksearch.search.appSettings.APP_SETTINGS_RESULT_LIMIT
import com.tk.quicksearch.search.appShortcuts.APP_SHORTCUT_RESULT_LIMIT
import com.tk.quicksearch.search.deviceSettings.DEVICE_SETTINGS_RESULT_LIMIT
import com.tk.quicksearch.search.files.FileSearchAlgorithm
import com.tk.quicksearch.search.files.FileSearchHandler
import com.tk.quicksearch.search.files.FileSearchPolicy
import com.tk.quicksearch.search.fuzzy.FuzzySearchPolicyResolver
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.data.bookmarks.BookmarkRepository
import com.tk.quicksearch.search.models.BookmarkInfo
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.shared.util.isLowRamDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.roundToInt
import com.tk.quicksearch.searchEngines.SecondarySearchDataSource
import com.tk.quicksearch.search.noted.withoutQuickNoteWhileNoted

class UnifiedSearchHandler(
        private val context: Context,
        private val contactRepository: ContactRepository,
        private val calendarRepository: CalendarRepository,
        private val fileRepository: FileSearchRepository,
        private val notesRepository: NotesRepository,
        private val userPreferences: UserAppPreferences,
        private val settingsSearchHandler: DeviceSettingsSearchHandler,
        private val appSettingsSearchHandler: AppSettingsSearchHandler,
        private val appShortcutSearchHandler: AppShortcutSearchHandler,
        private val fileSearchHandler: FileSearchHandler,
        private val searchOperations: SearchOperations,
) : SecondarySearchDataSource {
        companion object {
                // Contacts, files, and calendar query content providers, so alias mode keeps a ceiling.
                private const val ALIAS_RESULT_LIMIT = 500
                private const val LOW_RAM_ALIAS_RESULT_LIMIT = 150
                // Settings, app settings, shortcuts, and bookmarks are in-memory catalogs; alias mode shows every match.
                private const val ALIAS_CATALOG_RESULT_LIMIT = 1_000
                private const val SHORTCUT_ICON_DP = 32f
                private const val SHORTCUT_ICON_PREFETCH_COUNT = 6
                private val CPU_BOUND_SECTIONS =
                        setOf(
                                SearchSection.APP_SHORTCUTS,
                                SearchSection.SETTINGS,
                                SearchSection.APP_SETTINGS,
                        )
        }

        private val isLowRamDevice by lazy { isLowRamDevice(context) }
        private val shortcutIconSizePx by lazy {
                (SHORTCUT_ICON_DP * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
        }
        private val shortcutIconPrefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val shortcutIconPrefetchLock = Any()
        private var shortcutIconPrefetchJob: Job? = null
        private val calendarPreferences by lazy { CalendarPreferences(context) }
        private val reminderRepository by lazy { ReminderRepository(context) }
        private val bookmarkRepository by lazy { BookmarkRepository(context) }
        private val notedRepository by lazy { com.tk.quicksearch.search.noted.NotedRepository(context) }
        private val resultRanker = UnifiedResultRanker(userPreferences)
        private val contactSectionSearch by lazy {
                ContactSectionSearch(context, isLowRamDevice, contactRepository, userPreferences)
        }

        override suspend fun performSearch(
                query: String,
                enabledFileTypes: Set<FileType>,
                sectionSearchConfig: Map<SearchSection, UnifiedSectionSearchConfig>,
                showFolders: Boolean,
                showSystemFiles: Boolean,
                aliasSection: SearchSection?,
                sectionSearchDelayMillis: Map<SearchSection, Long>,
                onSectionResult: suspend (
                        result: UnifiedSectionSearchResult,
                        recencyIndex: RecentResultRankingUtils.RecencyIndex,
                ) -> Unit,
        ): UnifiedSearchResults =
                withContext(Dispatchers.IO) {
                        val searchStartedAt = SystemClock.elapsedRealtime()
                        val trimmedQuery = query.trim()
                        if (shouldSkipSearch(trimmedQuery)) {
                                return@withContext UnifiedSearchResults()
                        }

                        val queryContext = SearchQueryContext.fromRawQuery(trimmedQuery)
                        // ".mkv test" searches only mkv files, matching and ranking by "test".
                        val fileExtensionQuery = FileExtensionQuery.parse(trimmedQuery)
                        val fileQueryContext = fileExtensionQuery?.nameQueryContext ?: queryContext
                        val isExtensionOnlyFileQuery =
                                fileExtensionQuery != null && fileQueryContext.normalizedQuery.isBlank()
                        val contactsConfig =
                                sectionSearchConfig[SearchSection.CONTACTS]
                                        ?: UnifiedSectionSearchConfig()
                        val filesConfig =
                                sectionSearchConfig[SearchSection.FILES]
                                        ?: UnifiedSectionSearchConfig()
                        val settingsConfig =
                                sectionSearchConfig[SearchSection.SETTINGS]
                                        ?: UnifiedSectionSearchConfig()
                        val calendarConfig =
                                sectionSearchConfig[SearchSection.CALENDAR]
                                        ?: UnifiedSectionSearchConfig()
                        val appSettingsConfig =
                                sectionSearchConfig[SearchSection.APP_SETTINGS]
                                        ?: UnifiedSectionSearchConfig()
                        val notesConfig =
                                sectionSearchConfig[SearchSection.NOTES]
                                        ?: UnifiedSectionSearchConfig()
                        val remindersConfig =
                                sectionSearchConfig[SearchSection.REMINDERS]
                                        ?: UnifiedSectionSearchConfig()
                        val appShortcutsConfig =
                                sectionSearchConfig[SearchSection.APP_SHORTCUTS]
                                        ?: UnifiedSectionSearchConfig()

                        val canSearchContacts = contactsConfig.shouldSearch
                        val canSearchFiles = filesConfig.shouldSearch
                        val canSearchSettings = settingsConfig.shouldSearch
                        val canSearchCalendar = calendarConfig.shouldSearch
                        val canSearchAppSettings = appSettingsConfig.shouldSearch
                        val canSearchNotes = notesConfig.shouldSearch
                        val canSearchReminders = remindersConfig.shouldSearch
                        val canSearchBookmarks =
                                sectionSearchConfig[SearchSection.BOOKMARKS]?.shouldSearch == true
                        val canSearchNoted =
                                sectionSearchConfig[SearchSection.NOTED]?.shouldSearch == true
                        val canSearchAppShortcuts = appShortcutsConfig.shouldSearch
                        val enableFuzzyContactSearch = contactsConfig.enableFuzzyMatching
                        val enableFuzzyFileSearch = filesConfig.enableFuzzyMatching
                        val enableFuzzySettingsSearch = settingsConfig.enableFuzzyMatching
                        val enableFuzzyAppSettingsSearch = appSettingsConfig.enableFuzzyMatching
                        val enableFuzzyAppShortcutSearch = appShortcutsConfig.enableFuzzyMatching
                        val isContactsAliasSearch = aliasSection == SearchSection.CONTACTS
                        val isFilesAliasSearch = aliasSection == SearchSection.FILES
                        val isCalendarAliasSearch = aliasSection == SearchSection.CALENDAR
                        val aliasResultLimit =
                                if (isLowRamDevice) LOW_RAM_ALIAS_RESULT_LIMIT else ALIAS_RESULT_LIMIT
                        val contactResultLimit =
                                if (isContactsAliasSearch) aliasResultLimit
                                else SearchOperations.CONTACT_RESULT_LIMIT
                        val fileResultLimit =
                                if (isFilesAliasSearch) aliasResultLimit
                                else FileSearchHandler.FILE_SEARCH_RESULT_LIMIT
                        val fileFuzzyPolicy by lazy(LazyThreadSafetyMode.NONE) {
                                FuzzySearchPolicyResolver.effectivePolicy(
                                        section = SearchSection.FILES,
                                        query = fileQueryContext.normalizedQuery,
                                        isLowRamDevice = isLowRamDevice,
                                )
                        }
                        val fileFuzzyCandidateLimit by lazy(LazyThreadSafetyMode.NONE) {
                                fileFuzzyPolicy.candidateLimit
                        }
                        val canUseFileFuzzySearch by lazy(LazyThreadSafetyMode.NONE) {
                                enableFuzzyFileSearch && fileFuzzyPolicy.enabled
                        }
                        val nicknameOnlyFileUriHydrationLimit = fileResultLimit * 2
                        val calendarResultLimit = if (isCalendarAliasSearch) aliasResultLimit else 25
                        val settingsResultLimit =
                                if (aliasSection == SearchSection.SETTINGS) ALIAS_CATALOG_RESULT_LIMIT
                                else DEVICE_SETTINGS_RESULT_LIMIT
                        val appSettingsResultLimit =
                                if (aliasSection == SearchSection.APP_SETTINGS) ALIAS_CATALOG_RESULT_LIMIT
                                else APP_SETTINGS_RESULT_LIMIT
                        val appShortcutResultLimit =
                                if (aliasSection == SearchSection.APP_SHORTCUTS) ALIAS_CATALOG_RESULT_LIMIT
                                else APP_SHORTCUT_RESULT_LIMIT

                        // Defer per-section SharedPreferences reads until each section actually
                        // runs (after its debounce) so zero-delay sections like APP_SHORTCUTS
                        // start immediately and cancelled debounced sections skip those reads.
                        val excludedFileUris by lazy(LazyThreadSafetyMode.NONE) {
                                if (canSearchFiles) userPreferences.getExcludedFileUris()
                                else emptySet()
                        }
                        val excludedFileExtensions by lazy(LazyThreadSafetyMode.NONE) {
                                if (canSearchFiles) userPreferences.getExcludedFileExtensions()
                                else emptySet()
                        }
                        val folderWhitelistPatterns by lazy(LazyThreadSafetyMode.NONE) {
                                if (canSearchFiles) userPreferences.getFolderWhitelistPatterns()
                                else emptySet()
                        }
                        val folderBlacklistPatterns by lazy(LazyThreadSafetyMode.NONE) {
                                if (canSearchFiles) userPreferences.getFolderBlacklistPatterns()
                                else emptySet()
                        }
                        val excludedCalendarEventIds by lazy(LazyThreadSafetyMode.NONE) {
                                if (canSearchCalendar) userPreferences.getExcludedCalendarEventIds()
                                else emptySet()
                        }
                        val recencyIndex =
                                userPreferences.getRecentResultRecencyIndex()
                        val secondaryRankingSignal = userPreferences.getSecondaryRankingSignal()

                        AppSearchPerformanceLogger.logTiming(
                                event = "secondarySearchPrepared",
                                elapsedMs = SystemClock.elapsedRealtime() - searchStartedAt,
                                slowThresholdMs = 25L,
                        ) {
                                "queryLength=${trimmedQuery.length} sections=${sectionSearchConfig.count { it.value.shouldSearch }}"
                        }

                        var contactResults: List<ContactInfo> = emptyList()
                        var fileResults: List<DeviceFile> = emptyList()
                        var settingsMatches: List<com.tk.quicksearch.search.deviceSettings.DeviceSetting> =
                                emptyList()
                        var calendarMatches: List<CalendarEventInfo> = emptyList()
                        var appSettingsMatches: List<AppSettingResult> = emptyList()
                        var noteMatches: List<NoteInfo> = emptyList()
                        var reminderMatches: List<ReminderInfo> = emptyList()
                        var bookmarkMatches: List<BookmarkInfo> = emptyList()
                        var notedMatches: List<com.tk.quicksearch.search.models.NotedItem> = emptyList()
                        var appShortcutMatches: List<StaticShortcut> = emptyList()

                        coroutineScope {
                                val sectionSearchSpecBySection =
                                        buildMap<SearchSection, SectionSearchSpec> {
                                                if (canSearchContacts) {
                                                        val contactFuzzyPolicy =
                                                                FuzzySearchPolicyResolver.effectivePolicy(
                                                                        section = SearchSection.CONTACTS,
                                                                        query = queryContext.normalizedQuery,
                                                                        isLowRamDevice = isLowRamDevice,
                                                                )
                                                        val excludedContactIds =
                                                                userPreferences.getExcludedContactIds()
                                                        val allowNumberSearch =
                                                                userPreferences.isNumberSearchEnabled()
                                                        val useFuzzyContactSearch =
                                                                enableFuzzyContactSearch &&
                                                                        contactFuzzyPolicy.enabled &&
                                                                        !(allowNumberSearch && queryContext.normalizedQuery.any(Char::isDigit))
                                                        put(
                                                                SearchSection.CONTACTS,
                                                                contactSectionSearch.sectionSpec(
                                                                        shouldSearch = true,
                                                                        request =
                                                                                ContactSectionSearch.Request(
                                                                                        queryContext = queryContext,
                                                                                        excludedContactIds = excludedContactIds,
                                                                                        resultLimit = contactResultLimit,
                                                                                        isAliasSearch = isContactsAliasSearch,
                                                                                        enableFuzzyMatching = useFuzzyContactSearch,
                                                                                        fuzzyCandidateLimit = contactFuzzyPolicy.candidateLimit,
                                                                                        fuzzyMinScore = contactFuzzyPolicy.minimumScore,
                                                                                        fuzzyMaxEditDistance =
                                                                                                contactFuzzyPolicy.maximumEditDistance,
                                                                                        allowNumberSearch = allowNumberSearch,
                                                                                        recencyIndex = recencyIndex,
                                                                                        secondaryRankingSignal = secondaryRankingSignal,
                                                                                ),
                                                                        onResults = { contactResults = it },
                                                                ),
                                                        )
                                                }
                                                put(
                                                        SearchSection.FILES,
                                                        SectionSearchSpec(
                                                                section = SearchSection.FILES,
                                                                shouldSearch = canSearchFiles,
                                                                search = {
                                                                        SectionSearchResultPayload.Files(
                                                                                withQueryCancellation { cancellationSignal ->
                                                                                fileSearchHandler.searchFiles(
                                                                                        fileQueryContext,
                                                                                        enabledFileTypes,
                                                                                        excludedFileUris,
                                                                                        excludedFileExtensions,
                                                                                        folderWhitelistPatterns,
                                                                                        folderBlacklistPatterns,
                                                                                        showFolders,
                                                                                        showSystemFiles,
                                                                                        recencyIndex.fileScores,
                                                                                        recencyIndex.fileOpenCounts,
                                                                                        secondaryRankingSignal,
                                                                                        includeFuzzyCandidates =
                                                                                                canUseFileFuzzySearch,
                                                                                        resultLimit =
                                                                                                fileResultLimit,
                                                                                        fuzzyCandidateLimit =
                                                                                                fileFuzzyCandidateLimit,
                                                                                        extensionQuery = fileExtensionQuery,
                                                                                        cancellationSignal = cancellationSignal,
                                                                                )
                                                                                }
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.Files) {
                                                                                val nicknameResults =
                                                                                        findNicknameOnlyFiles(
                                                                                                payload.results,
                                                                                                fileQueryContext,
                                                                                                enabledFileTypes,
                                                                                                canSearchFiles && !isExtensionOnlyFileQuery,
                                                                                                excludedFileUris,
                                                                                                excludedFileExtensions,
                                                                                                folderWhitelistPatterns,
                                                                                                folderBlacklistPatterns,
                                                                                                showFolders,
                                                                                                showSystemFiles,
                                                                                                nicknameOnlyFileUriHydrationLimit,
                                                                                        ).filter {
                                                                                                fileExtensionQuery?.matchesFileName(it.displayName, it.isDirectory) != false
                                                                                        }
                                                                                fileResults =
                                                                                        if (isExtensionOnlyFileQuery) payload.results
                                                                                        else resultRanker.filterAndRankFiles(
                                                                                                payload.results + nicknameResults,
                                                                                                fileQueryContext,
                                                                                                recencyIndex.fileScores,
                                                                                                recencyIndex.fileOpenCounts,
                                                                                                secondaryRankingSignal,
                                                                                                canUseFileFuzzySearch,
                                                                                                fileFuzzyPolicy.minimumScore,
                                                                                                fileFuzzyPolicy.maximumEditDistance,
                                                                                                fileResultLimit,
                                                                                        )
                                                                                UnifiedSectionSearchResult.Files(
                                                                                        fileResults
                                                                                )
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(
                                                                                        SearchSection.FILES
                                                                                )
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.SETTINGS,
                                                        SectionSearchSpec(
                                                                section = SearchSection.SETTINGS,
                                                                shouldSearch = canSearchSettings,
                                                                search = {
                                                                        SectionSearchResultPayload.Settings(
                                                                                settingsSearchHandler.searchSettings(
                                                                                        queryContext,
                                                                                        recentSettingScores = recencyIndex.settingScores,
                                                                                        settingOpenCounts = recencyIndex.settingOpenCounts,
                                                                                        secondaryRankingSignal = secondaryRankingSignal,
                                                                                        enableFuzzyMatching =
                                                                                                enableFuzzySettingsSearch,
                                                                                        resultLimit = settingsResultLimit,
                                                                                )
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.Settings) {
                                                                                settingsMatches =
                                                                                        payload.results
                                                                                UnifiedSectionSearchResult.Settings(
                                                                                        settingsMatches
                                                                                )
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(
                                                                                        SearchSection.SETTINGS
                                                                                )
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.CALENDAR,
                                                        SectionSearchSpec(
                                                                section = SearchSection.CALENDAR,
                                                                shouldSearch = canSearchCalendar,
                                                                search = {
                                                                        SectionSearchResultPayload.Calendar(
                                                                                calendarRepository.searchFutureEventsByTitle(
                                                                                        query =
                                                                                                queryContext.normalizedQuery,
                                                                                        limit =
                                                                                                calendarResultLimit *
                                                                                                        4,
                                                                                        includePastEvents =
                                                                                                calendarPreferences.getIncludePastEvents(),
                                                                                ).filterNot {
                                                                                        excludedCalendarEventIds.contains(
                                                                                                it.eventId
                                                                                        )
                                                                                }
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.Calendar) {
                                                                                val nicknameResults =
                                                                                        findNicknameOnlyCalendarEvents(
                                                                                                displayNameEvents = payload.results,
                                                                                                queryContext = queryContext,
                                                                                                canSearchCalendar = canSearchCalendar,
                                                                                                excludedCalendarEventIds = excludedCalendarEventIds,
                                                                                        )
                                                                                calendarMatches =
                                                                                        resultRanker.filterAndRankCalendarEvents(
                                                                                                events = payload.results + nicknameResults,
                                                                                                queryContext = queryContext,
                                                                                                recencyIndex = recencyIndex,
                                                                                                secondaryRankingSignal = secondaryRankingSignal,
                                                                                                resultLimit = calendarResultLimit,
                                                                                        )
                                                                                UnifiedSectionSearchResult.Calendar(
                                                                                        calendarMatches
                                                                                )
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(
                                                                                        SearchSection.CALENDAR
                                                                                )
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.APP_SETTINGS,
                                                        SectionSearchSpec(
                                                                section = SearchSection.APP_SETTINGS,
                                                                shouldSearch = canSearchAppSettings,
                                                                search = {
                                                                        SectionSearchResultPayload.AppSettings(
                                                                                appSettingsSearchHandler.searchSettings(
                                                                                        queryContext =
                                                                                                queryContext,
                                                                                        recentSettingScores =
                                                                                                recencyIndex.appSettingScores,
                                                                                        settingOpenCounts =
                                                                                                recencyIndex.appSettingOpenCounts,
                                                                                        secondaryRankingSignal =
                                                                                                secondaryRankingSignal,
                                                                                        enableFuzzyMatching =
                                                                                                enableFuzzyAppSettingsSearch,
                                                                                        resultLimit = appSettingsResultLimit,
                                                                                )
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.AppSettings) {
                                                                                appSettingsMatches =
                                                                                        payload.results
                                                                                UnifiedSectionSearchResult.AppSettings(
                                                                                        appSettingsMatches
                                                                                )
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(
                                                                                        SearchSection.APP_SETTINGS
                                                                                )
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.REMINDERS,
                                                        SectionSearchSpec(
                                                                section = SearchSection.REMINDERS,
                                                                shouldSearch = canSearchReminders,
                                                                search = {
                                                                        SectionSearchResultPayload.Reminders(
                                                                                reminderRepository.searchReminders(
                                                                                        query = trimmedQuery,
                                                                                        includePastReminders =
                                                                                                userPreferences.getIncludePastReminders(),
                                                                                        resultLimit =
                                                                                                if (aliasSection == SearchSection.REMINDERS) aliasResultLimit
                                                                                                else ReminderRepository.SEARCH_RESULT_LIMIT,
                                                                                ),
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.Reminders) {
                                                                                reminderMatches =
                                                                                        payload.results
                                                                                UnifiedSectionSearchResult.Reminders(
                                                                                        reminderMatches
                                                                                )
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(
                                                                                        SearchSection.REMINDERS
                                                                                )
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.NOTES,
                                                        SectionSearchSpec(
                                                                section = SearchSection.NOTES,
                                                                shouldSearch = canSearchNotes,
                                                                search = {
                                                                        SectionSearchResultPayload.Notes(
                                                                                notesRepository.searchNotes(
                                                                                        trimmedQuery,
                                                                                        recencyIndex.noteScores,
                                                                                        recencyIndex.noteOpenCounts,
                                                                                        secondaryRankingSignal,
                                                                                        includeContent =
                                                                                                aliasSection ==
                                                                                                        SearchSection.NOTES,
                                                                                        resultLimit =
                                                                                                if (aliasSection == SearchSection.NOTES) aliasResultLimit
                                                                                                else NotesRepository.SEARCH_RESULT_LIMIT,
                                                                                ).withoutQuickNoteWhileNoted(notesRepository),
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.Notes) {
                                                                                noteMatches =
                                                                                        payload.results
                                                                                UnifiedSectionSearchResult.Notes(
                                                                                        noteMatches
                                                                                )
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(
                                                                                        SearchSection.NOTES
                                                                                )
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.BOOKMARKS,
                                                        SectionSearchSpec(
                                                                section = SearchSection.BOOKMARKS,
                                                                shouldSearch = canSearchBookmarks,
                                                                search = {
                                                                        SectionSearchResultPayload.Bookmarks(
                                                                                bookmarkRepository.search(
                                                                                        trimmedQuery,
                                                                                        resultLimit =
                                                                                                if (aliasSection == SearchSection.BOOKMARKS) ALIAS_CATALOG_RESULT_LIMIT
                                                                                                else BookmarkRepository.SEARCH_RESULT_LIMIT,
                                                                                ),
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.Bookmarks) {
                                                                                bookmarkMatches = payload.results
                                                                                UnifiedSectionSearchResult.Bookmarks(bookmarkMatches)
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(SearchSection.BOOKMARKS)
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.NOTED,
                                                        SectionSearchSpec(
                                                                section = SearchSection.NOTED,
                                                                shouldSearch = canSearchNoted,
                                                                search = {
                                                                        SectionSearchResultPayload.Noted(
                                                                                notedRepository.search(trimmedQuery),
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.Noted) {
                                                                                notedMatches = payload.results
                                                                                UnifiedSectionSearchResult.Noted(notedMatches)
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(SearchSection.NOTED)
                                                                        }
                                                                },
                                                        ),
                                                )
                                                put(
                                                        SearchSection.APP_SHORTCUTS,
                                                        SectionSearchSpec(
                                                                section = SearchSection.APP_SHORTCUTS,
                                                                shouldSearch = canSearchAppShortcuts,
                                                                search = {
                                                                        val coroutineContext = currentCoroutineContext()
                                                                        SectionSearchResultPayload.AppShortcuts(
                                                                                appShortcutSearchHandler.searchShortcuts(
                                                                                        queryContext,
                                                                                        recentShortcutScores = recencyIndex.appShortcutScores,
                                                                                        shortcutOpenCounts = recencyIndex.appShortcutOpenCounts,
                                                                                        secondaryRankingSignal = secondaryRankingSignal,
                                                                                        enableFuzzyMatching =
                                                                                                enableFuzzyAppShortcutSearch,
                                                                                        resultLimit = appShortcutResultLimit,
                                                                                        ensureActive = { coroutineContext.ensureActive() },
                                                                                )
                                                                        )
                                                                },
                                                                applyResult = { payload ->
                                                                        if (payload is SectionSearchResultPayload.AppShortcuts) {
                                                                                appShortcutMatches =
                                                                                        payload.results
                                                                                scheduleShortcutIconPrefetch(appShortcutMatches)
                                                                                UnifiedSectionSearchResult.AppShortcuts(
                                                                                        appShortcutMatches
                                                                                )
                                                                        } else {
                                                                                UnifiedSectionSearchResult.Skipped(
                                                                                        SearchSection.APP_SHORTCUTS
                                                                                )
                                                                        }
                                                                },
                                                        ),
                                                )
                                        }

                                val sectionSearchSpecs =
                                        SearchSectionRegistry.secondarySearchDefinitions.mapNotNull {
                                                sectionSearchSpecBySection[it.section]?.takeIf { spec -> spec.shouldSearch }
                                        }

                                sectionSearchSpecs
                                        .map { spec ->
                                                val dispatcher =
                                                        if (spec.section in CPU_BOUND_SECTIONS) {
                                                                Dispatchers.Default
                                                        } else {
                                                                EmptyCoroutineContext
                                                        }
                                                async(dispatcher) {
                                                        val delayMillis =
                                                                sectionSearchDelayMillis[spec.section] ?: 0L
                                                        if (delayMillis > 0L) {
                                                                delay(delayMillis)
                                                        }
                                                        val sectionStartedAt = SystemClock.elapsedRealtime()
                                                        val payload = spec.search()
                                                        val result = spec.applyResult(payload)
                                                        AppSearchPerformanceLogger.logTiming(
                                                                event = "secondarySectionReady",
                                                                elapsedMs =
                                                                        SystemClock.elapsedRealtime() - sectionStartedAt,
                                                                slowThresholdMs = 100L,
                                                        ) {
                                                                "section=${spec.section} debounceMs=$delayMillis results=${result.resultCount()}"
                                                        }
                                                        onSectionResult(result, recencyIndex)
                                                        // A follow-up refines rows already shown (e.g. contact hydration).
                                                        spec.followUp
                                                                ?.invoke()
                                                                ?.also { onSectionResult(it, recencyIndex) }
                                                                ?: result
                                                }
                                        }
                                        .awaitAll()
                        }

                        AppSearchPerformanceLogger.logTiming(
                                event = "secondarySearchCompleted",
                                elapsedMs = SystemClock.elapsedRealtime() - searchStartedAt,
                                slowThresholdMs = 250L,
                        ) {
                                "queryLength=${trimmedQuery.length} sections=${sectionSearchConfig.count { it.value.shouldSearch }}"
                        }

                        return@withContext UnifiedSearchResults(
                                contactResults = contactResults,
                                fileResults = fileResults,
                                settingResults = settingsMatches,
                                calendarEvents = calendarMatches,
                                reminderResults = reminderMatches,
                                bookmarkResults = bookmarkMatches,
                                notedResults = notedMatches,
                                noteResults = noteMatches,
                                appSettingResults = appSettingsMatches,
                                appShortcutResults = appShortcutMatches,
                                recencyIndex = recencyIndex,
                        )
                }

        private fun shouldSkipSearch(query: String): Boolean = query.isBlank()

        private fun scheduleShortcutIconPrefetch(matches: List<StaticShortcut>) {
                if (isLowRamDevice || matches.isEmpty()) return
                val targets = matches.take(SHORTCUT_ICON_PREFETCH_COUNT)
                synchronized(shortcutIconPrefetchLock) {
                        shortcutIconPrefetchJob?.cancel()
                        shortcutIconPrefetchJob =
                                shortcutIconPrefetchScope.launch {
                                        prefetchShortcutIcons(context, targets, shortcutIconSizePx)
                                }
                }
        }

        private suspend fun findNicknameOnlyFiles(
                displayNameFiles: List<DeviceFile>,
                queryContext: SearchQueryContext,
                enabledFileTypes: Set<FileType>,
                canSearchFiles: Boolean,
                excludedFileUris: Set<String>,
                excludedFileExtensions: Set<String>,
                folderWhitelistPatterns: Set<String>,
                folderBlacklistPatterns: Set<String>,
                showFolders: Boolean,
                showSystemFiles: Boolean,
                nicknameOnlyFileUriHydrationLimit: Int,
        ): List<DeviceFile> {
                if (!canSearchFiles) return emptyList()

                val nicknameMatchingUris =
                        userPreferences.findFilesWithMatchingNickname(queryContext.normalizedQuery).filterNot {
                                excludedFileUris.contains(it)
                        }

                if (nicknameMatchingUris.isEmpty()) return emptyList()

                val displayNameMatchedUris = displayNameFiles.map { it.uri.toString() }.toSet()
                val nicknameOnlyUris =
                        nicknameMatchingUris.filterNot { displayNameMatchedUris.contains(it) }
                val limitedNicknameOnlyUris =
                        nicknameOnlyUris.take(nicknameOnlyFileUriHydrationLimit)
                // The same visibility rules as display-name matches.
                val isVisible =
                        FileSearchAlgorithm.visibilityPredicate(
                                enabledFileTypes = enabledFileTypes,
                                excludedFileUris = excludedFileUris,
                                excludedFileExtensions = excludedFileExtensions,
                                folderWhitelistPatterns = folderWhitelistPatterns,
                                folderBlacklistPatterns = folderBlacklistPatterns,
                                showFolders = showFolders,
                                showSystemFiles = showSystemFiles,
                        )

                return if (limitedNicknameOnlyUris.isNotEmpty()) {
                        fileRepository.getFilesByUris(limitedNicknameOnlyUris.toSet()).filter { file ->
                                isVisible(file) && file.displayName.contains(".")
                        }
                } else {
                        emptyList()
                }
        }

        private suspend fun findNicknameOnlyCalendarEvents(
                displayNameEvents: List<CalendarEventInfo>,
                queryContext: SearchQueryContext,
                canSearchCalendar: Boolean,
                excludedCalendarEventIds: Set<Long>,
        ): List<CalendarEventInfo> {
                if (!canSearchCalendar) return emptyList()

                val nicknameMatchingEventIds =
                        userPreferences.findCalendarEventsWithMatchingNickname(queryContext.normalizedQuery).filterNot {
                                excludedCalendarEventIds.contains(it)
                        }
                if (nicknameMatchingEventIds.isEmpty()) return emptyList()

                val displayNameMatchedIds = displayNameEvents.map { it.eventId }.toSet()
                val nicknameOnlyIds =
                        nicknameMatchingEventIds.filterNot { displayNameMatchedIds.contains(it) }

                return if (nicknameOnlyIds.isNotEmpty()) {
                        calendarRepository.getEventsByIdsForSearch(
                                ids = nicknameOnlyIds.filter { it > 0L }.toSet(),
                                includePastEvents = calendarPreferences.getIncludePastEvents(),
                        )
                } else {
                        emptyList()
                }
        }
}
