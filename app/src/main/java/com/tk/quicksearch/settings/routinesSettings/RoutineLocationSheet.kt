package com.tk.quicksearch.settings.routinesSettings

import android.content.Context
import android.content.Intent
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.tk.quicksearch.R
import com.tk.quicksearch.routines.LocationArea
import com.tk.quicksearch.routines.PlaceLookup
import com.tk.quicksearch.routines.PlaceMatch
import com.tk.quicksearch.routines.RoutinePlace
import com.tk.quicksearch.routines.parseCoordinates
import com.tk.quicksearch.shared.location.DeviceLocation
import com.tk.quicksearch.shared.permissions.hasPreciseLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRow
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRowSpacing
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerSearch
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private val CurrentFixMaxAgeNanos = TimeUnit.SECONDS.toNanos(30)

/** A vaguer fix than this would save the wrong place. */
private const val MAX_CURRENT_ACCURACY_METERS = 100f

private const val SEARCH_DEBOUNCE_MS = 500L
private const val MIN_SEARCH_LENGTH = 3

/**
 * Picks where a routine applies. The place comes from an address or name search, pasted coordinates,
 * or where the user is now, so it can be set up from anywhere.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoutineLocationSheet(
    place: RoutinePlace?,
    onDismiss: () -> Unit,
    onSave: (RoutinePlace) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    // The search [places] already answers, so it isn't repeated after a rotation.
    var answeredQuery by rememberSaveable { mutableStateOf("") }
    var radius by rememberSaveable { mutableIntStateOf(place?.area?.radiusMeters ?: LocationArea.DEFAULT_RADIUS_METERS) }
    var selected by rememberSaveable {
        mutableStateOf(place?.let { PlaceMatch("", it.label, it.area.latitude, it.area.longitude) })
    }
    var places by remember { mutableStateOf(listOfNotNull(selected)) }
    var locating by remember { mutableStateOf<Job?>(null) }
    var isLocating by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    // Runs once the sheet has animated closed, so a second tap can't save twice.
    var onClosed by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun stopLocating() {
        locating?.cancel()
        isLocating = false
    }

    val searchText = query.text.trim()
    LaunchedEffect(searchText) {
        if (searchText == answeredQuery && (searchText.isEmpty() || selected != null)) return@LaunchedEffect
        stopLocating()
        errorRes = null
        if (searchText.length < MIN_SEARCH_LENGTH) {
            answeredQuery = ""
            places = listOfNotNull(selected)
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        isSearching = true
        try {
            val found = PlaceLookup.search(context, searchText).getOrNull()
            if (found == null) {
                errorRes = R.string.routines_search_failed
            } else {
                places = found
                // Coordinates name one exact spot; anything else is for the user to pick.
                selected = found.singleOrNull()?.takeIf { parseCoordinates(searchText) != null }
                answeredQuery = searchText
                if (found.isEmpty()) errorRes = R.string.routines_no_matches
            }
        } finally {
            isSearching = false
        }
    }

    fun useCurrentLocation() {
        keyboardController?.hide()
        stopLocating()
        query = TextFieldValue("")
        answeredQuery = ""
        errorRes = null
        isLocating = true
        locating =
            scope.launch {
                val current = currentPlace(context)
                isLocating = false
                if (current == null) {
                    errorRes = R.string.weather_current_location_error
                } else {
                    places = listOf(current)
                    selected = current
                }
            }
    }

    val permissionRequest = rememberLocationPermissionRequest(precise = true) { granted, _ -> if (granted) useCurrentLocation() }

    AppPickerDrawer(
        title = stringResource(R.string.routines_select_location),
        onDismiss = {
            onClosed?.invoke()
            onDismiss()
        },
        search =
            AppPickerDrawerSearch(
                query = query,
                onQueryChange = { if (onClosed == null) query = it },
                placeholder = stringResource(R.string.routines_search_label),
            ),
    ) { dismiss ->
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        ) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppPickerDrawerRowSpacing),
            ) {
                AppPickerDrawerRow(
                    title = stringResource(R.string.routines_use_current),
                    onClick = {
                        if (hasPreciseLocationPermission(context)) useCurrentLocation() else permissionRequest.launch()
                    },
                    enabled = !isLocating,
                    leading = { TonalIconBadge(MaterialSymbols.MyLocation) },
                    trailing = {
                        if (isLocating) AppLoadingIndicator(modifier = Modifier.size(DesignTokens.InlineProgressSize))
                    },
                )
                places.forEach { match ->
                    PlaceRow(
                        place = match,
                        isSelected = match == selected,
                        onClick = {
                            keyboardController?.hide()
                            selected = match
                        },
                        onViewOnMap = { viewOnMap(context, match) },
                    )
                }
                val error = errorRes
                when {
                    isSearching -> AppLoadingIndicator(modifier = Modifier.padding(DesignTokens.SpacingLarge).align(Alignment.CenterHorizontally))
                    error != null -> LocationNote(text = stringResource(error), isError = true)
                    places.isEmpty() && !isLocating -> LocationNote(text = stringResource(R.string.routines_search_hint))
                }
            }
            val picked = selected
            // While typing, the results need the room.
            if (picked != null && !WindowInsets.isImeVisible) {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
                    Text(
                        text = stringResource(R.string.routines_radius),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = DesignTokens.SpacingSmall),
                    )
                    ConnectedChoiceGroup(
                        options = LocationArea.RadiusOptions.map { ChoiceOption(it, radiusLabel(it)) },
                        selected = radius,
                        onSelect = { radius = it },
                    )
                }
            }
            AppButton(
                onClick = {
                    if (picked != null && onClosed == null) {
                        onClosed = {
                            onSave(
                                RoutinePlace(
                                    label = picked.name.ifEmpty { picked.address },
                                    area = LocationArea(picked.latitude, picked.longitude, radius),
                                ),
                            )
                        }
                        dismiss()
                    }
                },
                enabled = picked != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.dialog_save)) }
        }
    }
}

/** A hint or an error below the places. */
@Composable
private fun LocationNote(
    text: String,
    isError: Boolean = false,
) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    modifier =
        Modifier
            .padding(DesignTokens.SpacingMedium)
            .semantics { if (isError) liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun PlaceRow(
    place: PlaceMatch,
    isSelected: Boolean,
    onClick: () -> Unit,
    onViewOnMap: () -> Unit,
) {
    val mapLabel = stringResource(R.string.routines_view_on_map)
    AppPickerDrawerRow(
        title = place.name.ifEmpty { place.address },
        subtitle = place.address.takeIf { place.name.isNotEmpty() && it != place.name },
        onClick = onClick,
        selected = isSelected,
        leading = { TonalIconBadge(if (isSelected) MaterialSymbols.Check else MaterialSymbols.LocationOn) },
        trailing = {
            AppIconButton(onClick = onViewOnMap, tooltip = mapLabel) {
                Icon(
                    imageVector = MaterialSymbols.OpenInNew,
                    contentDescription = mapLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/** The street address where the user is, or null without a precise enough fix. */
private suspend fun currentPlace(context: Context): PlaceMatch? =
    DeviceLocation
        .precise(context, CurrentFixMaxAgeNanos)
        ?.takeIf { it.accuracy <= MAX_CURRENT_ACCURACY_METERS }
        ?.let { PlaceLookup.addressAt(context, it.latitude, it.longitude) }

/** Opens the exact spot in any map app, or on OpenStreetMap in the browser. */
private fun viewOnMap(
    context: Context,
    place: PlaceMatch,
) {
    val point = "${place.latitude},${place.longitude}"
    listOf(
        "geo:$point?q=$point",
        "https://www.openstreetmap.org/?mlat=${place.latitude}&mlon=${place.longitude}#map=17/${place.latitude}/${place.longitude}",
    ).firstOrNull { uri ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
}

/** "200 m" or "1 km" in the user's language. */
@Composable
internal fun radiusLabel(meters: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(meters, locale) {
        val measure = if (meters % 1_000 == 0) Measure(meters / 1_000, MeasureUnit.KILOMETER) else Measure(meters, MeasureUnit.METER)
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).formatMeasures(measure)
    }
}
