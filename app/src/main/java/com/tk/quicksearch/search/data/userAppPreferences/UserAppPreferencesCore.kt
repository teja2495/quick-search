package com.tk.quicksearch.search.data.userAppPreferences

import android.content.Context
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.core.CallingApp
import com.tk.quicksearch.search.core.CustomSearchEngine
import com.tk.quicksearch.search.core.CustomTool
import com.tk.quicksearch.search.core.MessagingApp
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.data.CalendarRepository
import com.tk.quicksearch.search.glance.TodayGlanceEvents
import com.tk.quicksearch.search.glance.loadTodayGlanceEvents
import com.tk.quicksearch.search.glance.markTodayGlanceEventDone
import com.tk.quicksearch.search.glance.undoTodayGlanceEventDone
import com.tk.quicksearch.search.data.preferences.*
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.noted.NotedEndAlias
import com.tk.quicksearch.search.searchHistory.SearchHistoryPreferences
import com.tk.quicksearch.searchEngines.AliasValidator.isValidGeneralAliasCode
import com.tk.quicksearch.searchEngines.AliasValidator.normalizeShortcutCodeInput
import com.tk.quicksearch.shared.util.isPhysicalKeyboardConnected
import com.tk.quicksearch.tools.aiSearch.AiSearchLlmProviderId
import com.tk.quicksearch.tools.aiSearch.CustomLlmProviderConfig
import com.tk.quicksearch.tools.tasker.TaskerIntentTool

internal const val AI_STARTUP_PREFS_NAME = "ai_startup_state"
internal const val KEY_HAS_CONFIGURED_AI_PROVIDER = "has_configured_ai_provider"

open class UserAppPreferencesCore(protected val context: Context) {

    protected val sharedPrefs by lazy {
        context.getSharedPreferences(
                com.tk.quicksearch.search.data.preferences.BasePreferences.PREFS_NAME,
                android.content.Context.MODE_PRIVATE,
        )
    }

    // Feature-specific preference managers - lazy to avoid blocking construction
    protected val appPreferences by lazy { AppPreferences(context) }
    protected val contactPreferences by lazy { ContactPreferences(context) }
    protected val filePreferences by lazy { FilePreferences(context) }
    protected val settingsPreferences by lazy { SettingsPreferences(context) }
    protected val calendarPreferences by lazy { CalendarPreferences(context) }
    protected val notesPreferences by lazy { NotesPreferences(context) }
    protected val reminderPreferences by lazy { ReminderPreferences(context) }
    protected val gesturesPreferences by lazy { GesturesPreferences(context) }
    protected val edgeGesturePreferences by lazy { EdgeGesturePreferences(context) }
    protected val floatingButtonPreferences by lazy { FloatingButtonPreferences(context) }
    protected val appShortcutPreferences by lazy { AppShortcutPreferences(context) }
    protected val folderPreferences by lazy { FolderPreferences(context) }
    protected val nicknamePreferences by lazy { NicknamePreferences(context) }
    protected val triggerPreferences by lazy { TriggerPreferences(context) }
    protected val taskerIntentPreferences by lazy { TaskerIntentPreferences(context) }
    protected val weatherPreferences by lazy { WeatherPreferences(context) }
    protected val searchEnginePreferences by lazy { SearchEnginePreferences(context) }
    protected val aliasPreferences by lazy { AliasPreferences(context) }
    protected val customLlmProviderPreferences by lazy { CustomLlmProviderPreferences(context) }
    protected val webSearchPreferences by lazy { WebSearchPreferences(context) }
    protected val llmPreferences by lazy { LlmPreferences(context) }
    val uiPreferences by lazy { UiPreferences(context) }
    protected val amazonPreferences by lazy { AmazonPreferences(context) }
    protected val recentSearchesPreferences by lazy { SearchHistoryPreferences(context) }
    protected val recentResultOpensPreferences by lazy { RecentResultOpensPreferences(context) }
    protected val startupPreferences by lazy { StartupPreferencesFacade(context) }
    protected val aiStartupPreferences by lazy {
        context.applicationContext.getSharedPreferences(
                AI_STARTUP_PREFS_NAME,
                android.content.Context.MODE_PRIVATE,
        )
    }


    /**
     * Optimized: Loads all preferences needed during startup in a single batch operation. Uses
     * SharedPreferences.getAll() to minimize disk I/O operations.
     */
    fun getStartupPreferences(): StartupPreferencesFacade.StartupPreferences = startupPreferences.getStartupPreferences()

