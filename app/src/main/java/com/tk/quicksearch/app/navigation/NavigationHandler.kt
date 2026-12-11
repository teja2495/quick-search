package com.tk.quicksearch.app.navigation

import com.tk.quicksearch.searchEngines.IN_APP_BROWSER_PACKAGE
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import com.tk.quicksearch.search.apps.appLock.SearchTargetAppLock
import com.tk.quicksearch.search.contacts.utils.ContactIntentHelpers
import com.tk.quicksearch.search.core.intentHelpers.IntentHelpers
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.shared.util.isLikelyWebUrl
import com.tk.quicksearch.shared.util.normalizeToBrowsableUrl
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsSearchHandler
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.searchHistory.RecentSearchEntry

class NavigationHandler(
    private val application: Application,
    private val userPreferences: UserAppPreferences,
    private val settingsSearchHandler: DeviceSettingsSearchHandler,
    private val currentQueryProvider: () -> String,
    private val onRequestAiSearch: (String, Boolean) -> Unit,
    private val onClearQuery: () -> Unit,
    private val onExternalNavigation: () -> Unit,
    private val onAppLaunched: (AppInfo) -> Unit,
    private val showToastCallback: (Int, String?) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun openUsageAccessSettings() {
        IntentHelpers.openUsageAccessSettings(application)
        onExternalNavigation()
    }

    fun openAppSettings() {
        IntentHelpers.openAppSettings(application)
        onExternalNavigation()
    }

    fun openAllFilesAccessSettings() {
        IntentHelpers.openAllFilesAccessSettings(application)
        onExternalNavigation()
    }

    fun openFilesPermissionSettings() {
        val targetMethod =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                IntentHelpers::openAllFilesAccessSettings
            } else {
                IntentHelpers::openAppSettings
            }
        targetMethod(application)
        onExternalNavigation()
    }

    fun openContactPermissionSettings() {
        IntentHelpers.openAppSettings(application)
        onExternalNavigation()
    }

    fun openCalendarPermissionSettings() {
        IntentHelpers.openAppSettings(application)
        onExternalNavigation()
    }

    fun launchApp(
        appInfo: AppInfo,
        launchContext: Context,
    ) {
        launchApp(
            appInfo = appInfo,
            launchContext = launchContext,
            launchAdjacent = false,
            clearSearchSurfaceAfterLaunch = true,
        )
    }

    fun launchAppInSplitScreen(
        appInfo: AppInfo,
        launchContext: Context,
    ) {
        launchApp(
            appInfo = appInfo,
            launchContext = launchContext,
            launchAdjacent = true,
            clearSearchSurfaceAfterLaunch = false,
        )
    }

    private fun launchApp(
        appInfo: AppInfo,
        launchContext: Context,
        launchAdjacent: Boolean,
        clearSearchSurfaceAfterLaunch: Boolean,
    ) {
        if (!appInfo.hasLaunchIntent) {
            IntentHelpers.openAppInfo(application, appInfo.packageName)
            onExternalNavigation()
            onClearQuery()
            return
        }

        IntentHelpers.launchApp(launchContext, appInfo, launchAdjacent) { stringResId, formatArg ->
            showToastCallback(stringResId, formatArg)
        }
        userPreferences.incrementAppLaunchCount(appInfo.packageName, appInfo.userHandleId)
        userPreferences.addRecentAppLaunch(appInfo.launchCountKey())
        if (appInfo.userHandleId != null) {
            userPreferences.recordOtherProfileAppLaunch(appInfo.launchCountKey())
        }
        if (clearSearchSurfaceAfterLaunch) {
            onClearQuery()
        }
        onAppLaunched(appInfo)
    }

    fun openAppInfo(appInfo: AppInfo) {
        IntentHelpers.openAppInfo(application, appInfo.packageName)
        onExternalNavigation()
    }

    fun openAppInfo(packageName: String) {
        IntentHelpers.openAppInfo(application, packageName)
        onExternalNavigation()
    }

    fun requestUninstall(appInfo: AppInfo) {
        IntentHelpers.requestUninstall(application, appInfo) { stringResId, formatArg ->
            showToastCallback(stringResId, formatArg)
        }
    }

    /** [alternate] (long press) opens it the opposite way: app ↔ In-App Browser. */
    fun openSearchUrl(
        query: String,
        searchEngine: SearchEngine,
        addToSearchHistory: Boolean = true,
        alternate: Boolean = false,
    ) {
        val trimmedQuery = query.trim()

        if (searchEngine == SearchEngine.DIRECT_SEARCH) {
            onRequestAiSearch(trimmedQuery, addToSearchHistory)
            return
        }

        val amazonDomain =
            if (searchEngine == SearchEngine.AMAZON) {
                userPreferences.getAmazonDomain()
            } else {
                null
            }
        val targetPackages = SearchTargetAppLock.enginePackages(application, trimmedQuery, searchEngine, amazonDomain)
        AppLockGate.runAfterUnlockAny(application, targetPackages) {
            // Save the query to recent queries
            if (addToSearchHistory && trimmedQuery.isNotEmpty()) {
                userPreferences.addRecentItem(RecentSearchEntry.Query(trimmedQuery))
            }

            if (alternate) {
                IntentHelpers.openSearchUrlAlternate(application, trimmedQuery, searchEngine, amazonDomain, showToastCallback)
            } else {
                IntentHelpers.openSearchUrl(application, trimmedQuery, searchEngine, amazonDomain, showToastCallback)
            }

            // Always clear query after search
            onClearQuery()
        }
    }

    fun openSearchTarget(
        query: String,
        target: SearchTarget,
        addToSearchHistory: Boolean = true,
        alternate: Boolean = false,
    ) {
        val trimmedQuery = query.trim()
        when (target) {
            is SearchTarget.Engine -> {
                openSearchUrl(trimmedQuery, target.engine, addToSearchHistory, alternate)
            }

            is SearchTarget.Browser -> {
                // Long press on another browser opens the In-App Browser; on the In-App Browser, the same as a tap.
                val browserPackage = if (alternate) IN_APP_BROWSER_PACKAGE else target.app.packageName
                AppLockGate.runAfterUnlockAny(application, SearchTargetAppLock.packagesFor(application, trimmedQuery, target)) {
                    if (addToSearchHistory && trimmedQuery.isNotEmpty()) {
                        userPreferences.addRecentItem(RecentSearchEntry.Query(trimmedQuery))
                    }

                    if (isLikelyWebUrl(trimmedQuery)) {
                        IntentHelpers.openBrowserUrl(
                            application,
                            normalizeToBrowsableUrl(trimmedQuery) ?: trimmedQuery,
                            browserPackage,
                        ) { stringResId, formatArg -> showToastCallback(stringResId, formatArg) }
                    } else {
                        IntentHelpers.openBrowserSearch(
                            application,
                            trimmedQuery,
                            browserPackage,
                        ) { stringResId, formatArg -> showToastCallback(stringResId, formatArg) }
                    }

                    onClearQuery()
                }
            }

            is SearchTarget.Custom -> {
                val lockedPackages =
                    SearchTargetAppLock.packagesFor(application, trimmedQuery, target) +
                        if (alternate) {
                            // A long press may open the app that handles the link instead.
                            SearchTargetAppLock.customPackages(application, trimmedQuery, target.custom.urlTemplate, null)
                        } else {
                            emptyList()
                        }
                AppLockGate.runAfterUnlockAny(application, lockedPackages.distinct()) {
                    if (addToSearchHistory && trimmedQuery.isNotEmpty()) {
                        userPreferences.addRecentItem(RecentSearchEntry.Query(trimmedQuery))
                    }

                    val showToast: (Int, String?) -> Unit = { stringResId, formatArg -> showToastCallback(stringResId, formatArg) }
                    if (alternate) {
                        IntentHelpers.openCustomSearchUrlAlternate(
                            application,
                            trimmedQuery,
                            target.custom.urlTemplate,
                            target.custom.browserPackage,
                            showToast,
                        )
                    } else {
                        IntentHelpers.openCustomSearchUrl(
                            application,
                            trimmedQuery,
                            target.custom.urlTemplate,
                            target.custom.browserPackage,
                            showToast,
                        )
                    }

                    onClearQuery()
                }
            }
        }
    }

    fun searchIconPacks() {
        val query = application.getString(R.string.settings_icon_pack_search_query)
        openSearchUrl(query, SearchEngine.GOOGLE_PLAY, addToSearchHistory = false)
    }

    fun openFile(deviceFile: DeviceFile) {
        recordQueryBeforeResultOpen()
        userPreferences.addRecentItem(RecentSearchEntry.File(deviceFile.uri.toString()))
        onClearQuery()
        mainHandler.post {
            IntentHelpers.openFile(application, deviceFile) { stringResId, formatArg ->
                showToastCallback(stringResId, formatArg)
            }
        }
    }

    fun recordFileOpen(deviceFile: DeviceFile) {
        userPreferences.addRecentItem(RecentSearchEntry.File(deviceFile.uri.toString()))
    }

    fun openContainingFolder(deviceFile: DeviceFile) {
        onClearQuery()
        mainHandler.post {
            IntentHelpers.openContainingFolder(application, deviceFile) { stringResId, formatArg ->
                showToastCallback(stringResId, formatArg)
            }
        }
    }

    fun openSetting(setting: DeviceSetting) {
        recordQueryBeforeResultOpen()
        settingsSearchHandler.openSetting(setting)
        onClearQuery()
    }

    fun openContact(contactInfo: ContactInfo) {
        val success = ContactIntentHelpers.openContact(application, contactInfo) { stringResId ->
            showToastCallback(stringResId, null)
        }
        if (!success) {
            return
        }
        recordQueryBeforeResultOpen()
        userPreferences.addRecentItem(RecentSearchEntry.Contact(contactInfo.contactId))
        // Always clear query after opening contact
        onClearQuery()
    }

    fun openEmail(email: String) {
        val success = ContactIntentHelpers.composeEmail(application, email) { stringResId ->
            showToastCallback(stringResId, null)
        }
        if (success) {
            onExternalNavigation()
        }
    }

    fun openCalendarEvent(event: CalendarEventInfo) {
        userPreferences.recordCalendarEventOpen(event.eventId)
        mainHandler.post {
            IntentHelpers.openCalendarEvent(
                context = application,
                eventId = event.eventId,
                calendarPackageName = userPreferences.getDefaultCalendarPackage(),
            ) { stringResId, _ ->
                showToastCallback(stringResId, null)
            }
        }
        onClearQuery()
    }

    private fun recordQueryBeforeResultOpen() {
        val query = currentQueryProvider().trim()
        if (query.isNotEmpty()) {
            userPreferences.addRecentItem(RecentSearchEntry.Query(query))
        }
    }
}
