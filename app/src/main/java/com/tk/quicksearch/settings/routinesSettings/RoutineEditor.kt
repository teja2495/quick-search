package com.tk.quicksearch.settings.routinesSettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.customInfo.CustomInfoSavedIndicator
import com.tk.quicksearch.routines.Routine
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailHeader
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppButtonSize
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.AppTonalButton
import com.tk.quicksearch.shared.ui.components.CardTextField
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonIcon
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonPickerDialog
import kotlinx.coroutines.delay

private const val AUTO_SAVE_DEBOUNCE_MS = 500L

/** Which picker is open over the editor. */
private enum class RoutinePicker { TIME, DAY, PLACE, ITEM }

/** Name, conditions, and items of one routine. A new one has a Save button; an existing one saves as it's edited. */
@Composable
internal fun RoutineEditor(
    initial: Routine,
    searchState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onSave: (Routine) -> Unit,
    onDelete: () -> Unit,
) {
    val isNew = initial.id == 0
    var routine by rememberSaveable { mutableStateOf(initial) }
    var picker by rememberSaveable { mutableStateOf<RoutinePicker?>(null) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var savedCount by remember { mutableIntStateOf(0) }
    val draft = routine.copy(name = routine.name.trim())
    if (!isNew) {
        RoutineAutoSave(initial = initial, draft = draft) {
            onSave(it)
            savedCount++
        }
    }

    Scaffold(
        modifier = Modifier.safeDrawingPadding(),
        containerColor = Color.Transparent,
        topBar = {
            SettingsDetailHeader(
                title = stringResource(if (isNew) R.string.routines_add else R.string.routines_edit),
                onBack = onBack,
                trailingContent = { CustomInfoSavedIndicator(savedCount) },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = DesignTokens.ContentHorizontalPadding)
                        .padding(bottom = DesignTokens.SpacingLarge),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                SegmentedTile(index = 0, count = 1) {
                    CardTextField(
                        value = routine.name,
                        onValueChange = { routine = routine.copy(name = it) },
                        label = stringResource(R.string.settings_app_sort_name),
                        singleLine = true,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = DesignTokens.SpacingSmall, vertical = DesignTokens.SpacingXSmall),
                    )
                }
                SectionLabel(stringResource(R.string.routines_when), stringResource(R.string.routines_when_hint))
                ConditionTiles(routine = routine, onOpen = { picker = it }, onChange = { routine = it })
                if (routine.place != null) PreciseLocationTile()
                SectionLabel(stringResource(R.string.routines_items))
                ItemTiles(
                    items = routine.items,
                    iconPackPackage = searchState.selectedIconPackPackage,
                    onAdd = { picker = RoutinePicker.ITEM },
                    onRemove = { routine = routine.copy(items = routine.items - it) },
                )
                if (!isNew) {
                    AppTonalButton(
                        onClick = { showDeleteConfirm = true },
                        tone = AppButtonTone.Error,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.dialog_delete)) }
                }
            }
            if (isNew) {
                AppButton(
                    onClick = { onSave(draft) },
                    enabled = draft.isComplete,
                    size = AppButtonSize.Medium,
                    modifier = Modifier.fillMaxWidth().padding(DesignTokens.ContentHorizontalPadding),
                ) { Text(stringResource(R.string.dialog_save)) }
            }
        }
    }

    RoutinePickers(
        picker = picker,
        routine = routine,
        searchState = searchState,
        onQueryChange = onQueryChange,
        onChange = { routine = it },
        onClose = { picker = null },
    )
    if (showDeleteConfirm) {
        AppAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.routines_delete_title, initial.name)) },
            text = { Text(stringResource(R.string.routines_delete_message)) },
            confirmLabel = stringResource(R.string.dialog_delete),
            onConfirm = onDelete,
            dismissLabel = stringResource(R.string.dialog_cancel),
            destructive = true,
        )
    }
}

@Composable
private fun RoutinePickers(
    picker: RoutinePicker?,
    routine: Routine,
    searchState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onChange: (Routine) -> Unit,
    onClose: () -> Unit,
) {
    when (picker) {
        RoutinePicker.TIME ->
            RoutineTimeDialog(
                time = routine.time,
                onDismiss = onClose,
                onSave = {
                    onChange(routine.copy(time = it))
                    onClose()
                },
            )
        RoutinePicker.DAY ->
            RoutineDayDialog(
                days = routine.days,
                date = routine.date,
                onDismiss = onClose,
                onSave = { days, date ->
                    onChange(routine.copy(days = days, date = date))
                    onClose()
                },
            )
        RoutinePicker.PLACE ->
            RoutineLocationSheet(
                place = routine.place,
                onDismiss = onClose,
                onSave = { onChange(routine.copy(place = it)) },
            )
        RoutinePicker.ITEM -> {
            fun close() {
                onQueryChange("")
                onClose()
            }
            CustomWidgetButtonPickerDialog(
                currentAction = null,
                searchState = searchState,
                iconPackPackage = searchState.selectedIconPackPackage,
                onQueryChange = onQueryChange,
                onDismiss = ::close,
                onSelect = { item ->
                    if (item !in routine.items) onChange(routine.copy(items = routine.items + item))
                    close()
                },
                title = stringResource(R.string.routines_add_item),
            )
        }
        null -> Unit
    }
}