    /**
     * Loads all startup configuration in a single atomic operation for maximum performance. This
     * consolidates critical preferences, cached apps data, and startup preferences into one batch
     * read operation, minimizing disk I/O during app launch.
     */
    fun loadStartupConfig(): StartupPreferencesFacade.StartupConfig = startupPreferences.loadStartupConfig()

    // ============================================================================
    // App Preferences
    // ============================================================================

    fun getPinnedNonAppItemOrder(): List<String> =
            PreferenceUtils.getStringListPref(
                    sharedPrefs,
                    BasePreferences.KEY_PINNED_NON_APP_ITEM_ORDER,
            )

    fun setPinnedNonAppItemOrder(order: List<String>): List<String> =
            order.distinct().also {
                PreferenceUtils.setStringListPref(
                        sharedPrefs,
                        BasePreferences.KEY_PINNED_NON_APP_ITEM_ORDER,
                        it,
                )
            }

    fun getExcludedOtherItemIds(): Set<String> =
            PreferenceUtils.getExcludedStringItems(sharedPrefs, BasePreferences.KEY_EXCLUDED_OTHER_ITEMS)

    fun excludeOtherItem(id: String): Set<String> =
            PreferenceUtils.excludeStringItem(sharedPrefs, BasePreferences.KEY_EXCLUDED_OTHER_ITEMS, id)

    fun removeExcludedOtherItem(id: String): Set<String> =
            PreferenceUtils.removeExcludedStringItem(sharedPrefs, BasePreferences.KEY_EXCLUDED_OTHER_ITEMS, id)

    fun clearAllExcludedOtherItems(): Set<String> =
            PreferenceUtils.clearAllExcludedStringItems(sharedPrefs, BasePreferences.KEY_EXCLUDED_OTHER_ITEMS)

    fun getSuggestionHiddenPackages(): Set<String> = appPreferences.getSuggestionHiddenPackages()

    fun getResultHiddenPackages(): Set<String> = appPreferences.getResultHiddenPackages()

    fun getAllAppsHiddenPackages(): Set<String> = appPreferences.getAllAppsHiddenPackages()

    fun getPinnedPackages(): Set<String> = appPreferences.getPinnedPackages()

    fun getPinnedPackageOrder(): List<String> = appPreferences.getPinnedPackageOrder()

    fun setPinnedPackageOrder(packageNames: List<String>): List<String> =
            appPreferences.setPinnedPackageOrder(packageNames)

    fun hidePackageInSuggestions(packageName: String): Set<String> =
            appPreferences.hidePackageInSuggestions(packageName)

    fun hidePackageInResults(packageName: String): Set<String> =
            appPreferences.hidePackageInResults(packageName)

    fun unhidePackageInSuggestions(packageName: String): Set<String> =
            appPreferences.unhidePackageInSuggestions(packageName)

    fun unhidePackageInResults(packageName: String): Set<String> =
            appPreferences.unhidePackageInResults(packageName)

    fun hidePackageInAllApps(packageName: String): Set<String> =
            appPreferences.hidePackageInAllApps(packageName)

    fun unhidePackageInAllApps(packageName: String): Set<String> =
            appPreferences.unhidePackageInAllApps(packageName)

    fun pinPackage(packageName: String): Set<String> = appPreferences.pinPackage(packageName)

    fun unpinPackage(packageName: String): Set<String> = appPreferences.unpinPackage(packageName)

    fun getAppIconOverride(packageName: String) = appPreferences.getAppIconOverride(packageName)

    fun setAppIconOverride(
        packageName: String,
        iconPackPackage: String,
        drawableName: String,
    ) = appPreferences.setAppIconOverride(packageName, iconPackPackage, drawableName)

    fun setAppIconToSystemDefault(packageName: String) =
            appPreferences.setAppIconToSystemDefault(packageName)

    fun getAppIconOverridePackageNames(): Set<String> =
            appPreferences.getAppIconOverridePackageNames()

    fun clearAppIconOverrides(packageNames: Collection<String>) =
            appPreferences.clearAppIconOverrides(packageNames)

    fun clearAllHiddenAppsInSuggestions(): Set<String> =
            appPreferences.clearAllHiddenAppsInSuggestions()

    fun clearAllHiddenAppsInResults(): Set<String> = appPreferences.clearAllHiddenAppsInResults()

    fun clearAllHiddenAppsInAllApps(): Set<String> = appPreferences.clearAllHiddenAppsInAllApps()

