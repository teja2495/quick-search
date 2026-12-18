package com.tk.quicksearch.shared.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * Outlined field that opens a picker (date, time, repeat): a leading [icon] and the current
 * [value], shaped like a text field rather than a pill button. When [onClear] is set, a trailing
 * x icon clears the value.
 */
@Composable
fun PickerFieldButton(
    icon: ImageVector,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    onClear: (() -> Unit)? = null,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = AppShapes.field,
        contentPadding = contentPadding,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall),
        )
        Spacer(Modifier.width(DesignTokens.SpacingSmall))
        Text(text = value, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onClear != null) {
            Spacer(Modifier.width(DesignTokens.SpacingSmall))
            Icon(
                imageVector = MaterialSymbols.Close,
                contentDescription = stringResource(R.string.common_action_clear),
                modifier =
                    Modifier
                        .size(DesignTokens.ButtonIconSizeSmall)
                        .clip(CircleShape)
                        .clickable(onClick = onClear),
            )
        }
    }
}
