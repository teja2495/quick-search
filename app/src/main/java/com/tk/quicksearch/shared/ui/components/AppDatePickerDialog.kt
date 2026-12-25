package com.tk.quicksearch.shared.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.LocaleManagerCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.util.withWeekStartOf
import java.util.Locale

/**
 * State for [AppDatePickerDialog], in the app's language but with weeks starting on the phone's first
 * day. Use it instead of Material's `rememberDatePickerState`, which takes that day from the language.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberAppDatePickerState(initialSelectedDateMillis: Long?): DatePickerState {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val locale =
        remember(context, configuration) {
            val displayLocale = configuration.locales[0] ?: Locale.getDefault()
            // The phone's own locales, not the language picked for this app.
            LocaleManagerCompat.getSystemLocales(context)[0]?.let(displayLocale::withWeekStartOf) ?: displayLocale
        }
    return rememberSaveable(saver = datePickerStateSaver(locale)) {
        DatePickerState(locale = locale, initialSelectedDateMillis = initialSelectedDateMillis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private fun datePickerStateSaver(locale: Locale) =
    listSaver<DatePickerState, Any?>(
        save = { listOf(it.selectedDateMillis, it.displayedMonthMillis, it.displayMode == DisplayMode.Input) },
        restore = { saved ->
            DatePickerState(
                locale = locale,
                initialSelectedDateMillis = saved[0] as Long?,
                initialDisplayedMonthMillis = saved[1] as Long?,
                initialDisplayMode = if (saved[2] == true) DisplayMode.Input else DisplayMode.Picker,
            )
        },
    )

/**
 * Material 3 modal date picker with the app's text buttons: Cancel dismisses, [confirmLabel]
 * (Save by default) calls [onConfirm]. The caller reads the picked date from [state].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDatePickerDialog(
    state: DatePickerState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmLabel: String = stringResource(R.string.dialog_save),
) {
    ReportOpenPopupEffect()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            AppTextButton(onClick = onConfirm) { Text(confirmLabel) }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}
