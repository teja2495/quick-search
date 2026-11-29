package com.tk.quicksearch.settings.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * A small tonal pill that shows a setting's current value under its title, such as
 * "Current: Recency". With [onClick] it becomes a compact button that opens the setting's
 * picker; Material's clickable [Surface] keeps a 48dp touch target around the pill.
 */
@Composable
fun CurrentValuePill(
    text: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = DesignTokens.SpacingMedium,
                    vertical = DesignTokens.SpacingXSmall,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        ) {
            leadingIcon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    modifier = Modifier.size(DesignTokens.ButtonIconSizeExtraSmall),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            trailingIcon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    modifier = Modifier.size(DesignTokens.ButtonIconSizeExtraSmall),
                )
            }
        }
    }
    val color = MaterialTheme.colorScheme.secondaryContainer
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = AppShapes.full,
            color = color,
            contentColor = contentColor,
            modifier =
                modifier.semantics { onClick(label = onClickLabel) { onClick(); true } },
            content = content,
        )
    } else {
        Surface(
            shape = AppShapes.full,
            color = color,
            contentColor = contentColor,
            modifier = modifier,
            content = content,
        )
    }
}
