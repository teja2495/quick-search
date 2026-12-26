package com.tk.quicksearch.settings.toolsSettings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.settings.shared.SettingsNestedCheckbox
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest

/**
 * Lets Place Finder use the current location, nested under its toggle while that is on. It is on by
 * default when the location permission is allowed. Without it, it shows as off and asks for the
 * permission when turned on. Show it only in builds with BuildConfig.DEVICE_LOCATION.
 */
@Composable
internal fun PlaceFinderLocationCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resumeKey = rememberResumeRefreshKey()
    var hasPermission by remember(resumeKey) { mutableStateOf(hasLocationPermission(context)) }
    val permissionRequest =
        rememberLocationPermissionRequest { granted, _ ->
            hasPermission = granted
            if (granted) onCheckedChange(true)
        }
    SettingsNestedCheckbox(
        label = stringResource(R.string.place_finder_current_location),
        checked = checked && hasPermission,
        onCheckedChange = { turnOn ->
            if (turnOn && !hasLocationPermission(context)) permissionRequest.launch() else onCheckedChange(turnOn)
        },
        modifier = modifier.fillMaxWidth(),
    )
}
