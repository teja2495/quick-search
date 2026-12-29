package com.tk.quicksearch.settings.routinesSettings

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.LocaleManagerCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.routines.Routine
import com.tk.quicksearch.routines.RoutinePlace
import com.tk.quicksearch.routines.RoutineRepository
import com.tk.quicksearch.routines.RoutineTime
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.shared.permissions.hasPreciseLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Date

/** The user's routines; each opens in [RoutineEditorActivity]. */
@Composable
internal fun RoutinesSettingsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repository = remember(context) { RoutineRepository(context) }
    val change by RoutineRepository.changes.collectAsState()
    var loaded by remember { mutableStateOf<List<Routine>?>(null) }
    LaunchedEffect(change) { loaded = withContext(Dispatchers.IO) { repository.all() } }
    val routines = loaded ?: return

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge)) {
        if (routines.isEmpty()) {
            Text(
                text = stringResource(R.string.routines_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
            )
        } else {
            if (routines.any { it.place != null }) PreciseLocationTile()
            SegmentedGroup {
                routines.forEachIndexed { index, routine ->
                    SegmentedTile(
                        index = index,
                        count = routines.size,
                        onClick = { RoutineEditorActivity.open(context, routine.id) },
                    ) {
                        SegmentedTileRow(
                            title = routine.name,
                            description = routineSummary(routine),
                            leading = { TonalIconBadge(routineIcon(routine)) },
                            trailing = { RoutineChevron() },
                        )
                    }
                }
            }
        }
        TonalButton(
            text = stringResource(R.string.routines_add),
            icon = MaterialSymbols.Add,
            onClick = { RoutineEditorActivity.open(context) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Asks for precise location while it's missing; routines with a place can't match without it. */
@Composable
internal fun PreciseLocationTile() {
    val context = LocalContext.current
    val resumeKey = rememberResumeRefreshKey()
    var hasPrecise by remember(resumeKey) { mutableStateOf(hasPreciseLocationPermission(context)) }
    val request = rememberLocationPermissionRequest(precise = true) { granted, _ -> hasPrecise = granted }
    if (hasPrecise) return
    SegmentedTile(index = 0, count = 1, onClick = request.launch) {
        SegmentedTileRow(
            title = stringResource(R.string.routines_permission_title),
            description = stringResource(R.string.routines_permission_desc),
            leading = { TonalIconBadge(MaterialSymbols.MyLocation) },
        )
    }
}

@Composable
internal fun RoutineChevron() {
    Icon(
        imageVector = MaterialSymbols.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun routineIcon(routine: Routine) =
    when {
        routine.place != null -> MaterialSymbols.LocationOn
        routine.time != null -> MaterialSymbols.Schedule
        else -> MaterialSymbols.CalendarMonth
    }

/** "9:00 AM – 5:00 PM · Mon, Tue · Main Library". */
@Composable
private fun routineSummary(routine: Routine): String =
    listOfNotNull(
        routine.time?.let { routineTimeLabel(it) },
        routineDayLabel(routine.days, routine.date),
        routine.place?.label,
    ).joinToString(" · ")

@Composable
internal fun routineTimeLabel(time: RoutineTime): String {
    val context = LocalContext.current
    return "${timeLabel(context, time.start)} – ${timeLabel(context, time.end)}"
}

private fun timeLabel(
    context: Context,
    time: LocalTime,
): String {
    val instant = LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant()
    return DateFormat.getTimeFormat(context).format(Date.from(instant))
}

/** "Mon, Tue" or "Thu, Jan 1, 2026"; null when neither is set. */
@Composable
internal fun routineDayLabel(
    days: Set<DayOfWeek>,
    date: LocalDate?,
): String? {
    val context = LocalContext.current
    if (date != null) {
        val millis = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return DateUtils.formatDateTime(
            context,
            millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
        )
    }
    if (days.isEmpty()) return null
    val names = rememberWeekdayNames()
    return names.filter { it.first in days }.joinToString { it.second }
}

/** Short day names in the app's language, from the phone's first day of the week. */
@Composable
internal fun rememberWeekdayNames(): List<Pair<DayOfWeek, String>> {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(context, locale) {
        val firstDay = WeekFields.of(LocaleManagerCompat.getSystemLocales(context)[0] ?: locale).firstDayOfWeek
        (0L..6L).map { firstDay.plus(it) }.map { it to it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) }
    }
}

@Composable
internal fun routinePlaceLabel(place: RoutinePlace): String = "${place.label} · ${radiusLabel(place.area.radiusMeters)}"