    fun getAppLaunchCount(packageName: String): Int = appPreferences.getAppLaunchCount(packageName)

    fun getAppLaunchCount(packageName: String, userHandleId: Int?): Int =
        appPreferences.getAppLaunchCount(packageName, userHandleId)

    fun incrementAppLaunchCount(packageName: String) =
        appPreferences.incrementAppLaunchCount(packageName)

    fun incrementAppLaunchCount(packageName: String, userHandleId: Int?) =
        appPreferences.incrementAppLaunchCount(packageName, userHandleId)

    fun getAllAppLaunchCounts(): Map<String, Int> = appPreferences.getAllAppLaunchCounts()

    fun recordOtherProfileAppLaunch(launchCountKey: String) =
        appPreferences.recordOtherProfileAppLaunch(launchCountKey)

    fun getOtherProfileAppLaunchTimes(): Map<String, Long> = appPreferences.getOtherProfileAppLaunchTimes()

    fun getRecentAppLaunches(): List<String> = appPreferences.getRecentAppLaunches()

    fun setRecentAppLaunches(packageNames: List<String>): List<String> =
            appPreferences.setRecentAppLaunches(packageNames)

    fun addRecentAppLaunch(packageName: String): List<String> =
            appPreferences.addRecentAppLaunch(packageName)

    // ============================================================================
    // Contact Preferences
    // ============================================================================

    fun getPinnedContactIds(): Set<Long> = contactPreferences.getPinnedContactIds()

    fun getPinnedContactOrder(): List<Long> = contactPreferences.getPinnedContactOrder()

    fun setPinnedContactOrder(order: List<Long>): List<Long> =
            contactPreferences.setPinnedContactOrder(order)

    fun getExcludedContactIds(): Set<Long> = contactPreferences.getExcludedContactIds()

    fun pinContact(contactId: Long): Set<Long> = contactPreferences.pinContact(contactId)

    fun unpinContact(contactId: Long): Set<Long> = contactPreferences.unpinContact(contactId)

    fun excludeContact(contactId: Long): Set<Long> = contactPreferences.excludeContact(contactId)

    fun removeExcludedContact(contactId: Long): Set<Long> =
            contactPreferences.removeExcludedContact(contactId)

    fun clearAllExcludedContacts(): Set<Long> = contactPreferences.clearAllExcludedContacts()

    fun getPreferredPhoneNumber(contactId: Long): String? =
            contactPreferences.getPreferredPhoneNumber(contactId)

    fun setPreferredPhoneNumber(
            contactId: Long,
            phoneNumber: String,
    ) = contactPreferences.setPreferredPhoneNumber(contactId, phoneNumber)

    fun getLastShownPhoneNumber(contactId: Long): String? =
            contactPreferences.getLastShownPhoneNumber(contactId)

    fun setLastShownPhoneNumber(
            contactId: Long,
            phoneNumber: String,
    ) = contactPreferences.setLastShownPhoneNumber(contactId, phoneNumber)

    fun isDirectDialEnabled(): Boolean = contactPreferences.isDirectDialEnabled()

    fun setDirectDialEnabled(enabled: Boolean) = contactPreferences.setDirectDialEnabled(enabled)

    fun isNumberSearchEnabled(): Boolean = contactPreferences.isNumberSearchEnabled()

    fun setNumberSearchEnabled(enabled: Boolean) = contactPreferences.setNumberSearchEnabled(enabled)

    fun hasSeenDirectDialChoice(): Boolean = contactPreferences.hasSeenDirectDialChoice()

    fun setHasSeenDirectDialChoice(seen: Boolean) =
            contactPreferences.setHasSeenDirectDialChoice(seen)

    fun isDirectDialManuallyDisabled(): Boolean =
            sharedPrefs.getBoolean(
                    com.tk.quicksearch.search.data.preferences.BasePreferences
                            .KEY_DIRECT_DIAL_MANUALLY_DISABLED,
                    false,
            )

    fun setDirectDialManuallyDisabled(disabled: Boolean) {
        sharedPrefs
                .edit()
                .putBoolean(
                        com.tk.quicksearch.search.data.preferences.BasePreferences
                                .KEY_DIRECT_DIAL_MANUALLY_DISABLED,
                        disabled,
                ).apply()
    }

    // ============================================================================
    // File Preferences
    // ============================================================================

    fun getPinnedFileUris(): Set<String> = filePreferences.getPinnedFileUris()

    fun getPinnedFileOrder(): List<String> = filePreferences.getPinnedFileOrder()

