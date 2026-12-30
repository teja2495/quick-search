package com.tk.quicksearch.tools.extensions

import android.icu.text.CompactDecimalFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.shared.LocalCardlessStackSpacing
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.search.searchScreen.shared.LocalSegmentedRowsStyle
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardDefaults
import com.tk.quicksearch.search.searchScreen.shared.SegmentedRowsStyle
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import com.tk.quicksearch.tools.aiTools.SearchOnGoogleButton
import com.tk.quicksearch.tools.quickAnswer.GeminiResultCard
import com.tk.quicksearch.tools.quickAnswer.InformationCardLoadingAnimation
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private const val DESCRIPTION_MAX_LINES = 8
private val RowMinHeight = 52.dp

/** Steam's header images, the only wide ones. */
private const val BANNER_ASPECT_RATIO = 460f / 215f

/** Covers keep the shape their source uses: tall posters, wide game banners, square avatars. */
private val ExtensionType.cardImageSize: DpSize
    get() =
        when (this) {
            ExtensionType.BOOKS, ExtensionType.MOVIES_TV -> DpSize(96.dp, 144.dp)
            ExtensionType.GITHUB -> DpSize(56.dp, 56.dp)
            ExtensionType.GAMES -> DpSize(460.dp, 215.dp)
        }

private val ExtensionType.rowImageSize: DpSize
    get() =
        when (this) {
            ExtensionType.BOOKS, ExtensionType.MOVIES_TV -> DpSize(36.dp, 54.dp)
            ExtensionType.GITHUB -> DpSize(40.dp, 40.dp)
            ExtensionType.GAMES -> DpSize(80.dp, 38.dp)
        }

/** The best match in a tool card, with the other matches in a compact list below until one is picked. */
@Composable
internal fun ExtensionResultContent(
    state: ExtensionState,
    showWallpaperBackground: Boolean,
    onSearchOnGoogle: (String) -> Unit,
) {
    val type = state.type ?: return
    if (state.status == ExtensionStatus.Idle) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LocalCardlessStackSpacing.current),
    ) {
        GeminiResultCard(
            showWallpaperBackground = showWallpaperBackground,
            showAttribution = false,
            usedModelId = null,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                when (state.status) {
                    ExtensionStatus.Loading -> InformationCardLoadingAnimation()
                    // Keyed so one result's cover is never shown for another.
                    ExtensionStatus.Success ->
                        state.selected?.let { result -> key(result.id) { ResultDetails(type, result) } }
                    ExtensionStatus.Empty, ExtensionStatus.Error -> ResultMessage(state, onSearchOnGoogle)
                    ExtensionStatus.Idle -> Unit
                }
            }
        }
        if (state.status == ExtensionStatus.Success && state.others.isNotEmpty()) {
            OtherResults(type, state.others, showWallpaperBackground)
        }
    }
}

