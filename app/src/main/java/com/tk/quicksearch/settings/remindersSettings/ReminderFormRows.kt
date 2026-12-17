package com.tk.quicksearch.settings.remindersSettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.shared.ui.components.AppSwitch
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * A one-line list item inside the reminder form: a leading [icon], a [label], and [trailing]
 * content. The whole row is the touch target.
 */
@Composable
private fun ReminderFormRow(
    icon: ImageVector,
    label: String,
    rowModifier: Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.Spacing48)
            .clip(AppShapes.medium)
            .then(rowModifier)
            .padding(horizontal = DesignTokens.SpacingSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/** A form row with a switch at the end; tapping anywhere on the row toggles it. */
@Composable
internal fun ReminderFormSwitchRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ReminderFormRow(
        icon = icon,
        label = label,
        rowModifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        AppSwitch(checked = checked, onCheckedChange = null)
    }
}

/** A form row that opens a picker: the current [value] as the label, and a chevron at the end. */
@Composable
internal fun ReminderFormValueRow(
    icon: ImageVector,
    value: String,
    onClick: () -> Unit,
) {
    ReminderFormRow(
        icon = icon,
        label = value,
        rowModifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) {
        Icon(
            imageVector = MaterialSymbols.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall),
        )
    }
}
