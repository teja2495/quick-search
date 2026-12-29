package com.tk.quicksearch.settings.routinesSettings

import android.content.Context
import android.content.Intent
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.tk.quicksearch.R
import com.tk.quicksearch.routines.LocationArea
import com.tk.quicksearch.routines.PlaceLookup
import com.tk.quicksearch.routines.PlaceMatch
import com.tk.quicksearch.routines.RoutinePlace
import com.tk.quicksearch.shared.location.DeviceLocation
import com.tk.quicksearch.shared.permissions.hasPreciseLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.AppBottomSheet
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppDrawerHeader
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.TimeUnit

private val CurrentFixMaxAgeNanos = TimeUnit.SECONDS.toNanos(30)

/** A vaguer fix than this would save the wrong place. */
private const val MAX_CURRENT_ACCURACY_METERS = 500f

/**
 * Picks where a routine applies. The place comes from an address or name search, pasted coordinates,
 * or where the user is now, so it can be set up from anywhere.
 */
@Composable
internal fun RoutineLocationSheet(
    place: RoutinePlace?,
    onDismiss: () -> Unit,
    onSave: (RoutinePlace) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var radius by rememberSaveable { mutableIntStateOf(place?.area?.radiusMeters ?: LocationArea.DEFAULT_RADIUS_METERS) }
    var selected by rememberSaveable {
        mutableStateOf(place?.let { PlaceMatch("", it.label, it.area.latitude, it.area.longitude) })
    }
    var places by remember { mutableStateOf(listOfNotNull(selected)) }
    var lookup by remember { mutableStateOf<Job?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    // Runs once the sheet has animated closed, so a second tap can't save twice.
    var onClosed by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun find(block: suspend () -> Result<List<PlaceMatch>>, @StringRes failureRes: Int) {
        keyboardController?.hide()
        lookup?.cancel()
        isLoading = true
        errorRes = null
        lookup =
            scope.launch {
                val result = block()
                isLoading = false
                val found = result.getOrNull()
                when {
                    found == null -> errorRes = failureRes
                    found.isEmpty() -> errorRes = R.string.routines_no_matches
                    else -> {
                        places = found
                        selected = found.singleOrNull()
                    }
                }
            }
    }

    fun search() {
        if (query.isNotBlank()) find({ PlaceLookup.search(context, query) }, R.string.routines_search_failed)
    }

    fun useCurrentLocation() = find({ currentPlace(context) }, R.string.weather_current_location_error)

    val permissionRequest = rememberLocationPermissionRequest(precise = true) { granted, _ -> if (granted) useCurrentLocation() }

    AppBottomSheet(
        onDismissRequest = {
            onClosed?.invoke()
            onDismiss()
        },
        // Dragging would fight the form's scrolling and could throw away typed input.
        swipeToDismissEnabled = false,
        onDismissStarted = { keyboardController?.hide() },
    ) { dismiss ->
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            AppDrawerHeader(
                onClose = dismiss,
                modifier =
                    Modifier
                        .padding(horizontal = DesignTokens.ContentHorizontalPadding)
                        .padding(top = DesignTokens.SpacingLarge),
            ) {
                Text(stringResource(R.string.routines_select_location))
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = DesignTokens.ContentHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                PlaceSearchField(query = query, onQueryChange = { query = it }, isLoading = isLoading, onSearch = ::search)
                TonalButton(
                    text = stringResource(R.string.routines_use_current),
                    icon = MaterialSymbols.MyLocation,
                    onClick = {
                        if (hasPreciseLocationPermission(context)) useCurrentLocation() else permissionRequest.launch()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                errorRes?.let {
                    Text(
                        text = stringResource(it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (places.isNotEmpty()) {
                    SegmentedGroup {
                        places.forEachIndexed { index, place ->
                            PlaceTile(
                                place = place,
                                isSelected = place == selected,
                                index = index,
                                count = places.size,
                                onClick = { selected = place },
                                onViewOnMap = { viewOnMap(context, place) },
                            )
                        }
                    }
                }
                if (selected != null) {
                    Text(
                        text = stringResource(R.string.routines_radius),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    ConnectedChoiceGroup(
                        options = LocationArea.RadiusOptions.map { ChoiceOption(it, radiusLabel(it)) },
                        selected = radius,
                        onSelect = { radius = it },
                    )
                }
                Text(
                    text = stringResource(R.string.routines_search_credit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val picked = selected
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
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = DesignTokens.ContentHorizontalPadding)
                        .padding(top = DesignTokens.SpacingSmall),
            ) { Text(stringResource(R.string.dialog_save)) }
        }
    }
}

@Composable
private fun PlaceSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    isLoading: Boolean,
    onSearch: () -> Unit,
) = AppOutlinedTextField(
    value = query,
    onValueChange = onQueryChange,
    label = stringResource(R.string.routines_search_label),
    supportingText = { Text(stringResource(R.string.routines_search_hint)) },
    modifier = Modifier.fillMaxWidth(),
    singleLine = true,
    trailingIcon = {
        if (isLoading) {
            AppLoadingIndicator(modifier = Modifier.size(DesignTokens.InlineProgressSize))
        } else {
            AppIconButton(onClick = onSearch, tooltip = stringResource(R.string.common_search)) {
                Icon(MaterialSymbols.Search, contentDescription = stringResource(R.string.common_search))
            }
        }
    },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
)

@Composable
private fun PlaceTile(
    place: PlaceMatch,
    isSelected: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onViewOnMap: () -> Unit,
) {
    val mapLabel = stringResource(R.string.routines_view_on_map)
    SegmentedTile(
        index = index,
        count = count,
        onClick = onClick,
        modifier = Modifier.semantics { selected = isSelected },
    ) {
        SegmentedTileRow(
            title = place.name.ifEmpty { place.address },
            description = place.address.takeIf { place.name.isNotEmpty() && it != place.name },
            leading = {
                Icon(
                    imageVector = if (isSelected) MaterialSymbols.Check else MaterialSymbols.LocationOn,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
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
}

private suspend fun currentPlace(context: Context): Result<List<PlaceMatch>> {
    val fix =
        DeviceLocation.current(context, CurrentFixMaxAgeNanos)?.takeIf { it.accuracy <= MAX_CURRENT_ACCURACY_METERS }
            ?: return Result.failure(IllegalStateException("No precise fix"))
    val address =
        DeviceLocation.placeName(context, fix)
            ?: String.format(Locale.US, "%.5f, %.5f", fix.latitude, fix.longitude)
    return Result.success(listOf(PlaceMatch("", address, fix.latitude, fix.longitude)))
}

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