/** Saves each valid change shortly after it's made, and any pending one when the editor closes. */
@Composable
private fun RoutineAutoSave(
    initial: Routine,
    draft: Routine,
    onSave: (Routine) -> Unit,
) {
    var lastSaved by remember { mutableStateOf(initial) }
    val latestDraft by rememberUpdatedState(draft)
    val latestOnSave by rememberUpdatedState(onSave)
    LaunchedEffect(draft) {
        if (!draft.isComplete || draft == lastSaved) return@LaunchedEffect
        delay(AUTO_SAVE_DEBOUNCE_MS)
        latestOnSave(draft)
        lastSaved = draft
    }
    DisposableEffect(Unit) {
        onDispose {
            if (latestDraft.isComplete && latestDraft != lastSaved) latestOnSave(latestDraft)
        }
    }
}

@Composable
private fun SectionLabel(
    title: String,
    hint: String? = null,
) = Column(modifier = Modifier.padding(horizontal = DesignTokens.SpacingSmall)) {
    Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    if (hint != null) {
        Text(text = hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConditionTiles(
    routine: Routine,
    onOpen: (RoutinePicker) -> Unit,
    onChange: (Routine) -> Unit,
) = SegmentedGroup {
    ConditionTile(
        index = 0,
        icon = MaterialSymbols.Schedule,
        title = stringResource(R.string.common_time),
        value = routine.time?.let { routineTimeLabel(it) },
        unsetLabel = stringResource(R.string.routines_any_time),
        onClick = { onOpen(RoutinePicker.TIME) },
        onClear = { onChange(routine.copy(time = null)) },
    )
    ConditionTile(
        index = 1,
        icon = MaterialSymbols.CalendarMonth,
        title = stringResource(R.string.widget_countdown_date),
        value = routineDayLabel(routine.days, routine.date),
        unsetLabel = stringResource(R.string.routines_any_day),
        onClick = { onOpen(RoutinePicker.DAY) },
        onClear = { onChange(routine.copy(days = emptySet(), date = null)) },
    )
    ConditionTile(
        index = 2,
        icon = MaterialSymbols.LocationOn,
        title = stringResource(R.string.settings_shortcut_location),
        value = routine.place?.let { routinePlaceLabel(it) },
        unsetLabel = stringResource(R.string.routines_any_location),
        onClick = { onOpen(RoutinePicker.PLACE) },
        onClear = { onChange(routine.copy(place = null)) },
    )
}

/** One optional condition: tap to set it, x to go back to [unsetLabel]. */
@Composable
private fun ConditionTile(
    index: Int,
    icon: ImageVector,
    title: String,
    value: String?,
    unsetLabel: String,
    onClick: () -> Unit,
    onClear: () -> Unit,
) = SegmentedTile(index = index, count = 3, onClick = onClick) {
    SegmentedTileRow(
        title = title,
        description = value ?: unsetLabel,
        leading = { TonalIconBadge(icon) },
        trailing = {
            if (value == null) {
                RoutineChevron()
            } else {
                val label = stringResource(R.string.app_notifications_remove_app, title)
                AppIconButton(onClick = onClear, tooltip = label) {
                    Icon(imageVector = MaterialSymbols.Close, contentDescription = label)
                }
            }
        },
    )
}

@Composable
private fun ItemTiles(
    items: List<CustomWidgetButtonAction>,
    iconPackPackage: String?,
    onAdd: () -> Unit,
    onRemove: (CustomWidgetButtonAction) -> Unit,
) = SegmentedGroup {
    val count = items.size + 1
    items.forEachIndexed { index, item ->
        SegmentedTile(index = index, count = count) {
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
                trailing = { RemoveItemButton(item.displayLabel()) { onRemove(item) } },
            )
        }
    }
    SegmentedTile(index = count - 1, count = count, onClick = onAdd) {
        SegmentedTileRow(
            title = stringResource(R.string.routines_add_item),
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