@Composable
private fun ResultDetails(
    type: ExtensionType,
    result: ExtensionResult,
) {
    val imageUrl = result.largeImageUrl ?: result.imageUrl
    val size = type.cardImageSize
    if (type == ExtensionType.GAMES) {
        ExtensionImage(
            url = imageUrl,
            type = type,
            longerSide = size.width,
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(BANNER_ASPECT_RATIO),
        )
        ResultHeading(result)
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExtensionImage(
                url = imageUrl,
                type = type,
                longerSide = size.height,
                shape = AppShapes.medium,
                modifier = Modifier.size(size),
            )
            ResultHeading(result, Modifier.weight(1f))
        }
    }
    if (!result.hasDetails) {
        InformationCardLoadingAnimation()
    } else {
        result.description?.let { description ->
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = DESCRIPTION_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val actions = LocalExtensionActions.current
    TonalButton(
        stringResource(R.string.extension_view_on, type.siteName),
        { actions.openPage(result.pageUrl) },
        Modifier.fillMaxWidth(),
        MaterialSymbols.OpenInNew,
        tone = AppButtonTone.Secondary,
    )
}

@Composable
private fun ResultHeading(
    result: ExtensionResult,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall)) {
        Text(
            text = result.title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        result.subtitle?.let { subtitle ->
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        result.rating?.let { RatingLabel(it, MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun RatingLabel(
    rating: ExtensionRating,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val number = remember(rating, locale) { formatRating(rating, locale) }
    val text =
        when (rating) {
            is ExtensionRating.OutOfFive -> "$number/5"
            is ExtensionRating.OutOfTen -> "$number/10"
            is ExtensionRating.PercentPositive -> stringResource(R.string.extension_rating_positive, number)
            is ExtensionRating.Stars -> number
        }
    val spoken =
        when (rating) {
            is ExtensionRating.OutOfFive -> stringResource(R.string.place_finder_rating_description, number)
            is ExtensionRating.OutOfTen -> stringResource(R.string.extension_rating_out_of_ten, number)
            is ExtensionRating.PercentPositive -> text
            is ExtensionRating.Stars -> {
                val count = rating.value.roundToInt()
                pluralStringResource(R.plurals.extension_rating_stars, count, count)
            }
        }
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
    ) {
        Icon(
            imageVector = MaterialSymbols.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall),
        )
        Text(text = text, style = style, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun formatRating(
    rating: ExtensionRating,
    locale: Locale,
): String =
    when (rating) {
        is ExtensionRating.OutOfFive, is ExtensionRating.OutOfTen ->
            NumberFormat
                .getNumberInstance(locale)
                .apply {
                    minimumFractionDigits = 1
                    maximumFractionDigits = 1
                }.format(rating.value)
        is ExtensionRating.PercentPositive -> NumberFormat.getPercentInstance(locale).format(rating.value / 100)
        is ExtensionRating.Stars ->
            CompactDecimalFormat
                .getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
                .format(rating.value.toLong())
    }

@Composable
private fun ResultMessage(
    state: ExtensionState,
    onSearchOnGoogle: (String) -> Unit,
) {
    val isError = state.status == ExtensionStatus.Error
    val query = state.activeQuery.orEmpty()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        Text(
            text =
                if (isError) {
                    state.errorMessage ?: stringResource(R.string.extension_error_generic)
                } else {
                    stringResource(R.string.extension_no_results, query)
                },
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (query.isNotBlank()) {
            SearchOnGoogleButton(
                text = stringResource(R.string.dictionary_search_on_google),
                onClick = { onSearchOnGoogle(query) },
            )
        }
    }
}

@Composable
private fun OtherResults(
    type: ExtensionType,
    results: List<ExtensionResult>,
    showWallpaperBackground: Boolean,
) {
    if (LocalCompactLayoutEnabled.current) {
        SearchResultCard(modifier = Modifier.fillMaxWidth(), showWallpaperBackground = showWallpaperBackground) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = DesignTokens.SpacingMedium)) {
                OtherResultRows(type, results, showWallpaperBackground)
            }
        }
    } else {
        val containerColor = SearchResultCardDefaults.containerColor(showWallpaperBackground)
        CompositionLocalProvider(LocalSegmentedRowsStyle provides SegmentedRowsStyle(containerColor)) {
            Column(modifier = Modifier.fillMaxWidth()) {
                OtherResultRows(type, results, showWallpaperBackground)
            }
        }
    }
}

@Composable
private fun OtherResultRows(
    type: ExtensionType,
    results: List<ExtensionResult>,
    showWallpaperBackground: Boolean,
) {
    results.forEachIndexed { index, result ->
        key(result.id) {
            ResultSegment(index = index, count = results.size) { OtherResultRow(type, result) }
            if (index < results.lastIndex) ResultRowDivider(showWallpaperBackground)
        }
    }
}

@Composable
private fun OtherResultRow(
    type: ExtensionType,
    result: ExtensionResult,
) {
    val actions = LocalExtensionActions.current
    val view = LocalView.current
    val imageSize = type.rowImageSize
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = RowMinHeight)
                .clickable(role = Role.Button) {
                    hapticConfirm(view)()
                    actions.select(result)
                }.padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingSmall)),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtensionImage(
            url = result.imageUrl,
            type = type,
            longerSide = maxOf(imageSize.width, imageSize.height),
            shape = AppShapes.small,
            modifier = Modifier.size(imageSize),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = result.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            result.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        result.rating?.let { RatingLabel(it, MaterialTheme.typography.labelLarge) }
    }
}