    fun setPinnedFileOrder(order: List<String>): List<String> =
            filePreferences.setPinnedFileOrder(order)

    fun getExcludedFileUris(): Set<String> = filePreferences.getExcludedFileUris()

    fun pinFile(uri: String): Set<String> = filePreferences.pinFile(uri)

    fun unpinFile(uri: String): Set<String> = filePreferences.unpinFile(uri)

    fun excludeFile(uri: String): Set<String> = filePreferences.excludeFile(uri)

    fun removeExcludedFile(uri: String): Set<String> = filePreferences.removeExcludedFile(uri)

    fun clearAllExcludedFiles(): Set<String> = filePreferences.clearAllExcludedFiles()

    fun getExcludedFileExtensions(): Set<String> = filePreferences.getExcludedFileExtensions()

    fun addExcludedFileExtension(extension: String): Set<String> =
            filePreferences.addExcludedFileExtension(extension)

    fun removeExcludedFileExtension(extension: String): Set<String> =
            filePreferences.removeExcludedFileExtension(extension)

    fun clearAllExcludedFileExtensions(): Set<String> =
            filePreferences.clearAllExcludedFileExtensions()

    fun getEnabledFileTypes(): Set<com.tk.quicksearch.search.models.FileType> =
            filePreferences.getEnabledFileTypes()

    fun setEnabledFileTypes(enabled: Set<com.tk.quicksearch.search.models.FileType>) =
            filePreferences.setEnabledFileTypes(enabled)

    fun clearEnabledFileTypes(): Set<com.tk.quicksearch.search.models.FileType> =
            filePreferences.clearEnabledFileTypes()

    fun getShowFoldersInResults(): Boolean = filePreferences.getShowFoldersInResults()

    fun setShowFoldersInResults(show: Boolean) = filePreferences.setShowFoldersInResults(show)

    internal fun isBooleanSettingEnabled(setting: BooleanSetting): Boolean =
        sharedPrefs.getBoolean(setting.preferenceKey, setting.defaultValue)

    internal fun setBooleanSetting(setting: BooleanSetting, enabled: Boolean) {
        sharedPrefs.edit().putBoolean(setting.preferenceKey, enabled).apply()
    }

    fun getShowSystemFiles(): Boolean = filePreferences.getShowSystemFiles()

    fun setShowSystemFiles(show: Boolean) = filePreferences.setShowSystemFiles(show)

    fun getFolderWhitelistPatterns(): Set<String> = filePreferences.getFolderWhitelistPatterns()

    fun setFolderWhitelistPatterns(patterns: Set<String>) =
            filePreferences.setFolderWhitelistPatterns(patterns)

    fun getFolderBlacklistPatterns(): Set<String> = filePreferences.getFolderBlacklistPatterns()

    fun setFolderBlacklistPatterns(patterns: Set<String>) =
            filePreferences.setFolderBlacklistPatterns(patterns)

    // ============================================================================
    // Settings Preferences
    // ============================================================================

    fun getPinnedSettingIds(): Set<String> = settingsPreferences.getPinnedSettingIds()

    fun getPinnedSettingOrder(): List<String> = settingsPreferences.getPinnedSettingOrder()

    fun setPinnedSettingOrder(order: List<String>): List<String> =
            settingsPreferences.setPinnedSettingOrder(order)

    fun getExcludedSettingIds(): Set<String> = settingsPreferences.getExcludedSettingIds()

    fun pinSetting(id: String): Set<String> = settingsPreferences.pinSetting(id)

    fun unpinSetting(id: String): Set<String> = settingsPreferences.unpinSetting(id)

    fun excludeSetting(id: String): Set<String> = settingsPreferences.excludeSetting(id)

    fun removeExcludedSetting(id: String): Set<String> =
            settingsPreferences.removeExcludedSetting(id)

    fun clearAllExcludedSettings(): Set<String> = settingsPreferences.clearAllExcludedSettings()

    fun isAssistantLaunchVoiceModeEnabled(): Boolean =
            settingsPreferences.isAssistantLaunchVoiceModeEnabled()

    fun setAssistantLaunchVoiceModeEnabled(enabled: Boolean) =
            settingsPreferences.setAssistantLaunchVoiceModeEnabled(enabled)

    // ============================================================================
    // Calendar Preferences
    // ============================================================================

    fun getPinnedCalendarEventIds(): Set<Long> = calendarPreferences.getPinnedEventIds()

    fun getPinnedCalendarEventOrder(): List<Long> = calendarPreferences.getPinnedEventOrder()

