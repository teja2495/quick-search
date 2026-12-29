package com.tk.quicksearch.settings.locationItemsSettings

import android.content.Context
import android.content.Intent
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.tk.quicksearch.R
import com.tk.quicksearch.locationItems.LocationArea
import com.tk.quicksearch.locationItems.PlaceLookup
import com.tk.quicksearch.locationItems.PlaceMatch
import com.tk.quicksearch.locationItems.SavedLocation
import com.tk.quicksearch.shared.location.DeviceLocation
import com.tk.quicksearch.shared.permissions.hasPreciseLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.components.AppBottomSheet
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import com.tk.quicksearch.shared.ui.components.AppDrawerHeader
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.components.AppTonalButton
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
 * Adds a location when [location] is null, otherwise edits it. The place comes from an address or
 * name search, pasted coordinates, or where the user is now, so it can be set up from anywhere.
 */
@Composable
internal fun LocationEditorSheet(
    location: SavedLocation?,
    onDismiss: () -> Unit,
    onSave: (name: String, address: String, area: LocationArea) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(location?.name.orEmpty()) }
    // The name last filled in from a place, which picking another place may replace.
    var suggestedName by rememberSaveable { mutableStateOf("") }
    var radius by rememberSaveable { mutableIntStateOf(location?.area?.radiusMeters ?: LocationArea.DEFAULT_RADIUS_METERS) }
    var selected by rememberSaveable {
        mutableStateOf(location?.let { PlaceMatch("", it.address, it.area.latitude, it.area.longitude) })
    }
    var places by remember { mutableStateOf(listOfNotNull(selected)) }
    var lookup by remember { mutableStateOf<Job?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    // Runs once the sheet has animated closed, so a second tap can't save twice.
    var onClosed by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun select(place: PlaceMatch) {
        selected = place
        if (name.isBlank() || name == suggestedName) {
            name = place.name
            suggestedName = place.name
        }
    }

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
                    found.isEmpty() -> errorRes = R.string.location_items_no_matches
                    else -> {
                        places = found
                        selected = null
                        found.singleOrNull()?.let(::select)
                    }
                }
            }
    }

    fun search() {
        if (query.isNotBlank()) find({ PlaceLookup.search(context, query) }, R.string.location_items_search_failed)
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
        fun closeThen(action: () -> Unit) {
            if (onClosed != null) return
            onClosed = action
            dismiss()
        }
        if (showDeleteConfirm) {
            AppAlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.location_items_delete_title, location?.name.orEmpty())) },
                text = { Text(stringResource(R.string.location_items_delete_message)) },
                confirmLabel = stringResource(R.string.dialog_delete),
                onConfirm = {
                    showDeleteConfirm = false
                    closeThen(onDelete)
                },
                dismissLabel = stringResource(R.string.dialog_cancel),
                destructive = true,
            )
        }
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
                Text(
                    stringResource(
                        if (location == null) R.string.widget_world_clock_add_location else R.string.location_items_edit_location,
                    ),
                )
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
                    text = stringResource(R.string.location_items_use_current),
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
                                onClick = { select(place) },
                                onViewOnMap = { viewOnMap(context, place) },
                            )
                        }
                    }
                }
                if (selected != null) {
                    AppOutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(R.string.settings_app_sort_name),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                    Text(
                        text = stringResource(R.string.location_items_radius),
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
                    text = stringResource(R.string.location_items_search_credit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = DesignTokens.ContentHorizontalPadding)
                        .padding(top = DesignTokens.SpacingSmall),
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (location != null) {
                    AppTonalButton(
                        onClick = { showDeleteConfirm = true },
                        tone = AppButtonTone.Error,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.dialog_delete)) }
                }
                val place = selected
                AppButton(
                    onClick = {
                        if (place != null) {
                            closeThen {
                                onSave(name.trim(), place.address, LocationArea(place.latitude, place.longitude, radius))
                            }
                        }
                    },
                    enabled = place != null && name.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(if (location == null) R.string.common_action_add else R.string.dialog_save)) }
            }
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
    label = stringResource(R.string.location_items_search_label),
    supportingText = { Text(stringResource(R.string.location_items_search_hint)) },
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
    val mapLabel = stringResource(R.string.location_items_view_on_map)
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
