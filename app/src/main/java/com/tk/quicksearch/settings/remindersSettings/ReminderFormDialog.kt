package com.tk.quicksearch.settings.remindersSettings

import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import com.tk.quicksearch.R
import com.tk.quicksearch.search.calendar.ResourceRelativeTimeStrings
import com.tk.quicksearch.shared.time.RelativeTime
import com.tk.quicksearch.shared.time.RelativeTimeFormatter
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.components.AppDatePickerDialog
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.text.SimpleDateFormat
import com.tk.quicksearch.shared.ui.components.PickerFieldButton
import com.tk.quicksearch.shared.ui.components.AppTextButton

internal data class FormDateTimeSuggestion(
    val dateTimeMillis: Long,
    val hasTime: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderFormDialog(
    initialTitle: String,
    initialDateTimeMillis: Long?,
    initialAllDay: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (title: String, dateTimeMillis: Long, allDay: Boolean) -> Unit,
    titleResId: Int,
    confirmResId: Int,
    extraActions: @Composable () -> Unit,
    noticeAboveNameResId: Int? = null,
    autoFocusTitle: Boolean = true,
    nameHintResId: Int = R.string.calendar_create_event_name_hint,
    titleKeyboardCapitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    titleDateTimeSuggestion: ((String) -> FormDateTimeSuggestion?)? = null,
    titleOutputTransformation: OutputTransformation? = null,
    titleMaxLines: Int = 1,
    showTitleInput: Boolean = true,
    requireExplicitDateOrTime: Boolean = false,
    /** Extra fields shown below the time button, e.g. a reminder's repeat rule. */
    belowTime: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val titleState = rememberTextFieldState(initialTitle)
    val reminderTitle = titleState.text.toString()
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var dateOrTimeChosen by remember { mutableStateOf(initialDateTimeMillis != null) }

    val initialUtcMillis = remember(initialDateTimeMillis) {
        initialDateTimeMillis?.let { localMidnightToUtcMidnight(it) }
            ?: System.currentTimeMillis()
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
    val selectedDateMillis = datePickerState.selectedDateMillis

    val initialHour = remember(initialDateTimeMillis, initialAllDay) {
        if (!initialAllDay && initialDateTimeMillis != null) {
            val cal = Calendar.getInstance().apply { timeInMillis = initialDateTimeMillis }
            cal.get(Calendar.HOUR_OF_DAY)
        } else 9
    }
    val initialMinute = remember(initialDateTimeMillis, initialAllDay) {
        if (!initialAllDay && initialDateTimeMillis != null) {
            val cal = Calendar.getInstance().apply { timeInMillis = initialDateTimeMillis }
            cal.get(Calendar.MINUTE)
        } else 0
    }
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    // hasTime drives allDay: if user added a time, allDay = false
    var hasTime by remember { mutableStateOf(!initialAllDay) }

    // Ticks on each clock minute so "in 5 minutes" stays true while the dialog is open.
    val nowMillis by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000L - value % 60_000L)
            value = System.currentTimeMillis()
        }
    }
    val scheduledMillis = selectedDateMillis?.let { utcDateMillis ->
        utcMidnightToLocalMidnight(utcDateMillis) +
            if (hasTime) timePickerState.hour * 3_600_000L + timePickerState.minute * 60_000L else 0L
    }

    val canSave = (!showTitleInput || reminderTitle.isNotBlank()) && selectedDateMillis != null &&
        (!requireExplicitDateOrTime || dateOrTimeChosen)

    val titleFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(autoFocusTitle) {
        if (autoFocusTitle && showTitleInput) {
            titleFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    // A date or time typed into the title fills in the pickers; the initial title doesn't.
    LaunchedEffect(titleState, titleDateTimeSuggestion) {
        val suggest = titleDateTimeSuggestion ?: return@LaunchedEffect
        snapshotFlow { titleState.text.toString() }.drop(1).collect { value ->
            suggest(value)?.let { suggestion ->
                val dateTime = Instant.ofEpochMilli(suggestion.dateTimeMillis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()
                datePickerState.selectedDateMillis = localMidnightToUtcMidnight(
                    dateTime.toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                )
                if (suggestion.hasTime) {
                    timePickerState.hour = dateTime.hour
                    timePickerState.minute = dateTime.minute
                    hasTime = true
                }
            }
        }
    }

    when {
        showDatePicker -> {
            AppDatePickerDialog(
                state = datePickerState,
                onDismiss = { showDatePicker = false },
                onConfirm = { dateOrTimeChosen = true; showDatePicker = false },
            )
        }

        showTimePicker -> {
            AppAlertDialog(
                onDismissRequest = { showTimePicker = false },
                confirmButton = {
                    AppTextButton(onClick = {
                        hasTime = true
                        dateOrTimeChosen = true
                        showTimePicker = false
                    }) {
                        Text(stringResource(R.string.dialog_save))
                    }
                },
                dismissButton = {
                    AppTextButton(onClick = { showTimePicker = false }) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                },
                text = {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                        TimePicker(state = timePickerState)
                    }
                },
            )
        }

        else -> {
            AppAlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(titleResId),
                            modifier = Modifier.weight(1f),
                        )
                        extraActions()
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium)) {
                        noticeAboveNameResId?.let { resId ->
                            Text(
                                text = stringResource(resId),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (showTitleInput) AppOutlinedTextField(
                            state = titleState,
                            label = stringResource(nameHintResId),
                            lineLimits =
                                if (titleMaxLines == 1) {
                                    TextFieldLineLimits.SingleLine
                                } else {
                                    TextFieldLineLimits.MultiLine(maxHeightInLines = titleMaxLines)
                                },
                            keyboardOptions = KeyboardOptions(capitalization = titleKeyboardCapitalization),
                            outputTransformation = titleOutputTransformation,
                            modifier = Modifier.fillMaxWidth().focusRequester(titleFocusRequester),
                            shape = AppShapes.extraSmall,
                        )

                        scheduledMillis?.let { millis ->
                            ScheduledRelativeHint(
                                scheduledMillis = millis,
                                hasTime = hasTime,
                                nowMillis = nowMillis,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                        ) {
                            PickerFieldButton(
                                icon = MaterialSymbols.CalendarMonth,
                                value =
                                    if (selectedDateMillis != null) {
                                        formatPickedDate(context.resources, selectedDateMillis)
                                    } else {
                                        stringResource(R.string.calendar_create_event_select_date)
                                    },
                                onClick = { showDatePicker = true },
                                modifier = Modifier.weight(1.15f),
                                contentPadding = pickerFieldPadding,
                            )
                            PickerFieldButton(
                                icon = MaterialSymbols.Schedule,
                                value =
                                    if (hasTime) {
                                        formatPickedTime(timePickerState.hour, timePickerState.minute)
                                    } else {
                                        stringResource(R.string.common_time)
                                    },
                                onClick = { showTimePicker = true },
                                modifier = Modifier.weight(1f),
                                contentPadding = pickerFieldPadding,
                            )
                        }

                        Column {
                            ReminderFormSwitchRow(
                                icon = MaterialSymbols.Sunny,
                                label = stringResource(R.string.reminder_all_day),
                                checked = !hasTime,
                                onCheckedChange = { allDay ->
                                    hasTime = !allDay
                                    dateOrTimeChosen = true
                                },
                            )
                            belowTime()
                        }
                    }
                },
                confirmButton = {
                    AppButton(
                        onClick = {
                            val dateTimeMillis = scheduledMillis ?: return@AppButton
                            onConfirm(reminderTitle.trim(), dateTimeMillis, !hasTime)
                        },
                        enabled = canSave,
                    ) {
                        Text(stringResource(confirmResId))
                    }
                },
                dismissButton = {
                    AppTextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                },
            )
        }
    }
}

