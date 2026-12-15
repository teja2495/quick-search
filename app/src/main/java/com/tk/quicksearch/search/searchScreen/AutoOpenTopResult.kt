package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.core.AutoOpenQueryTracker
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SectionRenderParams
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.shared.util.isLikelyWebUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How long typing must pause before it counts as finished. */
private const val AUTO_OPEN_TYPING_PAUSE_MS = 1_000L

/** Shows the final spoken text before its result opens over it. */
private const val AUTO_OPEN_VOICE_PAUSE_MS = 500L

/** The system voice screen can still be closing when its text arrives. */
private const val AUTO_OPEN_VOICE_FOCUS_TIMEOUT_MS = 2_000L

/** Opens the top result once the user finishes typing or speaking and every local search is done. */
@Composable
internal fun AutoOpenTopResult(
    state: SearchUiState,
    queryTracker: AutoOpenQueryTracker,
    openTopResult: () -> Unit,
) {
    val enabled = state.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT.setting)
    val voiceOnly = state.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT_VOICE_ONLY.setting)
    val appsOnly = state.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT_APPS_ONLY.setting)
    // Changing the setting from its search result must not act on the query already entered.
    LaunchedEffect(enabled, voiceOnly, appsOnly) { queryTracker.consume() }
    if (!enabled) return

    val currentState by rememberUpdatedState(state)
    val currentOpenTopResult by rememberUpdatedState(openTopResult)
    val windowInfo = LocalWindowInfo.current
    val pendingQuery = queryTracker.pendingQuery?.takeIf { it.isSpoken || !voiceOnly }
    LaunchedEffect(pendingQuery) {
        if (pendingQuery == null) return@LaunchedEffect
        if (pendingQuery.isSpoken) {
            // Text arrives while the user is still speaking; newer text restarts this effect.
            VoiceRecognitionSession.isListening.first { !it }
            delay(AUTO_OPEN_VOICE_PAUSE_MS)
            withTimeoutOrNull(AUTO_OPEN_VOICE_FOCUS_TIMEOUT_MS) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
            }
        } else {
            delay(AUTO_OPEN_TYPING_PAUSE_MS)
        }
        snapshotFlow { currentState }.first {
            !it.isAppSearchInProgress &&
                !it.isSecondarySearchInProgress &&
                it.secondarySearchSectionsInProgress.isEmpty()
        }
        // Without window focus a menu, dialog, or another app is in front.
        if (currentState.query == pendingQuery.text && windowInfo.isWindowFocused) currentOpenTopResult()
        queryTracker.consume()
    }
}

/**
 * Opens the result shown first, as Enter would (only an app when App Results Only is on), but never falls back to a web search and never
 * flips a setting. Returns false when there was nothing to open.
 */
internal fun openTopLocalResult(
    state: SearchUiState,
    renderingState: SectionRenderingState,
    topMatch: TopMatchItem?,
    firstSubmittableGridApp: AppInfo?,
    onAppClick: (AppInfo) -> Unit,
    params: SectionRenderParams,
    appShortcutsParams: AppShortcutsSectionParams,
    settingsParams: SettingsSectionParams,
    calendarParams: CalendarSectionParams,
    notesParams: NotesSectionParams,
): Boolean {
    val appsOnly = state.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT_APPS_ONLY.setting)
    if (topMatch != null) {
        if (appsOnly && topMatch !is TopMatchItem.App && topMatch !is TopMatchItem.AppGrid) return false
        if (topMatch is TopMatchItem.Other) return false
        if (topMatch is TopMatchItem.AppSetting && topMatch.setting.isToggleAction) return false
        return openTopMatch(topMatch, params) != null
    }
    if (firstSubmittableGridApp != null) {
        onAppClick(firstSubmittableGridApp)
        return true
    }
    if (appsOnly) return false
    // Enter opens an address in the browser ahead of these results.
    if (isLikelyWebUrl(state.query.trim())) return false
    return openFirstSectionResult(
        renderingState = renderingState,
        appShortcutsParams = appShortcutsParams,
        contactsParams = params.contactsParams,
        filesParams = params.filesParams,
        settingsParams = settingsParams,
        calendarParams = calendarParams,
        notesParams = notesParams,
        allowSettingToggles = false,
    ) != null
}
