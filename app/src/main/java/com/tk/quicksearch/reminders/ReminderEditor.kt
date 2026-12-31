package com.tk.quicksearch.reminders

import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.components.AppIconButton
import android.Manifest
import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.data.preferences.ReminderPreferences
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.noted.NotedIntegration
import com.tk.quicksearch.search.noted.NotedRepository
import com.tk.quicksearch.search.noted.notedReminderSetRes
import com.tk.quicksearch.settings.remindersSettings.ReminderFormDialog
import com.tk.quicksearch.settings.remindersSettings.FormDateTimeSuggestion
import com.tk.quicksearch.settings.remindersSettings.ReminderFormSwitchRow
import com.tk.quicksearch.shared.permissions.PermissionHelper
import com.tk.quicksearch.shared.time.ScheduleRepeat
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import java.time.Instant
import java.time.LocalDate
import java.util.Date
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which reminder dialog is open. Shared so any surface (search, Home, settings) can open it. */
sealed interface ReminderEditorRequest {
    data class New(
        val initialTitle: String = "",
        val initialDateTimeMillis: Long? = null,
        val initialAllDay: Boolean = true,
        val autoFocusTitle: Boolean = true,
        /** A repeat rule already read out of the text that became [initialTitle]. */
        val initialRepeat: ScheduleRepeat? = null,
        /** Runs after the reminder is saved (not on dismiss), e.g. to clear the search query. */
        val onCreated: (() -> Unit)? = null,
    ) : ReminderEditorRequest

    data class Edit(val reminder: ReminderInfo) : ReminderEditorRequest
}

object ReminderEditorRequests {
    private val _request = MutableStateFlow<ReminderEditorRequest?>(null)
    val request: StateFlow<ReminderEditorRequest?> = _request.asStateFlow()

    fun openNew(
        initialTitle: String = "",
        initialDateTimeMillis: Long? = null,
        initialAllDay: Boolean = true,
        autoFocusTitle: Boolean = true,
        initialRepeat: ScheduleRepeat? = null,
        onCreated: (() -> Unit)? = null,
    ) {
        _request.value = ReminderEditorRequest.New(
            initialTitle,
            initialDateTimeMillis,
            initialAllDay,
            autoFocusTitle,
            initialRepeat,
            onCreated,
        )
    }

    fun openEdit(reminder: ReminderInfo) {
        _request.value = ReminderEditorRequest.Edit(reminder)
    }

    fun close() {
        _request.value = null
    }
}

