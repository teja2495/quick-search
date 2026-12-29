package com.tk.quicksearch.settings.routinesSettings

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.routines.RoutineTime
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.components.AppDatePickerDialog
import com.tk.quicksearch.shared.ui.components.AppFilterChip
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.PickerFieldButton
import com.tk.quicksearch.shared.ui.components.rememberAppDatePickerState
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

private val DefaultTime = RoutineTime(LocalTime.of(9, 0), LocalTime.of(17, 0))

/** Picks the start time, then the end time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoutineTimeDialog(
    time: RoutineTime?,
    onDismiss: () -> Unit,
    onSave: (RoutineTime) -> Unit,
) {
    val context = LocalContext.current
    val initial = time ?: DefaultTime
    var start by rememberSaveable { mutableStateOf<LocalTime?>(null) }
    val pickingEnd = start != null
    key(pickingEnd) {
        val shown = if (pickingEnd) initial.end else initial.start
        val state =
            rememberTimePickerState(
                initialHour = shown.hour,
                initialMinute = shown.minute,
                is24Hour = DateFormat.is24HourFormat(context),
            )
        AppAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(if (pickingEnd) R.string.routines_end_time else R.string.routines_start_time)) },
            text = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                ) { TimePicker(state = state) }
            },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        val picked = LocalTime.of(state.hour, state.minute)
                        start?.let { onSave(RoutineTime(it, picked)) } ?: run { start = picked }
                    },
                ) { Text(stringResource(if (pickingEnd) R.string.dialog_save else R.string.setup_action_next)) }
            },
            dismissButton = {
                AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }
}

/** Picks either days of the week or one date. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RoutineDayDialog(
    days: Set<DayOfWeek>,
    date: LocalDate?,
    onDismiss: () -> Unit,
    onSave: (Set<DayOfWeek>, LocalDate?) -> Unit,
) {
    var useDate by rememberSaveable { mutableStateOf(date != null) }
    var pickedDays by rememberSaveable { mutableStateOf(days.toList()) }
    var pickedDate by rememberSaveable { mutableStateOf(date) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    if (showDatePicker) {
        // The picker works in UTC midnights.
        val state = rememberAppDatePickerState(TimeUnit.DAYS.toMillis((pickedDate ?: LocalDate.now()).toEpochDay()))
        AppDatePickerDialog(
            state = state,
            onDismiss = { showDatePicker = false },
            onConfirm = {
                pickedDate = state.selectedDateMillis?.let { LocalDate.ofEpochDay(TimeUnit.MILLISECONDS.toDays(it)) }
                showDatePicker = false
            },
        )
        return
    }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.widget_countdown_date)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                ConnectedChoiceGroup(
                    options =
                        listOf(
                            ChoiceOption(false, stringResource(R.string.routines_days_of_week)),
                            ChoiceOption(true, stringResource(R.string.routines_specific_date)),
                        ),
                    selected = useDate,
                    onSelect = { useDate = it },
                )
                if (useDate) {
                    PickerFieldButton(
                        icon = MaterialSymbols.CalendarMonth,
                        value =
                            routineDayLabel(emptySet(), pickedDate)
                                ?: stringResource(R.string.calendar_create_event_select_date),
                        onClick = { showDatePicker = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
                        rememberWeekdayNames().forEach { (day, name) ->
                            AppFilterChip(
                                selected = day in pickedDays,
                                onClick = { pickedDays = if (day in pickedDays) pickedDays - day else pickedDays + day },
                                label = name,
                                showSelectedCheck = true,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AppTextButton(
                onClick = { if (useDate) onSave(emptySet(), pickedDate) else onSave(pickedDays.toSet(), null) },
                enabled = if (useDate) pickedDate != null else pickedDays.isNotEmpty(),
            ) { Text(stringResource(R.string.dialog_save)) }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
        },
    )
}