    fun setPinnedCalendarEventOrder(order: List<Long>): List<Long> =
            calendarPreferences.setPinnedEventOrder(order)

    fun getExcludedCalendarEventIds(): Set<Long> = calendarPreferences.getExcludedEventIds()

    fun pinCalendarEvent(eventId: Long): Set<Long> = calendarPreferences.pinEvent(eventId)

    fun unpinCalendarEvent(eventId: Long): Set<Long> = calendarPreferences.unpinEvent(eventId)

    fun excludeCalendarEvent(eventId: Long): Set<Long> = calendarPreferences.excludeEvent(eventId)

    fun removeExcludedCalendarEvent(eventId: Long): Set<Long> =
            calendarPreferences.removeExcludedEvent(eventId)

    fun clearAllExcludedCalendarEvents(): Set<Long> = calendarPreferences.clearAllExcludedEvents()

    fun getIncludePastCalendarEvents(): Boolean = calendarPreferences.getIncludePastEvents()

    fun getShowTodayEvents(): Boolean = calendarPreferences.getShowTodayEvents()

    fun setShowTodayEvents(show: Boolean) = calendarPreferences.setShowTodayEvents(show)

    fun getDefaultCalendarPackage(): String? = calendarPreferences.getDefaultCalendarPackage()

    fun setDefaultCalendarPackage(packageName: String?) =
        calendarPreferences.setDefaultCalendarPackage(packageName)

    fun markTodayCalendarEventDone(event: com.tk.quicksearch.search.models.CalendarEventInfo) = markTodayGlanceEventDone(calendarPreferences, event)

    fun undoTodayCalendarEventDone(event: com.tk.quicksearch.search.models.CalendarEventInfo) = undoTodayGlanceEventDone(calendarPreferences, event)

    internal fun getTodayGlanceEvents(repository: CalendarRepository): TodayGlanceEvents =
        loadTodayGlanceEvents(repository, calendarPreferences)

    // ============================================================================
    // Notes Preferences
    // ============================================================================

    fun getPinnedNoteIds(): Set<Long> = notesPreferences.getPinnedNoteIds()

    fun getPinnedNoteOrder(): List<Long> = notesPreferences.getPinnedNoteOrder()

    fun setPinnedNoteOrder(order: List<Long>): List<Long> =
            notesPreferences.setPinnedNoteOrder(order)

    fun pinNote(noteId: Long): Set<Long> = notesPreferences.pinNote(noteId)

    fun unpinNote(noteId: Long): Set<Long> = notesPreferences.unpinNote(noteId)

    fun nextNoteId(): Long = notesPreferences.nextNoteId()

    fun ensureNoteIdCounterAtLeast(nextCandidate: Long) =
            notesPreferences.ensureNoteIdCounterAtLeast(nextCandidate)

    fun isQuickNoteEnabled(): Boolean = notesPreferences.isQuickNoteEnabled()

    fun setQuickNoteEnabled(enabled: Boolean) = notesPreferences.setQuickNoteEnabled(enabled)

    // ============================================================================
    // Edge Gesture Preferences
    // ============================================================================

    fun getEdgeGestureConfig(): EdgeGestureConfig = edgeGesturePreferences.getConfig()

    fun setEdgeGestureEnabled(enabled: Boolean) = edgeGesturePreferences.setEnabled(enabled)

    fun setEdgeGestureSide(side: EdgeGestureSide) = edgeGesturePreferences.setSide(side)

    fun setEdgeGesturePosition(position: Float) = edgeGesturePreferences.setPosition(position)

    fun setEdgeGestureSize(size: Float) = edgeGesturePreferences.setSize(size)

    fun setEdgeGestureWidthDp(widthDp: Int) = edgeGesturePreferences.setWidthDp(widthDp)

    fun setEdgeGestureOpacity(opacity: Float) = edgeGesturePreferences.setOpacity(opacity)

    fun setEdgeGestureActivation(activation: EdgeGestureActivation) =
        edgeGesturePreferences.setActivation(activation)

    // ============================================================================
    // Floating Button Preferences
    // ============================================================================

    fun getFloatingButtonConfig(): FloatingButtonConfig = floatingButtonPreferences.getConfig()

    fun setFloatingButtonEnabled(enabled: Boolean) = floatingButtonPreferences.setEnabled(enabled)

    fun setFloatingButtonSizeDp(sizeDp: Int) = floatingButtonPreferences.setSizeDp(sizeDp)