/** Shows the New/Edit Reminder dialog whenever [ReminderEditorRequests] asks for it. */
@Composable
fun ReminderEditorHost() {
    val request by ReminderEditorRequests.request.collectAsState()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val context = LocalContext.current
    val repository = remember(context) { ReminderRepository(context) }
    val reminderPreferences = remember(context) { ReminderPreferences(context) }
    val notedRepository = remember(context) { NotedRepository(context) }
    // Registered before the gate so the permission result still arrives while the prompt pauses us.
    val requestPermissionsIfFirst = rememberFirstReminderPermissionFlow()
    // Both the main and overlay activities host this. The overlay can be translucent, leaving the
    // activity below it STARTED, so only the RESUMED one may show the dialog.
    if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return

    when (val current = request) {
        null -> Unit
        is ReminderEditorRequest.New ->
            ReminderFormDialog(
                reminder = null,
                initialTitle = current.initialTitle,
                initialDateTimeMillis = current.initialDateTimeMillis,
                initialAllDay = current.initialAllDay,
                autoFocusTitle = current.autoFocusTitle,
                onDismiss = ReminderEditorRequests::close,
                initialRepeat = current.initialRepeat,
                onSave = { title, dateTimeMillis, allDay, repeat, playRingtone ->
                    ReminderEditorRequests.close()
                    val (date, timeMinutes) = toReminderSchedule(dateTimeMillis, allDay)
                    if (reminderPreferences.isUseNotedEnabled() && NotedIntegration.ensureChecked(context)) {
                        // Noted schedules its own notification. The save outlives this screen (onCreated
                        // may close the overlay), so it uses the application context throughout; if
                        // Noted refuses the task, it is kept here instead.
                        val appContext = context.applicationContext
                        notedRepository.createTaskInBackground(title, dateTimeMillis, isDueTimeSet = !allDay, repeat = repeat, playRingtone = playRingtone) { added ->
                            val message =
                                if (added) {
                                    ReminderRepository.notifyChanged()
                                    reminderSetMessage(
                                        appContext,
                                        ReminderInfo(0L, title, date, timeMinutes, repeat = repeat),
                                        notedReminderSetRes,
                                    )
                                } else {
                                    reminderSetMessage(appContext, ReminderRepository(appContext).createReminder(title, date, timeMinutes, repeat, playRingtone))
                                }
                            AppMessages.show(appContext, message)
                        }
                    } else {
                        val created = repository.createReminder(title, date, timeMinutes, repeat, playRingtone)
                        AppMessages.show(context, reminderSetMessage(context, created))
                        if (playRingtone) requestFullScreenAlertIfNeeded(context, reminderPreferences)
                        requestPermissionsIfFirst()
                    }
                    current.onCreated?.invoke()
                },
                onDelete = null,
            )
        is ReminderEditorRequest.Edit -> {
            // Re-read so the dialog shows the latest values (e.g. after a snooze).
            val reminder = remember(current) {
                repository.getReminderById(current.reminder.reminderId) ?: current.reminder
            }
            ReminderFormDialog(
                reminder = reminder,
                initialTitle = reminder.title,
                initialDateTimeMillis = if (reminder.hasTime) reminder.dueMillis else reminder.dayStartMillis,
                initialAllDay = !reminder.hasTime,
                autoFocusTitle = false,
                onDismiss = ReminderEditorRequests::close,
                initialRepeat = reminder.repeat,
                initialPlayRingtone = reminder.playRingtone,
                onSave = { title, dateTimeMillis, allDay, repeat, playRingtone ->
                    ReminderEditorRequests.close()
                    val (date, timeMinutes) = toReminderSchedule(dateTimeMillis, allDay)
                    repository.updateReminder(reminder.reminderId, title, date, timeMinutes, repeat, playRingtone)
                    if (playRingtone) requestFullScreenAlertIfNeeded(context, reminderPreferences)
                },
                onDelete = {
                    ReminderEditorRequests.close()
                    repository.deleteReminder(reminder.reminderId)
                },
            )
        }
    }
}