private val pickerFieldPadding =
    PaddingValues(horizontal = DesignTokens.SpacingLarge, vertical = DesignTokens.SpacingSmall)

/** "In 5 minutes" or "In 3 days" under the title. Today and Tomorrow are left to the date button. */
@Composable
private fun ScheduledRelativeHint(scheduledMillis: Long, hasTime: Boolean, nowMillis: Long) {
    val resources = LocalContext.current.resources
    val relative = RelativeTimeFormatter.relativeTime(
        date = Instant.ofEpochMilli(scheduledMillis),
        hasTime = hasTime,
        now = Instant.ofEpochMilli(nowMillis),
    )
    if (relative !is RelativeTime.Span && relative != RelativeTime.Now) return
    val isPast = relative is RelativeTime.Span && !relative.isFuture
    val color = if (isPast) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val locale = resources.configuration.locales[0]
    val label = RelativeTimeFormatter.format(relative, ResourceRelativeTimeStrings(resources))
        .replaceFirstChar { it.titlecase(locale) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
    ) {
        Icon(
            imageVector = MaterialSymbols.Schedule,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(DesignTokens.ButtonIconSizeExtraSmall),
        )
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** Today, Tomorrow, or a short date ("Thu, Dec 17"), with the year only when it isn't this one. */
private fun formatPickedDate(resources: Resources, utcMillis: Long): String {
    val date = Instant.ofEpochMilli(utcMillis).atZone(ZoneId.of("UTC")).toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> resources.getString(R.string.calendar_relative_today)
        today.plusDays(1) -> resources.getString(R.string.calendar_relative_tomorrow)
        else -> {
            val locale = resources.configuration.locales[0]
            val skeleton = if (date.year == today.year) "EEEMMMd" else "EEEMMMdyyyy"
            val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
            SimpleDateFormat(pattern, locale).format(Date(utcMidnightToLocalMidnight(utcMillis)))
        }
    }
}

@Composable
private fun formatPickedTime(hour: Int, minute: Int): String {
    val context = LocalContext.current
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
    }
    return DateFormat.getTimeFormat(context).format(cal.time)
}

private fun utcMidnightToLocalMidnight(utcMillis: Long): Long {
    val localDate = Instant.ofEpochMilli(utcMillis)
        .atZone(ZoneId.of("UTC"))
        .toLocalDate()
    return localDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

private fun localMidnightToUtcMidnight(localMillis: Long): Long {
    val localDate = Instant.ofEpochMilli(localMillis)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
    return localDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
}