    fun setFloatingButtonOpacity(opacity: Float) = floatingButtonPreferences.setOpacity(opacity)

    // ============================================================================
    // Reminder Preferences
    // ============================================================================

    fun getPinnedReminderIds(): Set<Long> = reminderPreferences.getPinnedReminderIds()

    fun getPinnedReminderOrder(): List<Long> = reminderPreferences.getPinnedReminderOrder()

    fun setPinnedReminderOrder(order: List<Long>): List<Long> =
            reminderPreferences.setPinnedReminderOrder(order)

    fun pinReminder(reminderId: Long): Set<Long> = reminderPreferences.pinReminder(reminderId)

    fun unpinReminder(reminderId: Long): Set<Long> = reminderPreferences.unpinReminder(reminderId)

    fun setNotedItemPinned(key: String, pinned: Boolean) = reminderPreferences.setNotedItemPinned(key, pinned)


    fun getIncludePastReminders(): Boolean = reminderPreferences.getIncludePastReminders()

    fun setIncludePastReminders(value: Boolean) = reminderPreferences.setIncludePastReminders(value)

    // ============================================================================
    // Gesture Preferences
    // ============================================================================

    fun actionFor(direction: SwipeDirection): SwipeGestureAction = gesturesPreferences.actionFor(direction)

    fun actionFor(gesture: HomeGesture, isDefaultLauncher: Boolean = true): HomeSwipeGestureAction =
        gesturesPreferences.actionFor(gesture, isDefaultLauncher)

    fun setActionFor(direction: SwipeDirection, action: SwipeGestureAction) =
        gesturesPreferences.setActionFor(direction, action)

    fun setActionFor(gesture: HomeGesture, action: HomeSwipeGestureAction) =
        gesturesPreferences.setActionFor(gesture, action)

    fun customActionFor(direction: SwipeDirection): String? = gesturesPreferences.customActionFor(direction)

    fun customActionFor(gesture: HomeGesture): String? = gesturesPreferences.customActionFor(gesture)

    fun setCustomActionFor(direction: SwipeDirection, actionJson: String?) =
        gesturesPreferences.setCustomActionFor(direction, actionJson)

    fun setCustomActionFor(gesture: HomeGesture, actionJson: String?) =
        gesturesPreferences.setCustomActionFor(gesture, actionJson)

    fun aliasTargetFor(direction: SwipeDirection): String? = gesturesPreferences.aliasTargetFor(direction)

    fun aliasTargetFor(gesture: HomeGesture): String? = gesturesPreferences.aliasTargetFor(gesture)

    fun setAliasTargetFor(direction: SwipeDirection, targetId: String?) =
        gesturesPreferences.setAliasTargetFor(direction, targetId)

    fun setAliasTargetFor(gesture: HomeGesture, targetId: String?) =
        gesturesPreferences.setAliasTargetFor(gesture, targetId)

    fun isLauncherSwipeRightEnabled(): Boolean = gesturesPreferences.isLauncherSwipeRightEnabled()

    fun setLauncherSwipeRightEnabled(enabled: Boolean) = gesturesPreferences.setLauncherSwipeRightEnabled(enabled)

    // ============================================================================
    // App Shortcut Preferences
    // ============================================================================

    fun getPinnedAppShortcutIds(): Set<String> = appShortcutPreferences.getPinnedAppShortcutIds()

    fun getPinnedAppShortcutOrder(): List<String> = appShortcutPreferences.getPinnedAppShortcutOrder()

    fun setPinnedAppShortcutOrder(order: List<String>): List<String> =
            appShortcutPreferences.setPinnedAppShortcutOrder(order)

    fun getExcludedAppShortcutIds(): Set<String> =
            appShortcutPreferences.getExcludedAppShortcutIds()

    fun getDisabledAppShortcutIds(): Set<String> =
            appShortcutPreferences.getDisabledAppShortcutIds()

    fun pinAppShortcut(id: String): Set<String> = appShortcutPreferences.pinAppShortcut(id)

    fun unpinAppShortcut(id: String): Set<String> = appShortcutPreferences.unpinAppShortcut(id)

    fun excludeAppShortcut(id: String): Set<String> = appShortcutPreferences.excludeAppShortcut(id)

    fun removeExcludedAppShortcut(id: String): Set<String> =
            appShortcutPreferences.removeExcludedAppShortcut(id)

    fun clearAllExcludedAppShortcuts(): Set<String> =
            appShortcutPreferences.clearAllExcludedAppShortcuts()

