package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.reminders.ReminderNaturalLanguageParser
import com.tk.quicksearch.tools.setAlarm.SetAlarmHandler
import com.tk.quicksearch.tools.setAlarm.StartTimerHandler
import kotlinx.coroutines.delay

/** How long the query must stay unchanged before quick-action pills first appear. */
private const val QUICK_ACTION_SETTLE_DELAY_MS = 600L

internal data class QuickActionInputs(
    val keyboardSwitchText: String?,
    val shouldShowPhoneCallAction: Boolean,
    val detectedAlarmTime: java.time.LocalTime?,
    val detectedTimerSeconds: Int?,
    val detectedReminderSchedule: ReminderNaturalLanguageParser.Schedule?,
) {
    val hasAny: Boolean
        get() =
            keyboardSwitchText != null ||
                shouldShowPhoneCallAction ||
                detectedAlarmTime != null ||
                detectedTimerSeconds != null ||
                detectedReminderSchedule != null

    companion object {
        val None = QuickActionInputs(null, false, null, null, null)
    }
}

/** The quick actions that apply to [query]; a tool alias takes the query over, so it gets no time actions. */
@Composable
internal fun rememberQuickActionInputs(
    query: String,
    isToolAliasMode: Boolean,
    keyboardSwitchText: String?,
    shouldShowPhoneCallAction: Boolean,
): QuickActionInputs {
    val detectedTimerSeconds = remember(query, isToolAliasMode) {
        if (isToolAliasMode) null else StartTimerHandler.detectTimerSeconds(query)
    }
    val parsedSchedule = remember(query, isToolAliasMode) {
        if (isToolAliasMode) null else ReminderNaturalLanguageParser.parse(query)
    }
    // A timer query already offers its own alarm for when the timer ends.
    val detectedAlarmTime = remember(query, isToolAliasMode, parsedSchedule, detectedTimerSeconds) {
        if (isToolAliasMode || detectedTimerSeconds != null) null
        else SetAlarmHandler.detectAlarmTime(query, parsedSchedule)
    }
    val detectedReminderSchedule = parsedSchedule?.takeIf { it.title.isNotBlank() }
    return QuickActionInputs(
        keyboardSwitchText,
        shouldShowPhoneCallAction,
        detectedAlarmTime,
        detectedTimerSeconds,
        detectedReminderSchedule,
    )
}

/**
 * Holds quick-action pills back until the user pauses typing, so they don't pop in on every
 * keystroke. Once the row is showing it follows the query immediately, and it hides as soon as
 * nothing applies. [showImmediately] skips the wait (e.g. the user switched keyboards themselves).
 */
@Composable
internal fun rememberSettledQuickActions(
    query: String,
    raw: QuickActionInputs,
    showImmediately: Boolean,
): QuickActionInputs {
    var settled by remember { mutableStateOf(showImmediately && raw.hasAny) }
    val hasAny = raw.hasAny
    LaunchedEffect(query, hasAny, showImmediately) {
        when {
            !hasAny -> settled = false
            showImmediately || settled -> settled = true
            else -> {
                delay(QUICK_ACTION_SETTLE_DELAY_MS)
                settled = true
            }
        }
    }
    return if (settled || (showImmediately && hasAny)) raw else QuickActionInputs.None
}

/**
 * True while [visible], and for [holdMillis] after that, so the card around the bottom search bar
 * stays until what it holds (the pills) or docks onto (the number pad) has animated away.
 */
@Composable
internal fun rememberBarCardHeld(
    visible: Boolean,
    holdMillis: Int = AppMotion.DurationShort,
): Boolean {
    var held by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (!visible) delay(holdMillis.toLong())
        held = visible
    }
    return visible || held
}
