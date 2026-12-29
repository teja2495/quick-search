package com.tk.quicksearch.settings.locationItemsSettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tk.quicksearch.R
import com.tk.quicksearch.locationItems.LocationItemsRepository
import com.tk.quicksearch.locationItems.SavedLocation
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.shared.permissions.hasPreciseLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonIcon
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonPickerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val NEW_LOCATION_ID = 0

/** Saved locations, each a group of the search results Home shows while the user is there. */
@Composable
internal fun LocationItemsSettingsSection(
    modifier: Modifier = Modifier,
    searchViewModel: SearchViewModel = viewModel(),
) {
    val context = LocalContext.current
    val repository = remember(context) { LocationItemsRepository(context) }
    val change by LocationItemsRepository.changes.collectAsState()
    var locations by remember { mutableStateOf<List<SavedLocation>?>(null) }
    LaunchedEffect(change) { locations = withContext(Dispatchers.IO) { repository.all() } }
    val saved = locations ?: return

    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
    // The location being edited, or NEW_LOCATION_ID while adding one.
    var editedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickerLocationId by rememberSaveable { mutableStateOf<Int?>(null) }

    val resumeKey = rememberResumeRefreshKey()
    var hasPrecise by remember(resumeKey) { mutableStateOf(hasPreciseLocationPermission(context)) }
    val permissionRequest = rememberLocationPermissionRequest(precise = true) { granted, _ -> hasPrecise = granted }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge)) {
        if (saved.isEmpty()) {
            Text(
                text = stringResource(R.string.location_items_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
            )
        } else if (!hasPrecise) {
            SegmentedTile(index = 0, count = 1, onClick = permissionRequest.launch) {
                SegmentedTileRow(
                    title = stringResource(R.string.location_items_permission_title),
                    description = stringResource(R.string.location_items_permission_desc),
                    leading = { TonalIconBadge(MaterialSymbols.MyLocation) },
                )
            }
        }
        saved.forEach { location ->
            key(location.id) {
                LocationGroup(
                    location = location,
                    iconPackPackage = searchState.selectedIconPackPackage,
                    onEdit = { editedId = location.id },
                    onAddItem = { pickerLocationId = location.id },
                    onRemoveItem = { repository.removeItem(location.id, it) },
                )
            }
        }
        TonalButton(
            text = stringResource(R.string.widget_world_clock_add_location),
            icon = MaterialSymbols.Add,
            onClick = { editedId = NEW_LOCATION_ID },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    editedId?.let { id ->
        val location = remember(id) { saved.firstOrNull { it.id == id } }
        LocationEditorSheet(
            location = location,
            onDismiss = {
                editedId = null
                hasPrecise = hasPreciseLocationPermission(context)
            },
            onSave = { name, address, area ->
                if (location == null) {
                    repository.add(name, address, area)
                } else {
                    repository.update(id) { it.copy(name = name, address = address, area = area) }
                }
            },
            onDelete = { repository.delete(id) },
        )
    }

    pickerLocationId?.let { id ->
        // The picker searches through the shared query; put back whatever was typed before.
        val queryBeforePicker = remember(id) { searchState.query }

        fun close() {
            searchViewModel.onQueryChange(queryBeforePicker)
            pickerLocationId = null
        }
        CustomWidgetButtonPickerDialog(
            currentAction = null,
            searchState = searchState,
            iconPackPackage = searchState.selectedIconPackPackage,
            onQueryChange = searchViewModel::onQueryChange,
            onDismiss = ::close,
            onSelect = { action ->
                repository.addItem(id, action)
                close()
            },
            title = stringResource(R.string.location_items_add_item),
        )
    }
}

/** The location itself, its items, and Add item, as one segmented list. */
@Composable
private fun LocationGroup(
    location: SavedLocation,
    iconPackPackage: String?,
    onEdit: () -> Unit,
    onAddItem: () -> Unit,
    onRemoveItem: (CustomWidgetButtonAction) -> Unit,
) {
    val count = location.items.size + 2
    SegmentedGroup {
        SegmentedTile(index = 0, count = count, onClick = onEdit) {
            SegmentedTileRow(
                title = location.name,
                description = "${location.address} · ${radiusLabel(location.area.radiusMeters)}",
                leading = { TonalIconBadge(MaterialSymbols.LocationOn) },
                trailing = {
                    Icon(
                        imageVector = MaterialSymbols.Edit,
                        contentDescription = stringResource(R.string.settings_edit_label),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
        location.items.forEachIndexed { index, item ->
            SegmentedTile(index = index + 1, count = count) {
                SegmentedTileRow(
                    title = item.displayLabel(),
                    description = stringResource(item.type.categoryRes),
                    leading = {
                        CustomWidgetButtonIcon(
                            action = item,
                            iconSize = DesignTokens.IconSize,
                            iconPackPackage = iconPackPackage,
                        )
                    },
                    trailing = { RemoveItemButton(item.displayLabel()) { onRemoveItem(item) } },
                )
            }
        }
        SegmentedTile(index = count - 1, count = count, onClick = onAddItem) {
            SegmentedTileRow(
                title = stringResource(R.string.location_items_add_item),
                leading = {
                    Icon(
                        imageVector = MaterialSymbols.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
            )
        }
    }
}

@Composable
private fun RemoveItemButton(
    label: String,
    onClick: () -> Unit,
) {
    val error = MaterialTheme.colorScheme.error
    val description = stringResource(R.string.app_notifications_remove_app, label)
    AppIconButton(
        onClick = onClick,
        tooltip = description,
        style = AppIconButtonStyle.Tonal,
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = error.copy(alpha = AppColors.TintTonalAlpha),
                contentColor = error,
            ),
    ) {
        Icon(imageVector = MaterialSymbols.DeleteOutline, contentDescription = description)
    }
}
