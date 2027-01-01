package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.searchScreen.components.CreateReminderPill
import com.tk.quicksearch.search.searchScreen.components.KeyboardSwitchPill
import com.tk.quicksearch.search.searchScreen.components.NewContactPill
import com.tk.quicksearch.search.searchScreen.components.PhoneCallPill
import com.tk.quicksearch.search.searchScreen.components.QuickActionPillRow
import com.tk.quicksearch.search.searchScreen.components.SetAlarmPill
import com.tk.quicksearch.search.searchScreen.components.StartTimerPill
import com.tk.quicksearch.search.searchScreen.components.TickTickTaskPill
import com.tk.quicksearch.search.searchScreen.components.WhatsAppChatPill
import com.tk.quicksearch.search.contacts.actions.WhatsAppActions
import com.tk.quicksearch.search.contacts.dialogs.isPackageInstalled
import com.tk.quicksearch.search.utils.PhoneNumberUtils
import com.tk.quicksearch.searchEngines.AmazonRegionDetector
import com.tk.quicksearch.shared.util.PackageConstants
import android.app.Application
import com.tk.quicksearch.search.searchScreen.components.LocalQuickActionLabelSizing
import com.tk.quicksearch.search.searchScreen.components.QuickActionLabelSizing
import androidx.compose.runtime.CompositionLocalProvider
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.tools.tickTick.TickTickTaskHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.ui.components.AppMessages
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.setAlarm.SetAlarmHandler
import com.tk.quicksearch.tools.setAlarm.StartTimerHandler
import com.tk.quicksearch.reminders.ReminderEditorRequests
import com.tk.quicksearch.reminders.ReminderNaturalLanguageParser
import java.util.Locale

