package com.tk.quicksearch.searchEngines.engineStrip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.overlay.overlayCard
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * The container of a tool action (Get weather, Ask follow up, …), shared with the overlay's floating
 * Open Keyboard buttons. With [floats] it is one of the overlay's cards, straight on the backdrop.
 */
@Composable
internal fun ToolActionButton(
    onClick: () -> Unit,
    floats: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = AppShapes.inlineInput
    Surface(
        shape = shape,
        // Floating, its fill and outline come from overlayCard.
        color = if (floats) Color.Transparent else AppColors.InlineEngineHighlightBackground,
        border = if (floats) null else BorderStroke(DesignTokens.BorderWidth, AppColors.InlineEngineHighlightBorder),
        modifier =
            modifier
                .then(if (floats) Modifier.overlayCard(shape).clip(shape) else Modifier)
                .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = SearchEngineSectionConstants.TOOL_BUTTON_HORIZONTAL_PADDING,
                    vertical = SearchEngineSectionConstants.TOOL_BUTTON_VERTICAL_PADDING,
                ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
