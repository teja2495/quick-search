package com.tk.quicksearch.shared.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.tk.quicksearch.R

// Declared only in builds with BuildConfig.DEVICE_LOCATION. Asking for both lets the user pick.
private val LocationPermissions =
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/** Approximate location is enough; precise access always includes it. */
internal fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

internal class LocationPermissionRequest(
    val isSettingsDialogShown: Boolean,
    val launch: () -> Unit,
)

/**
 * Asks for the location with Android's prompt. After a permanent denial Android shows nothing, so
 * this offers its settings instead and reports `needsSettings` to [onResult].
 */
@Composable
internal fun rememberLocationPermissionRequest(
    onResult: (granted: Boolean, needsSettings: Boolean) -> Unit,
): LocationPermissionRequest {
    val context = LocalContext.current
    var showSettingsDialog by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val granted = hasLocationPermission(context)
            val needsSettings =
                !granted &&
                    PermissionHelper.handleDeniedRuntimePermission(
                        context = context,
                        permission = Manifest.permission.ACCESS_COARSE_LOCATION,
                        wasPreviouslyDenied = true,
                        onOpenSettings = { showSettingsDialog = true },
                    )
            onResult(granted, needsSettings)
        }
    if (showSettingsDialog) {
        PermissionSettingsDialog(
            permissionType = stringResource(R.string.settings_shortcut_location),
            onConfirm = {
                showSettingsDialog = false
                PermissionHelper.launchAppSettingsRequest(context)
            },
            onDismiss = { showSettingsDialog = false },
        )
    }
    return LocationPermissionRequest(showSettingsDialog) { launcher.launch(LocationPermissions) }
}