@Composable
internal fun SearchQuickActionPills(
    query: String,
    keyboardSwitchText: String?,
    shouldShowPhoneCallAction: Boolean,
    detectedAlarmTime: java.time.LocalTime?,
    detectedTimerSeconds: Int?,
    detectedReminderSchedule: ReminderNaturalLanguageParser.Schedule?,
    onKeyboardSwitchToggle: () -> Unit,
    /** Clears the query once an alarm, timer, or reminder has actually been set. */
    onQuickActionCompleted: () -> Unit,
    topPadding: Dp = DesignTokens.SpacingMedium,
    bottomPadding: Dp = DesignTokens.SpacingMedium,
    /** Pulls the row up into padding the content above already provides, tightening the gap. */
    topOverlap: Dp = 0.dp,
    /**
     * The row leaves as part of a larger move (the number pad replacing the keyboard), so it
     * collapses on the same curve and duration as that move instead of snapping shut at the end.
     */
    exitWithLayoutMove: Boolean = false,
    /** Animates the row in even when it is already visible the first time it is composed. */
    animateFirstAppearance: Boolean = false,
) {
    val context = LocalContext.current
    // Apps can be installed or removed while Quick Search is in the background.
    val resumeRefreshKey = rememberResumeRefreshKey()
    // Looked up as the number is typed, so the pill is ready when the row settles.
    val whatsAppLookup by
            produceState<WhatsAppLookup?>(initialValue = null, query, resumeRefreshKey) {
                value =
                        if (query.isPhoneNumberQuery()) {
                            WhatsAppLookup(query, withContext(Dispatchers.IO) { findWhatsAppNumber(context, query) })
                        } else {
                            null
                        }
            }
    val visible =
            keyboardSwitchText != null ||
                    shouldShowPhoneCallAction ||
                    detectedAlarmTime != null ||
                    detectedTimerSeconds != null ||
                    detectedReminderSchedule != null
    // While the row animates out, keep drawing the pills it last showed instead of an empty padded row.
    val current =
            QuickActionPillContent(
                    keyboardSwitchText,
                    shouldShowPhoneCallAction,
                    whatsAppLookup?.takeIf { shouldShowPhoneCallAction && it.query == query }?.number,
                    detectedAlarmTime,
                    detectedTimerSeconds,
                    detectedReminderSchedule,
            )
    val visibleState = remember { MutableTransitionState(visible && !animateFirstAppearance) }
    visibleState.targetState = visible
    val lastShown = remember { LastShownPills(current) }
    if (visible) lastShown.content = current
    val shown = lastShown.content
    val keyboardSwitchText = shown.keyboardSwitchText
    val shouldShowPhoneCallAction = shown.shouldShowPhoneCallAction
    val whatsAppNumber = shown.whatsAppNumber
    val detectedAlarmTime = shown.detectedAlarmTime
    val detectedTimerSeconds = shown.detectedTimerSeconds
    val detectedReminderSchedule = shown.detectedReminderSchedule
    val isTickTickInstalled by
            produceState(initialValue = false, resumeRefreshKey) {
                value = withContext(Dispatchers.IO) { TickTickTaskHandler.isInstalled(context) }
            }
    // Shown beside every Create Reminder pill: a time, a duration, or a full reminder schedule.
    val showTickTickAction =
            isTickTickInstalled &&
                    (detectedAlarmTime != null ||
                            detectedTimerSeconds != null ||
                            detectedReminderSchedule != null)
    val buttonCount =
            listOf(
                    keyboardSwitchText != null,
                    shouldShowPhoneCallAction, // Call
                    shouldShowPhoneCallAction, // New Contact
                    whatsAppNumber != null,
                    detectedAlarmTime != null,
                    detectedAlarmTime != null && detectedReminderSchedule == null,
                    detectedTimerSeconds != null,
                    detectedTimerSeconds != null,
                    detectedTimerSeconds != null,
                    detectedReminderSchedule != null,
                    showTickTickAction,
            ).count { it }
    // Three or more buttons drop their icons so the labels keep a readable size on one row.
    val showIcons = buttonCount < 3
    // Four or more buttons also shorten Set Alarm and Start Timer and reduce TickTick and New
    // Contact to their icons.
    val compactLabels = buttonCount >= 4
    // A new set of buttons starts its shared label size over at full size.
    val labelSizing = remember(shown, showTickTickAction) { QuickActionLabelSizing() }
    val tickTickPill: @Composable () -> Unit = {
        TickTickTaskPill(
                showIcon = showIcons,
                iconOnly = compactLabels,
                onClick = {
                    // TickTick parses the date and time out of the raw text itself.
                    if (TickTickTaskHandler.launchAddTask(context, query.trim())) {
                        onQuickActionCompleted()
                    } else {
                        AppMessages.show(
                                context,
                                context.getString(
                                        R.string.settings_messaging_app_not_installed,
                                        context.getString(R.string.ticktick_app_name),
                                ),
                        )
                    }
                },
        )
    }
            // The row's height (padding included) animates with the fade so the space it leaves
            // closes in step with the pills rather than snapping shut after them.
            AnimatedVisibility(
                    visibleState = visibleState,
                    // Outside the visibility clip so the overlap is not cut off while it animates.
                    modifier =
                            Modifier.layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val overlap = topOverlap.roundToPx().coerceIn(0, placeable.height)
                                layout(placeable.width, placeable.height - overlap) {
                                    placeable.place(0, -overlap)
                                }
                            },
                    enter =
                            fadeIn(animationSpec = tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)) +
                                    expandVertically(
                                            expandFrom = Alignment.Top,
                                            animationSpec = tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing),
                                    ),
                    exit =
                            if (exitWithLayoutMove) {
                                fadeOut(animationSpec = tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedEasing)) +
                                    shrinkVertically(
                                            shrinkTowards = Alignment.Top,
                                            animationSpec = tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedEasing),
                                    )
                            } else {
                                fadeOut(animationSpec = tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) +
                                    shrinkVertically(
                                            shrinkTowards = Alignment.Top,
                                            animationSpec = tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedAccelerateEasing),
                                    )
                            },
            ) {
                CompositionLocalProvider(LocalQuickActionLabelSizing provides labelSizing) {
                QuickActionPillRow(
                        spacing = DesignTokens.SpacingSmall,
                        modifier =
                                Modifier.fillMaxWidth()
                                        .padding(
                                                start = DesignTokens.ContentHorizontalPadding,
                                                end = DesignTokens.ContentHorizontalPadding,
                                                top = topPadding,
                                                bottom = bottomPadding,
                                        ),
                ) {
                    if (keyboardSwitchText != null) {
                        KeyboardSwitchPill(
                                showIcon = showIcons,
text = keyboardSwitchText,
                                onClick = onKeyboardSwitchToggle,
                        )
                    }
                    if (shouldShowPhoneCallAction) {
                        PhoneCallPill(
                                showIcon = showIcons,
onClick = {
                                    context.startActivity(
                                            Intent(Intent.ACTION_DIAL).apply {
                                                data = Uri.parse("tel:${Uri.encode(query)}")
                                            },
                                    )
                                },
                        )
                    }
                    if (shouldShowPhoneCallAction) {
                        NewContactPill(
                                showIcon = showIcons,
                                iconOnly = compactLabels,
                                onClick = { openNewContact(context, query) },
                        )
                    }
                    if (whatsAppNumber != null) {
                        WhatsAppChatPill(
                                showIcon = showIcons,
                                onClick = {
                                    WhatsAppActions.openWhatsAppChat(
                                            context.applicationContext as Application,
                                            whatsAppNumber,
                                            onShowToast = { AppMessages.show(context, context.getString(it)) },
                                    )
                                },
                        )
                    }
                    if (detectedAlarmTime != null) {
                        SetAlarmPill(
                                showIcon = showIcons,
                                useShortLabel = compactLabels,
onClick = {
                                    if (SetAlarmHandler.launchSetAlarm(context, detectedAlarmTime)) {
                                        onQuickActionCompleted()
                                    } else {
                                        AppMessages.show(context, context.getString(R.string.set_alarm_no_clock_app))
                                    }
                                },
                        )
                    }
                    // A titled schedule gets its own reminder pill below; a bare time gets an untitled one.
                    if (detectedAlarmTime != null && detectedReminderSchedule == null) {
                        CreateReminderPill(
                                showIcon = showIcons,
useShortLabel = true,
                                onClick = {
                                    val now = java.time.LocalDateTime.now()
                                    val today = now.toLocalDate().atTime(detectedAlarmTime)
                                    val next = if (today.isAfter(now)) today else today.plusDays(1)
                                    ReminderEditorRequests.openNew(
                                            initialDateTimeMillis =
                                                    next.atZone(java.time.ZoneId.systemDefault())
                                                            .toInstant()
                                                            .toEpochMilli(),
                                            initialAllDay = false,
                                            // A bare time has no reminder title; start in the title field.
                                            autoFocusTitle = true,
                                            onCreated = onQuickActionCompleted,
                                    )
                                },
                        )
                    }
                    if (detectedTimerSeconds != null) {
                        StartTimerPill(
                                showIcon = showIcons,
                                useShortLabel = compactLabels,
onClick = {
                                    val started =
                                            StartTimerHandler.launchStartTimer(
                                                    context,
                                                    detectedTimerSeconds,
                                            )
                                    AppMessages.show(context, context.getString(
                                                            if (started) {
                                                                R.string.start_timer_started
                                                            } else {
                                                                R.string.set_alarm_no_clock_app
                                                            }
                                                    ))
                                    if (started) onQuickActionCompleted()
                                },
                        )
                        SetAlarmPill(
                                showIcon = showIcons,
                                useShortLabel = compactLabels,
onClick = {
                                    val alarmTime =
                                            StartTimerHandler.alarmTimeFor(detectedTimerSeconds)
                                    if (SetAlarmHandler.launchSetAlarm(context, alarmTime)) {
                                        onQuickActionCompleted()
                                    } else {
                                        AppMessages.show(context, context.getString(R.string.set_alarm_no_clock_app))
                                    }
                                },
                        )
                        CreateReminderPill(
                                showIcon = showIcons,
useShortLabel = true,
                                onClick = {
                                    ReminderEditorRequests.openNew(
                                            initialDateTimeMillis =
                                                    System.currentTimeMillis() +
                                                            detectedTimerSeconds * 1000L,
                                            initialAllDay = false,
                                            // Duration-only queries have no reminder title, so open directly
                                            // into the title field for immediate typing.
                                            autoFocusTitle = true,
                                            onCreated = onQuickActionCompleted,
                                    )
                                },
                        )
                    }
                    if (detectedReminderSchedule != null) {
                        CreateReminderPill(
                                showIcon = showIcons,
                                useShortLabel = buttonCount >= 3,
onClick = {
                                    val schedule = detectedReminderSchedule
                                    val dateTime = schedule.date.atTime(
                                            schedule.time ?: java.time.LocalTime.MIDNIGHT,
                                    )
                                    ReminderEditorRequests.openNew(
                                            initialTitle = schedule.title.replaceFirstChar { first ->
                                                if (first.isLowerCase()) {
                                                    first.titlecase(Locale.getDefault())
                                                } else {
                                                    first.toString()
                                                }
                                            },
                                            initialDateTimeMillis = dateTime
                                                    .atZone(java.time.ZoneId.systemDefault())
                                                    .toInstant()
                                                    .toEpochMilli(),
                                            initialAllDay = schedule.time == null,
                                            autoFocusTitle = false,
                                            initialRepeat = schedule.repeat,
                                            onCreated = onQuickActionCompleted,
                                    )
                                },
                        )
                    }
                    if (showTickTickAction) tickTickPill()
                }
                }
            }

}