    fun setAppShortcutEnabled(
            id: String,
            enabled: Boolean,
    ): Set<String> = appShortcutPreferences.setAppShortcutEnabled(id, enabled)

    fun setAppShortcutsEnabled(
            ids: Collection<String>,
            enabled: Boolean,
    ): Set<String> = appShortcutPreferences.setAppShortcutsEnabled(ids, enabled)

    fun setAllAppShortcutsEnabled(
            packageName: String,
            enabled: Boolean,
    ): Set<String> = appShortcutPreferences.setAllAppShortcutsEnabled(packageName, enabled)

    fun enableAppShortcutOverridingApp(
            packageName: String,
            id: String,
            otherAppShortcutIds: Collection<String>,
    ): Set<String> =
            appShortcutPreferences.enableAppShortcutOverridingApp(packageName, id, otherAppShortcutIds)

    fun getAppShortcutIconOverride(id: String): String? =
            appShortcutPreferences.getAppShortcutIconOverride(id)

    fun getAllAppShortcutIconOverrides(): Map<String, String> =
            appShortcutPreferences.getAllAppShortcutIconOverrides()

    fun setAppShortcutIconOverride(
            id: String,
            iconBase64: String?,
    ) = appShortcutPreferences.setAppShortcutIconOverride(id, iconBase64)

    // ============================================================================
    // Nickname Preferences
    // ============================================================================

    fun reloadNicknameCaches() = nicknamePreferences.reloadCaches()

    fun getAllAppNicknames(): Map<String, String> = nicknamePreferences.getAllAppNicknames()

    /** Changes whenever any nickname, trigger or alias entry is written. */
    fun getSearchCustomizationVersion(): Long = nicknamePreferences.getSearchCustomizationVersion()

    fun getAppNickname(appKey: String): String? =
            nicknamePreferences.getAppNickname(appKey)

    fun setAppNickname(
            appKey: String,
            nickname: String?,
    ) = nicknamePreferences.setAppNickname(appKey, nickname)

    fun getAllAppShortcutNicknames(): Map<String, String> =
            nicknamePreferences.getAllAppShortcutNicknames()

    fun getAppShortcutNickname(shortcutId: String): String? =
            nicknamePreferences.getAppShortcutNickname(shortcutId)

    fun setAppShortcutNickname(
            shortcutId: String,
            nickname: String?,
    ) = nicknamePreferences.setAppShortcutNickname(shortcutId, nickname)

    fun getAllContactNicknames(): Map<Long, String> =
            nicknamePreferences.getAllContactNicknames()

    fun getContactNickname(contactId: Long): String? =
            nicknamePreferences.getContactNickname(contactId)

    fun setContactNickname(
            contactId: Long,
            nickname: String?,
    ) = nicknamePreferences.setContactNickname(contactId, nickname)

    fun getAllFileNicknames(): Map<String, String> = nicknamePreferences.getAllFileNicknames()

    fun getAllFileNicknamesById(): Map<Long, String> = nicknamePreferences.getAllFileNicknamesById()

    fun getFileNickname(uri: String): String? = nicknamePreferences.getFileNickname(uri)

    fun setFileNickname(
            uri: String,
            nickname: String?,
    ) = nicknamePreferences.setFileNickname(uri, nickname)

    fun getAllSettingNicknames(): Map<String, String> = nicknamePreferences.getAllSettingNicknames()

    fun getSettingNickname(id: String): String? = nicknamePreferences.getSettingNickname(id)

    fun setSettingNickname(
            id: String,
            nickname: String?,
    ) = nicknamePreferences.setSettingNickname(id, nickname)

    /** Finds contact IDs that have nicknames matching the query. */
    fun findContactsWithMatchingNickname(query: String): Set<Long> =
            mergeSets(
                    nicknamePreferences.findContactsWithMatchingNickname(query),
                    triggerPreferences.findContactsWithMatchingTrigger(query),
            )

    /** Finds file URIs that have nicknames matching the query. */
    fun findFilesWithMatchingNickname(query: String): Set<String> =
            mergeSets(
                    nicknamePreferences.findFilesWithMatchingNickname(query),
                    triggerPreferences.findFilesWithMatchingTrigger(query),
            )

    /** Finds settings that have triggers matching the query. */
    fun findSettingsWithMatchingTrigger(query: String): Set<String> =
            triggerPreferences.findSettingsWithMatchingTrigger(query)

    /** Finds settings that have nicknames matching the query. */
    fun findSettingsWithMatchingNickname(query: String): Set<String> =
            mergeSets(
                    nicknamePreferences.findSettingsWithMatchingNickname(query),
                    triggerPreferences.findSettingsWithMatchingTrigger(query),
            )

