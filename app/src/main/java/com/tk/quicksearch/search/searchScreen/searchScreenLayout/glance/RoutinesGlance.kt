package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.routines.LocationArea
import com.tk.quicksearch.routines.LocationPresence
import com.tk.quicksearch.routines.Routine
import com.tk.quicksearch.routines.RoutineRepository
import com.tk.quicksearch.shared.featureFlags.FeatureFlag
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonIcon
import com.tk.quicksearch.widgets.customButtonsWidget.WidgetActionActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

private const val MINUTE_MS = 60_000L

/** One search result of the active routine named [routineName]. */
internal class RoutineGlanceItem(
    val key: String,
    val routineName: String,
    val action: CustomWidgetButtonAction,
)

/** The items of every routine whose time, days, and place all match now. */
@Composable
internal fun rememberRoutinesGlance(enabled: Boolean): List<RoutineGlanceItem> {
    if (!BuildConfig.DEVICE_LOCATION || !FeatureFlag.ROUTINES.isEnabled) return emptyList()
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember(appContext) { RoutineRepository(appContext) }
    val change by RoutineRepository.changes.collectAsState()
    val resumeKey = rememberResumeRefreshKey()
    var due by remember { mutableStateOf(emptyList<Routine>()) }
    val currentAreas by LocationPresence.areas.collectAsState()
    // Not keyed on [enabled]: typing a query hides the rows without checking again.
    LaunchedEffect(change, resumeKey) {
        val routines = withContext(Dispatchers.IO) { repository.all().filter { it.isComplete } }
        if (routines.isEmpty()) {
            due = emptyList()
            return@LaunchedEffect
        }
        // Home stays composed while another app is in front; only check while it can be seen.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = LocalDateTime.now()
                due = routines.filter { it.isDue(now) }
                // Locates only while a routine with a place is otherwise due.
                LocationPresence.refresh(appContext, due.mapNotNullTo(mutableSetOf()) { it.place?.area })
                delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            }
        }
    }
    val items = remember(due, currentAreas) { routineGlanceItems(due, currentAreas) }
    return if (enabled) items else emptyList()
}

/** An item in two active routines shows once. */
internal fun routineGlanceItems(
    due: List<Routine>,
    currentAreas: Set<LocationArea>,
): List<RoutineGlanceItem> =
    due
        .filter { it.place == null || it.place.area in currentAreas }
        .flatMap { routine ->
            routine.items.map { RoutineGlanceItem("routine-item-${it.toJson().hashCode()}", routine.name, it) }
        }.distinctBy { it.key }

@Composable
internal fun RoutineItemRow(item: RoutineGlanceItem) {
    val context = LocalContext.current
    GlanceStatusRow(
        icon = {
            CustomWidgetButtonIcon(
                action = item.action,
                iconSize = DesignTokens.IconSize,
                iconPackPackage = LocalGlanceIconPackPackage.current,
            )
        },
        title = item.action.displayLabel(),
        subtitle = item.routineName,
        onClick = { WidgetActionActivity.launch(context, item.action) },
    )
}
