package com.tk.quicksearch.settings.aiSettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedToggleTile
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols

/**
 * Sends the current location along with AI questions. It turns on only once the location permission
 * is allowed, and shows as off if that is taken away later.
 */
@Composable
internal fun AiCurrentLocationTile(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val resumeKey = rememberResumeRefreshKey()
    var hasPermission by remember(resumeKey) { mutableStateOf(hasLocationPermission(context)) }
    val permissionRequest =
        rememberLocationPermissionRequest { granted, _ ->
            hasPermission = granted
            if (granted) onCheckedChange(true)
        }
    SegmentedGroup {
        SegmentedToggleTile(
            title = stringResource(R.string.settings_ai_current_location_title),
            description = stringResource(R.string.settings_ai_current_location_desc),
            icon = MaterialSymbols.MyLocation,
            checked = checked && hasPermission,
            onCheckedChange = { turnOn ->
                if (turnOn && !hasLocationPermission(context)) permissionRequest.launch() else onCheckedChange(turnOn)
            },
            index = 0,
            count = 1,
            enabled = enabled,
        )
    }
}
