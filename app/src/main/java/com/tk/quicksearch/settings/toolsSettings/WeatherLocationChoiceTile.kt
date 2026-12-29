package com.tk.quicksearch.settings.toolsSettings

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ChoiceTile

/**
 * Weather for wherever the device is, or for a typed place. Current Location asks for the location
 * permission and is only selected once it's allowed.
 */
@Composable
internal fun WeatherLocationChoiceTile(
    useCurrentLocation: Boolean,
    onUseCurrentLocationChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
    title: String = stringResource(R.string.weather_location_label),
) {
    val context = LocalContext.current
    val permissionRequest =
        rememberLocationPermissionRequest { granted, _ -> if (granted) onUseCurrentLocationChange(true) }
    ChoiceTile(
        title = title,
        options =
            listOf(
                ChoiceOption(value = true, label = stringResource(R.string.weather_current_location)),
                ChoiceOption(value = false, label = stringResource(R.string.common_custom)),
            ),
        selected = useCurrentLocation,
        onSelect = { current ->
            if (current && !hasLocationPermission(context)) {
                permissionRequest.launch()
            } else {
                onUseCurrentLocationChange(current)
            }
        },
        index = index,
        count = count,
    )
}
