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
import com.tk.quicksearch.locationItems.LocationItemsRepository
import com.tk.quicksearch.locationItems.LocationPresence
import com.tk.quicksearch.locationItems.SavedLocation
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonIcon
import com.tk.quicksearch.widgets.customButtonsWidget.WidgetActionActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** One saved search result, shown while the user is at [locationName]. */
internal class LocationGlanceItem(
    val key: String,
    val locationName: String,
    val action: CustomWidgetButtonAction,
)

/** The items of every saved location the user is at now. */
@Composable
internal fun rememberLocationItemsGlance(enabled: Boolean): List<LocationGlanceItem> {
    if (!BuildConfig.DEVICE_LOCATION) return emptyList()
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember(appContext) { LocationItemsRepository(appContext) }
    val change by LocationItemsRepository.changes.collectAsState()
    val resumeKey = rememberResumeRefreshKey()
    var locations by remember { mutableStateOf(emptyList<SavedLocation>()) }
    val currentAreas by LocationPresence.areas.collectAsState()
    // Not keyed on [enabled]: typing a query hides the rows without locating again.
    LaunchedEffect(change, resumeKey) {
        val saved = withContext(Dispatchers.IO) { repository.all().filter { it.items.isNotEmpty() } }
        locations = saved
        if (saved.isEmpty()) return@LaunchedEffect
        val areas = saved.mapTo(mutableSetOf()) { it.area }
        // Home stays composed while another app is in front; only look while it can be seen.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                LocationPresence.refresh(appContext, areas)
                delay(LocationPresence.RefreshIntervalMs)
            }
        }
    }
    val items = remember(locations, currentAreas) { locationGlanceItems(locations.filter { it.area in currentAreas }) }
    return if (enabled) items else emptyList()
}

/** An item saved for two overlapping locations shows once. */
internal fun locationGlanceItems(here: List<SavedLocation>): List<LocationGlanceItem> =
    here
        .flatMap { location ->
            location.items.map { action ->
                LocationGlanceItem("location-item-${action.toJson().hashCode()}", location.name, action)
            }
        }.distinctBy { it.key }

@Composable
internal fun LocationItemRow(item: LocationGlanceItem) {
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
        subtitle = item.locationName,
        onClick = { WidgetActionActivity.launch(context, item.action) },
    )
}
