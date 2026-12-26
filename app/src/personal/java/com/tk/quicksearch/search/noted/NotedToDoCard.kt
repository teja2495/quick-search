package com.tk.quicksearch.search.noted

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.LocalOverlayDividerColor
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.SearchScreenConstants
import com.tk.quicksearch.search.searchScreen.components.ExpandableResultsCard
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerPadding
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import com.tk.quicksearch.shared.util.hapticToggle

private const val ROW_MIN_HEIGHT_DP = 52
private const val ROWS_PER_FRAME = 20

/**
 * The open tasks of Noted's To Do list, shown for [NotedToDoListAlias]. Checking a task completes it
 * in Noted; its row stays a few seconds so it can be unchecked. Tapping a row opens it in Noted.
 */
@Composable
internal fun NotedToDoCard(showWallpaperBackground: Boolean) {
    val state = rememberNotedToDoState()
    val rows = state.rows
    if (rows == null && !state.isUnavailable) return
    val rowCount = rememberRevealedRowCount(rows.orEmpty().size)
    val onOpen = LocalNotedSectionParams.current?.onItemClick
    val dividerColor = LocalOverlayDividerColor.current
    ExpandableResultsCard(
        segmented = true,
        resultCount = rows.orEmpty().size,
        hasAdditionalResults = false,
        isExpanded = false,
        showAllResults = true,
        showExpandControls = false,
        expandedCardMaxHeight = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
        constrainExpandedHeight = false,
        hasScrollableContent = false,
        fillExpandedHeight = false,
        showWallpaperBackground = showWallpaperBackground,
        overlayCardColor = LocalOverlayResultCardColor.current,
    ) { contentModifier, _ ->
        Column(
            modifier =
                contentModifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                        vertical = resultRowsContainerVerticalPadding(DesignTokens.SpacingXSmall),
                    ),
        ) {
            if (rows.isNullOrEmpty()) {
                ResultSegment(index = 0, count = 1) {
                    ToDoMessage(if (rows == null) R.string.noted_to_do_unavailable else R.string.noted_to_do_empty)
                }
            } else {
                rows.take(rowCount).forEachIndexed { index, row ->
                    key(row.item.id) {
                        ResultSegment(index = index, count = rowCount) {
                            ToDoRow(
                                row = row,
                                onCheckedChange = { checked -> state.setDone(row.item, checked) },
                                onClick = { onOpen?.invoke(row.item) },
                            )
                        }
                        if (index < rowCount - 1) ResultRowDivider(showWallpaperBackground, color = dividerColor)
                    }
                }
            }
        }
    }
}

/** Composes a long list over several frames instead of all at once. */
@Composable
private fun rememberRevealedRowCount(total: Int): Int {
    var revealed by remember { mutableIntStateOf(ROWS_PER_FRAME) }
    LaunchedEffect(total) {
        while (revealed < total) withFrameNanos { revealed += ROWS_PER_FRAME }
    }
    return revealed.coerceAtMost(total)
}

@Composable
private fun ToDoRow(row: ToDoRowState, onCheckedChange: (Boolean) -> Unit, onClick: () -> Unit) {
    val view = LocalView.current
    val item = row.item
    // Every row is in the To Do list, so the subtitle leaves its name out.
    val subtitle = notedSubtitle(remember(item) { item.copy(listTitle = null) })
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = ROW_MIN_HEIGHT_DP.dp)
                .clickable(role = Role.Button) {
                    hapticConfirm(view)()
                    onClick()
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToDoCheckbox(
            title = item.title,
            checked = row.isDone,
            onCheckedChange = { checked ->
                hapticToggle(view)()
                onCheckedChange(checked)
            },
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (row.isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (row.isDone) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!row.isDone && subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                NotedTaskRelativeDateText(item)
            }
        }
    }
}

/** A round checkbox, the usual to-do look; Material's own checkbox is square. */
@Composable
private fun ToDoCheckbox(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                .semantics { contentDescription = title },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (checked) MaterialSymbols.CheckCircle else MaterialSymbols.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (checked) AppColors.Accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun ToDoMessage(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingMedium),
    )
}
