package com.tk.quicksearch.widgets.noteWidget

import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.data.notes.NotesRoomStore
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.notes.NotesTextUtils
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.settings.shared.SettingsManagementSearchBar
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetConfigScaffold
import com.tk.quicksearch.widgets.utils.WidgetConfigConstants
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.ui.components.TonalIconBadge

private const val PICKER_PREVIEW_LINES = 2
private const val SELECTED_TINT_ALPHA = 0.14f

/** The notes with [noteIds] that still exist, in that order, or null while they load. */
@Composable
internal fun rememberWidgetNotes(noteIds: List<Long>): List<NoteInfo>? {
    val context = LocalContext.current
    val notes by produceState<List<NoteInfo>?>(initialValue = null, noteIds) {
        value = withContext(Dispatchers.IO) { NotesRoomStore(context).getByIds(noteIds) }
    }
    return notes
}

/**
 * Full-screen checkbox list of the user's notes with a search bar, shown when a Note widget is
 * placed. [onDone] gets the checked notes in the order they were checked.
 */
@Composable
fun NoteWidgetPickerScreen(
    selectedNoteIds: List<Long>,
    onDone: (List<Long>) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val notes by produceState<List<NoteInfo>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { NotesRepository(context).getAllNotes() }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var checkedIds by rememberSaveable { mutableStateOf(selectedNoteIds) }
    // Notes deleted since they were picked have no row to uncheck, so they don't count.
    val existingCheckedIds =
        remember(notes, checkedIds) {
            val existingIds = notes.orEmpty().mapTo(HashSet()) { it.noteId }
            checkedIds.filter { it in existingIds }
        }
    val locale = Locale.getDefault()
    val filteredNotes =
        remember(notes, query, locale) {
            val normalizedQuery = query.trim().lowercase(locale)
            notes.orEmpty().filter { note ->
                normalizedQuery.isEmpty() ||
                    note.title.lowercase(locale).contains(normalizedQuery) ||
                    note.markdownContent.lowercase(locale).contains(normalizedQuery)
            }
        }

    WidgetConfigScaffold(
        title = stringResource(R.string.widget_note_picker_title),
        onCancel = onClose,
        onSave = { onDone(existingCheckedIds) },
        saveEnabled = existingCheckedIds.isNotEmpty(),
        saveLabel = stringResource(R.string.dialog_done),
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
                    .padding(
                        start = WidgetConfigConstants.HORIZONTAL_PADDING,
                        end = WidgetConfigConstants.HORIZONTAL_PADDING,
                        bottom = DesignTokens.SpacingLarge,
                    ),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        ) {
            SettingsManagementSearchBar(
                query = query,
                onQueryChange = { query = it },
                onClear = { query = "" },
                applyDefaultPadding = false,
                applyImePadding = false,
                placeholder = stringResource(R.string.search_hint_notes),
            )
            when {
                notes == null -> Unit
                filteredNotes.isEmpty() ->
                    Text(
                        text = stringResource(R.string.widget_custom_buttons_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                else ->
                    // fill = false lets a short list wrap instead of stretching.
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).clip(AppShapes.extraLarge),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.SegmentedListGap),
                    ) {
                        itemsIndexed(items = filteredNotes, key = { _, note -> note.noteId }) { index, note ->
                            val selected = note.noteId in checkedIds
                            val interactionSource = remember { MutableInteractionSource() }
                            SegmentedTile(
                                index = index,
                                count = filteredNotes.size,
                                interactionSource = interactionSource,
                                containerColor =
                                    if (selected) {
                                        AppColors.Accent
                                            .copy(alpha = SELECTED_TINT_ALPHA)
                                            .compositeOver(AppColors.getSettingsCardContainerColor())
                                    } else {
                                        AppColors.getSettingsCardContainerColor()
                                    },
                            ) {
                                NoteRow(
                                    title = note.title.ifBlank { stringResource(R.string.notes_untitled) },
                                    preview = notePreview(note),
                                    // The whole row is the checkbox.
                                    modifier =
                                        Modifier.toggleable(
                                            value = selected,
                                            interactionSource = interactionSource,
                                            indication = ripple(),
                                            role = Role.Checkbox,
                                            onValueChange = { checked ->
                                                checkedIds = if (checked) checkedIds + note.noteId else checkedIds - note.noteId
                                            },
                                        ),
                                    trailing = { Checkbox(checked = selected, onCheckedChange = null) },
                                )
                            }
                        }
                    }
            }
        }
    }
}

/** The widget's current notes in the configure screen; tapping them reopens the picker. */
@Composable
fun NoteWidgetSelectedNotesSection(
    noteIds: List<Long>,
    onChangeNotes: () -> Unit,
) {
    val notes = rememberWidgetNotes(noteIds)
    if (notes.isNullOrEmpty()) return
    val untitled = stringResource(R.string.notes_untitled)
    val single = notes.singleOrNull()
    SegmentedTile(index = 0, count = 1, onClick = onChangeNotes) {
        NoteRow(
            title = if (single != null) single.title.ifBlank { untitled } else stringResource(R.string.section_notes),
            preview = if (single != null) notePreview(single) else notes.joinToString { it.title.ifBlank { untitled } },
            trailing = {
                Icon(
                    imageVector = MaterialSymbols.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

@Composable
private fun notePreview(note: NoteInfo): String =
    NotesTextUtils
        .firstLinesPreview(note.markdownContent, PICKER_PREVIEW_LINES)
        .ifBlank { stringResource(R.string.notes_empty_note_subtext) }

@Composable
private fun NoteRow(
    title: String,
    preview: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        TonalIconBadge(icon = MaterialSymbols.EditNote)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = preview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = PICKER_PREVIEW_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}