@Composable
private fun ReminderFormDialog(
    reminder: ReminderInfo?,
    initialTitle: String,
    initialDateTimeMillis: Long?,
    initialAllDay: Boolean,
    autoFocusTitle: Boolean,
    initialRepeat: ScheduleRepeat?,
    onDismiss: () -> Unit,
    onSave: (title: String, dateTimeMillis: Long, allDay: Boolean, repeat: ScheduleRepeat?, playRingtone: Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    initialPlayRingtone: Boolean = false,
) {
    val accentColor = MaterialTheme.colorScheme.primary
    val titleOutputTransformation = remember(accentColor) {
        ReminderNaturalLanguageOutputTransformation(accentColor)
    }
    // The repeat button shows this. Typing a repeat phrase into the title fills it in; after that
    // the button's own choice stands until a different phrase is typed.
    var repeat by remember { mutableStateOf(initialRepeat) }
    var typedRepeat by remember { mutableStateOf<ScheduleRepeat?>(null) }
    var playRingtone by remember { mutableStateOf(initialPlayRingtone) }
    ReminderFormDialog(
        initialTitle = initialTitle,
        initialDateTimeMillis = initialDateTimeMillis,
        initialAllDay = initialAllDay,
        onDismiss = onDismiss,
        onConfirm = { title, dateTimeMillis, allDay ->
            onSave(ReminderNaturalLanguageParser.parse(title)?.title ?: title, dateTimeMillis, allDay, repeat, playRingtone)
        },
        titleResId = if (reminder == null) R.string.reminder_new_title else R.string.reminder_edit_title,
        confirmResId = R.string.dialog_save,
        extraActions = {
            if (onDelete != null) {
                AppIconButton(onClick = onDelete, tooltip = stringResource(R.string.reminder_delete)) {
                    Icon(
                        imageVector = MaterialSymbols.DeleteOutline,
                        contentDescription = stringResource(R.string.reminder_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        autoFocusTitle = autoFocusTitle,
        nameHintResId = R.string.reminder_name_hint,
        titleKeyboardCapitalization =
            if (reminder == null) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
        titleDateTimeSuggestion = { title ->
            val parsed = ReminderNaturalLanguageParser.parse(title)
            if (parsed?.repeat != typedRepeat) {
                typedRepeat = parsed?.repeat
                parsed?.repeat?.let { repeat = it }
            }
            parsed?.let { schedule ->
                val dateTime = schedule.date.atTime(schedule.time ?: java.time.LocalTime.MIDNIGHT)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                FormDateTimeSuggestion(dateTimeMillis = dateTime, hasTime = schedule.time != null)
            }
        },
        titleOutputTransformation = titleOutputTransformation,
        titleMaxLines = 2,
        belowTime = {
            ReminderRepeatField(repeat = repeat, onRepeatChange = { repeat = it })
            ReminderFormSwitchRow(
                icon = MaterialSymbols.NotificationsActive,
                label = stringResource(R.string.reminder_play_ringtone),
                checked = playRingtone,
                onCheckedChange = { playRingtone = it },
            )
        },
    )
}

/**
 * The first time a ringing reminder is saved without full-screen access (Android 14+), opens that
 * setting so it can take over the screen when due. Without it the reminder still rings as a heads-up.
 */
private fun requestFullScreenAlertIfNeeded(context: Context, preferences: ReminderPreferences) {
    if (!BuildConfig.REMINDER_FULL_SCREEN_ALERT) return
    if (ReminderPermissions.canUseFullScreenIntent(context) || preferences.hasRequestedFullScreenAlert()) return
    preferences.setRequestedFullScreenAlert()
    ReminderPermissions.openFullScreenIntentSettings(context)
}

/** The form reports local-midnight millis plus an optional time; reminders store date + minutes. */
private fun toReminderSchedule(dateTimeMillis: Long, allDay: Boolean) =
    Instant.ofEpochMilli(dateTimeMillis).atZone(ZoneId.systemDefault()).toLocalDateTime().let { dateTime ->
        dateTime.toLocalDate() to if (allDay) null else dateTime.hour * 60 + dateTime.minute
    }

/**
 * After the first reminder is saved, asks for notifications and then opens the "Alarms & reminders"
 * page if exact alarms are off. The reminder is already saved, so denying either is harmless.
 */
@Composable
fun rememberFirstReminderPermissionFlow(): () -> Unit {
    val context = LocalContext.current
    val preferences = remember(context) { ReminderPreferences(context) }
    val openExactAlarmSettingsIfNeeded = {
        if (!ReminderPermissions.canScheduleExactAlarms(context)) {
            ReminderPermissions.openExactAlarmSettings(context)
        }
    }
    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            openExactAlarmSettingsIfNeeded()
        }
    return {
        if (!preferences.hasRequestedReminderPermissions()) {
            preferences.setRequestedReminderPermissions()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !ReminderPermissions.hasPostNotifications(context)
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openExactAlarmSettingsIfNeeded()
            }
        }
    }
}

/** Requests whichever reminder permission is still missing; used by the settings hint. */
@Composable
fun rememberMissingReminderPermissionRequester(onResult: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val preferences = remember(context) { ReminderPreferences(context) }
    var wasDenied by remember { mutableStateOf(false) }
    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // Once Android stops showing the prompt, the only way left is the app's notification settings.
            val wasPreviouslyDenied = wasDenied || preferences.hasRequestedReminderPermissions()
            val shouldShowRationale =
                PermissionHelper.shouldShowRuntimePermissionRationale(
                    context = context,
                    permission = Manifest.permission.POST_NOTIFICATIONS,
                )
            if (!granted && wasPreviouslyDenied && !shouldShowRationale) {
                ReminderPermissions.openNotificationSettings(context)
            }
            wasDenied = !granted
            onResult()
        }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ReminderPermissions.hasPostNotifications(context)
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!ReminderPermissions.canScheduleExactAlarms(context)) {
            ReminderPermissions.openExactAlarmSettings(context)
        }
    }
}

/** "Reminder set for today, 5:30 PM", so the user can check the date and time that was understood. */
internal fun reminderSetMessage(
    context: Context,
    reminder: ReminderInfo,
    messageResId: Int = R.string.home_reminder_set,
): String {
    val today = LocalDate.now()
    val day =
        when (reminder.date) {
            today -> context.getString(R.string.home_reminder_set_today)
            today.plusDays(1) -> context.getString(R.string.home_reminder_set_tomorrow)
            else -> DateFormat.format(DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEMMMd"), Date(reminder.dayStartMillis)).toString()
        }
    val whenText =
        if (reminder.hasTime) "$day, ${DateFormat.getTimeFormat(context).format(Date(reminder.dueMillis))}" else day
    val message = context.getString(messageResId, whenText)
    return reminder.repeat?.let { "$message • ${ReminderRepeat.label(context.resources, it)}" } ?: message
}