    private fun <T> mergeSets(
            first: Set<T>,
            second: Set<T>,
    ): Set<T> =
            when {
                first.isEmpty() -> second
                second.isEmpty() -> first
                else -> HashSet<T>(first.size + second.size).apply {
                    addAll(first)
                    addAll(second)
                }
            }

    /** Finds calendar event IDs that have nicknames matching the query. */
    fun findCalendarEventsWithMatchingNickname(query: String): Set<Long> =
            nicknamePreferences.findCalendarEventsWithMatchingNickname(query)

    fun getAllCalendarEventNicknames(): Map<Long, String> =
            nicknamePreferences.getAllCalendarEventNicknames()

    fun getCalendarEventNickname(eventId: Long): String? =
            nicknamePreferences.getCalendarEventNickname(eventId)

    fun setCalendarEventNickname(
            eventId: Long,
            nickname: String?,
    ) = nicknamePreferences.setCalendarEventNickname(eventId, nickname)

    fun hasAnyNicknameItems(): Boolean = nicknamePreferences.hasAnyNickname()

    // ============================================================================
    // Trigger Preferences
    // ============================================================================

    fun getAppTrigger(packageName: String): ResultTrigger? = triggerPreferences.getAppTrigger(packageName)

    fun setAppTrigger(packageName: String, trigger: ResultTrigger?) =
            triggerPreferences.setAppTrigger(packageName, trigger)

    fun getAppShortcutTrigger(shortcutId: String): ResultTrigger? =
            triggerPreferences.getAppShortcutTrigger(shortcutId)

    fun setAppShortcutTrigger(shortcutId: String, trigger: ResultTrigger?) =
            triggerPreferences.setAppShortcutTrigger(shortcutId, trigger)

    fun getAllAppShortcutTriggers(): Map<String, ResultTrigger> =
            triggerPreferences.getAllAppShortcutTriggers()

    fun getContactTrigger(contactId: Long): ResultTrigger? =
            triggerPreferences.getContactTrigger(contactId)

    fun setContactTrigger(contactId: Long, trigger: ResultTrigger?) =
            triggerPreferences.setContactTrigger(contactId, trigger)

    fun getContactActionTrigger(
            contactId: Long,
            action: com.tk.quicksearch.search.contacts.models.ContactCardAction,
    ): ResultTrigger? =
            triggerPreferences.getContactActionTrigger(contactId, action)

    fun setContactActionTrigger(
            contactId: Long,
            action: com.tk.quicksearch.search.contacts.models.ContactCardAction,
            trigger: ResultTrigger?,
    ) = triggerPreferences.setContactActionTrigger(contactId, action, trigger)

    fun getAllContactActionTriggers():
            Map<com.tk.quicksearch.search.data.preferences.ContactActionTriggerKey, ResultTrigger> =
            triggerPreferences.getAllContactActionTriggers()

    fun getFileTrigger(uri: String): ResultTrigger? = triggerPreferences.getFileTrigger(uri)

    fun setFileTrigger(uri: String, trigger: ResultTrigger?) =
            triggerPreferences.setFileTrigger(uri, trigger)

    fun getSettingTrigger(id: String): ResultTrigger? = triggerPreferences.getSettingTrigger(id)

    fun setSettingTrigger(id: String, trigger: ResultTrigger?) =
            triggerPreferences.setSettingTrigger(id, trigger)

    fun getNoteTrigger(noteId: Long): ResultTrigger? = triggerPreferences.getNoteTrigger(noteId)

    fun setNoteTrigger(noteId: Long, trigger: ResultTrigger?) =
            triggerPreferences.setNoteTrigger(noteId, trigger)

    fun getAllTriggerWordsById(): Map<String, String> =
            triggerPreferences.getAllTriggerWordsById()

    /** Includes the Noted aliases (with their defaults) only while Noted Integration is on. */
    fun getAllAliasWordsById(): Map<String, String> =
            aliasPreferences.getAllAliasWordsById() - NotedEndAlias.all.map { it.aliasTargetId }.toSet() +
                NotedEndAlias.activeAliasesById(context)

    fun hasAnyTriggerItems(): Boolean = triggerPreferences.hasAnyTrigger()

    fun findNotesWithMatchingTrigger(query: String): Set<Long> =
            triggerPreferences.findNotesWithMatchingTrigger(query)

    // ============================================================================
}
