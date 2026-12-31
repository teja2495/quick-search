package com.tk.quicksearch.settings.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** Decorative external link icon on a tonal cookie. The row around it handles the tap. */
@Composable
internal fun ExternalLinkCookie(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(DesignTokens.Spacing40)
                .background(MaterialTheme.colorScheme.secondaryContainer, AppShapes.cookie4),
    ) {
        Icon(
            imageVector = MaterialSymbols.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall),
        )
    }
}
