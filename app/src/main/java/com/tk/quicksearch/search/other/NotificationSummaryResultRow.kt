package com.tk.quicksearch.search.other

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.components.topPredictedRowContainer
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import com.tk.quicksearch.tools.notificationSummary.LocalNotificationSummaryAction

/** The "Summarize notifications" result. Tapping it does what the tool's alias does. */
@Composable
internal fun NotificationSummaryResultRow(
    onHide: () -> Unit,
    isPredicted: Boolean = false,
) {
    val summarize = LocalNotificationSummaryAction.current
    val view = LocalView.current
    var showOptions by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = DesignTokens.MinTouchTarget)
                    .topPredictedRowContainer(isTopPredicted = isPredicted)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = {
                            hapticConfirm(view)()
                            summarize()
                        },
                        onLongClickLabel = stringResource(R.string.desc_show_options),
                        onLongClick = { showOptions = true },
                    )
                    .padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = MaterialSymbols.Notifications,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .size(DesignTokens.IconSize + DesignTokens.SpacingXSmall)
                        .padding(start = DesignTokens.SpacingXSmall),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
            ) {
                Text(
                    text = rememberQueryHighlightedText(stringResource(R.string.notification_summary_action)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.notification_summary_toggle_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AppDropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
            AppDropdownMenuItem(
                text = stringResource(R.string.action_exclude_generic),
                icon = MaterialSymbols.VisibilityOff,
                onClick = {
                    showOptions = false
                    onHide()
                },
            )
        }
    }
}