private data class QuickActionPillContent(
    val keyboardSwitchText: String?,
    val shouldShowPhoneCallAction: Boolean,
    /** Set only when WhatsApp can open a chat with the typed number. */
    val whatsAppNumber: String?,
    val detectedAlarmTime: java.time.LocalTime?,
    val detectedTimerSeconds: Int?,
    val detectedReminderSchedule: ReminderNaturalLanguageParser.Schedule?,
)

/** Opens the contacts app's new contact form with [phoneNumber] filled in. */
private fun openNewContact(context: Context, phoneNumber: String) {
    val intent =
            Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                    .putExtra(ContactsContract.Intents.Insert.PHONE, phoneNumber)
    runCatching { context.startActivity(intent) }.onFailure {
        AppMessages.show(
                context,
                context.getString(
                        R.string.common_error_unable_to_open,
                        context.getString(R.string.contacts_action_button_contacts),
                ),
        )
    }
}

/** The WhatsApp [number] found for [query], kept together so a stale result is never shown. */
private data class WhatsAppLookup(val query: String, val number: String?)

/** [query] with its country code, or null if it is incomplete or WhatsApp isn't installed. Call off the main thread. */
private fun findWhatsAppNumber(context: Context, query: String): String? =
    if (context.isPackageInstalled(PackageConstants.WHATSAPP_PACKAGE)) {
        PhoneNumberUtils.toInternationalNumber(query, AmazonRegionDetector.detectCountryIso(context))
    } else {
        null
    }

private class LastShownPills(var content: QuickActionPillContent)
