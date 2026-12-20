package com.tk.quicksearch.search.pm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.LocalOverlayDividerColor
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.SearchScreenConstants
import com.tk.quicksearch.search.searchScreen.components.ExpandableResultsCard
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerPadding
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm

private const val ROW_MIN_HEIGHT_DP = 52

/** Opens an item, from [rememberPMOpener]; null outside the search screen. */
internal val LocalPMOpener = compositionLocalOf<((PMItem) -> Unit)?> { null }

/** Vault items whose title or website matches [query]; renders nothing without any. */
@Composable
internal fun PMResultsCard(query: String, showWallpaperBackground: Boolean) {
    val open = LocalPMOpener.current ?: return
    val items = PMService.search(query)
    if (items.isEmpty()) return
    val dividerColor = LocalOverlayDividerColor.current
    ExpandableResultsCard(
        segmented = true,
        resultCount = items.size,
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
            items.forEachIndexed { index, item ->
                key(item.id) {
                    ResultSegment(index = index, count = items.size) { PMRow(item, onClick = { open(item) }) }
                    if (index < items.lastIndex) ResultRowDivider(showWallpaperBackground, color = dividerColor)
                }
            }
        }
    }
}

@Composable
private fun PMRow(item: PMItem, onClick: () -> Unit) {
    val view = LocalView.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = ROW_MIN_HEIGHT_DP.dp)
                .clickable(role = Role.Button) {
                    hapticConfirm(view)()
                    onClick()
                }.padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MaterialSymbols.Key,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = DesignTokens.ResultIconStartInset).size(24.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = rememberQueryHighlightedText(item.title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.host ?: stringResource(R.string.pm_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
