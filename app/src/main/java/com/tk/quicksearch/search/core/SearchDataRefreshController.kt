package com.tk.quicksearch.search.core

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tk.quicksearch.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A source that Settings > Refresh Data reloads, in the order they run. */
enum class DataRefreshStep {
    APPS,
    APP_SHORTCUTS,
    CONTACTS,
    FILES,
    CALENDAR,
    DEVICE_SETTINGS,
    NOTES_AND_REMINDERS,
    SEARCH_ENGINES,

    /** Noted, Tasker, the Quick Search settings catalog and recent items; always runs. */
    QUICK_SEARCH,
}

/** Where a running Refresh Data is: the step in progress and how many steps are done. */
data class DataRefreshProgress(
    val step: DataRefreshStep?,
    val completedSteps: Int,
    val totalSteps: Int,
)

/** The sources to refresh: those whose section is on and, where one is needed, permitted. */
internal fun dataRefreshSteps(
    disabledSections: Set<SearchSection>,
    permissions: SearchPermissionState,
): List<DataRefreshStep> {
    fun enabled(section: SearchSection) = section !in disabledSections
    return buildList {
        if (enabled(SearchSection.APPS)) add(DataRefreshStep.APPS)
        if (enabled(SearchSection.APP_SHORTCUTS)) add(DataRefreshStep.APP_SHORTCUTS)
        if (permissions.hasContactPermission && enabled(SearchSection.CONTACTS)) add(DataRefreshStep.CONTACTS)
        if (permissions.hasFilePermission && enabled(SearchSection.FILES)) add(DataRefreshStep.FILES)
        if (permissions.hasCalendarPermission && enabled(SearchSection.CALENDAR)) add(DataRefreshStep.CALENDAR)
        if (enabled(SearchSection.SETTINGS)) add(DataRefreshStep.DEVICE_SETTINGS)
        if (enabled(SearchSection.NOTES) || enabled(SearchSection.REMINDERS) || enabled(SearchSection.BOOKMARKS)) {
            add(DataRefreshStep.NOTES_AND_REMINDERS)
        }
        add(DataRefreshStep.SEARCH_ENGINES)
        add(DataRefreshStep.QUICK_SEARCH)
    }
}

/**
 * Runs Refresh Data in the ViewModel's scope, so it outlives the Settings screen and keeps going
 * while the app is in the background. If the ViewModel is cleared mid-way, the job is cancelled;
 * each step only drops caches that rebuild on the next search, so a partial run is harmless.
 */
internal class SearchDataRefreshController(
    private val scope: CoroutineScope,
    private val appContext: Context,
    private val staticDataDelegate: SearchStaticDataDelegate,
    private val stepsProvider: () -> List<DataRefreshStep>,
    private val refreshNotes: () -> Unit,
    private val showToastRes: (Int) -> Unit,
) {
    private val _progress = MutableStateFlow<DataRefreshProgress?>(null)
    val progress: StateFlow<DataRefreshProgress?> = _progress.asStateFlow()

    private var job: Job? = null

    fun refreshAll() {
        if (job?.isActive == true) return
        val steps = stepsProvider()
        _progress.value = DataRefreshProgress(steps.firstOrNull(), 0, steps.size)
        job =
            scope.launch {
                val startedAt = SystemClock.elapsedRealtime()
                try {
                    steps.forEachIndexed { index, step ->
                        _progress.value = DataRefreshProgress(step, index, steps.size)
                        runStep(step)
                    }
                    _progress.value = DataRefreshProgress(null, steps.size, steps.size)
                    // Keep the overlay up briefly so a fast refresh doesn't just flash the screen.
                    val elapsed = SystemClock.elapsedRealtime() - startedAt
                    delay((MIN_VISIBLE_MS - elapsed).coerceAtLeast(FINISHED_HOLD_MS))
                    showToastRes(R.string.settings_refresh_data_done)
                } finally {
                    _progress.value = null
                }
            }
    }

    private suspend fun runStep(step: DataRefreshStep) {
        try {
            when (step) {
                DataRefreshStep.APPS -> staticDataDelegate.refreshAppsNow()
                DataRefreshStep.APP_SHORTCUTS -> staticDataDelegate.refreshAppShortcutsNow()
                DataRefreshStep.CONTACTS -> staticDataDelegate.refreshContactsNow()
                DataRefreshStep.FILES -> staticDataDelegate.refreshFilesNow()
                DataRefreshStep.CALENDAR -> staticDataDelegate.refreshCalendarNow()
                DataRefreshStep.DEVICE_SETTINGS -> staticDataDelegate.refreshDeviceSettingsNow()
                DataRefreshStep.NOTES_AND_REMINDERS -> staticDataDelegate.refreshNotesAndRemindersNow(refreshNotes)
                DataRefreshStep.SEARCH_ENGINES -> staticDataDelegate.refreshSearchEnginesNow()
                DataRefreshStep.QUICK_SEARCH -> staticDataDelegate.refreshQuickSearchDataNow(appContext)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // One source failing shouldn't stop the others or leave the dialog open.
            Log.w(TAG, "Refresh of $step failed", e)
        }
    }

    private companion object {
        const val TAG = "DataRefresh"
        const val MIN_VISIBLE_MS = 800L
        const val FINISHED_HOLD_MS = 250L
    }
}
