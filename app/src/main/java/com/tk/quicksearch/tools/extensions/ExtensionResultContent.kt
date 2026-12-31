package com.tk.quicksearch.tools.extensions

import android.icu.text.CompactDecimalFormat
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.LocalInsetCardBackdrop
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.components.ExpandableResultsCard
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.contentTopInset
import com.tk.quicksearch.search.searchScreen.shared.InformationCardFooterLink
import com.tk.quicksearch.search.searchScreen.shared.LocalCardlessStackSpacing
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerPadding
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import com.tk.quicksearch.tools.aiTools.SearchOnGoogleButton
import com.tk.quicksearch.tools.quickAnswer.GeminiResultCard
import com.tk.quicksearch.tools.quickAnswer.InformationCardLoadingAnimation
import com.tk.quicksearch.tools.quickAnswer.ToolAttribution
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private const val COLLAPSED_DESCRIPTION_MAX_LINES = 4
private const val STAR_ICON_ID = "star"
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

/** The best match in a tool card, with the other matches listed below. Picking one swaps it into the card. */
@Composable
internal fun ExtensionResultContent(
    state: ExtensionState,
    showWallpaperBackground: Boolean,
    onSearchOnGoogle: (String) -> Unit,
) {
    val type = state.type ?: return
    if (state.status == ExtensionStatus.Idle) return
    val actions = LocalExtensionActions.current
    val cardTopRequester = remember { BringIntoViewRequester() }
    val selectedId = state.selected?.id
    // Results scroll behind the search bar, so the card has to stop below it to be seen.
    val coveredTop = LocalInsetCardBackdrop.current?.contentTopInset() ?: 0.dp
    val coveredTopPx = with(LocalDensity.current) { coveredTop.toPx() }
    val firstId = remember(state.type, state.activeQuery, selectedId == null) { selectedId }
    var hasPicked by remember(state.type, state.activeQuery) { mutableStateOf(false) }
    // A result picked far down the list opens in the card above it, which may be scrolled away. Runs
    // again once its details arrive: with results anchored to the bottom, the taller card grows upward.
    LaunchedEffect(state.type, state.activeQuery, selectedId, state.selected?.hasDetails) {
        if (selectedId == null) return@LaunchedEffect
        if (selectedId != firstId) hasPicked = true
        // Only the top edge, since a long card can be taller than the screen.
        if (hasPicked) cardTopRequester.bringIntoView(Rect(0f, -coveredTopPx, 1f, 1f))
    }
    Column(
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(cardTopRequester),
        verticalArrangement = Arrangement.spacedBy(LocalCardlessStackSpacing.current),
    ) {
        GeminiResultCard(
            showWallpaperBackground = showWallpaperBackground,
            showAttribution = false,
            usedModelId = null,
            toolAttribution =
                ToolAttribution(type.icon(), type.titleRes)
                    // The link at the other end of the footer already says GitHub.
                    .takeIf { state.status == ExtensionStatus.Success && type != ExtensionType.GITHUB },
            // The developer, for the one type without an attribution.
            footerText =
                state.selected?.subtitle.takeIf { state.status == ExtensionStatus.Success && type == ExtensionType.GITHUB },
            footerAction =
                state.selected?.takeIf { state.status == ExtensionStatus.Success }?.let { result ->
                    {
                        InformationCardFooterLink(
                            text = type.siteName,
                            description = stringResource(R.string.extension_view_on, type.siteName),
                            onClick = { actions.openPage(result.pageUrl) },
                        )
                    }
                },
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
    val imageUrl = result.cardImageUrl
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
        result.description?.let { ResultDescription(it) }
    }
}

/** The first lines, with a Read More link that opens the rest in place when there is more. */
@Composable
private fun ResultDescription(description: String) {
    var expanded by rememberSaveable(description) { mutableStateOf(false) }
    var isTruncatable by rememberSaveable(description) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = description,
            modifier = Modifier.fillMaxWidth().animateContentSize(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_DESCRIPTION_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow) isTruncatable = true },
        )
        if (isTruncatable) {
            // Small visual; Compose expands the hit area to the 48dp minimum.
            Text(
                text = stringResource(if (expanded) R.string.extension_read_less else R.string.extension_read_more),
                modifier =
                    Modifier
                        .clip(AppShapes.small)
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .padding(vertical = DesignTokens.SpacingXSmall),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
        val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
        val runtime =
            remember(result.runtimeMinutes, locale) { result.runtimeMinutes?.let { formatRuntime(it, locale) } }
        val pages = result.pageCount?.let { pluralStringResource(R.plurals.extension_page_count, it, it) }
        val rating = result.rating
        if (rating is ExtensionRating.Stars) {
            // Two lines in all, which is as tall as the avatar beside them. The footer names the developer.
            StarsLine(rating, owner = null, language = result.category)
            return@Column
        }
        listOfNotNull(subtitleOf(result.subtitle, result.category), runtime, pages).forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        rating?.let { RatingLabel(it, result.ratingCount) }
    }
}

/** "owner · ★ 12K" in the list or "★ 12K · Kotlin" in the card, in one text so that it wraps like one. */
@Composable
private fun StarsLine(
    stars: ExtensionRating.Stars,
    owner: String?,
    language: String?,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val number = remember(stars, locale) { formatRating(stars, locale) }
    val count = stars.value.roundToInt()
    val spoken =
        listOfNotNull(owner, pluralStringResource(R.plurals.extension_rating_stars, count, count), language)
            .joinToString(", ")
    Text(
        text =
            buildAnnotatedString {
                owner?.let { append("$it · ") }
                appendInlineContent(STAR_ICON_ID)
                append("\u00A0$number")
                language?.let { append(" · $it") }
            },
        inlineContent =
            mapOf(
                STAR_ICON_ID to
                    InlineTextContent(Placeholder(1.2.em, 1.2.em, PlaceholderVerticalAlign.TextCenter)) {
                        Icon(
                            imageVector = MaterialSymbols.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
            ),
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RatingLabel(
    rating: ExtensionRating,
    ratingCount: Int?,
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
    val spokenCount = ratingCount?.let { pluralStringResource(R.plurals.extension_rating_count, it, it) }
    val countText =
        remember(ratingCount, locale) {
            ratingCount?.let { "(${NumberFormat.getIntegerInstance(locale).format(it)})" }
        }
    Row(
        modifier =
            Modifier.clearAndSetSemantics {
                contentDescription = listOfNotNull(spoken, spokenCount).joinToString(", ")
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
    ) {
        Icon(
            imageVector = MaterialSymbols.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        countText?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "2 hr 50 min", "2 hr" or "45 min", in the user's language. */
private fun formatRuntime(
    totalMinutes: Int,
    locale: Locale,
): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    val parts =
        listOfNotNull(
            Measure(hours, MeasureUnit.HOUR).takeIf { hours > 0 },
            Measure(minutes, MeasureUnit.MINUTE).takeIf { minutes > 0 || hours == 0 },
        )
    // Joined with a space: the measure format's own comma reads as a list next to the year.
    val format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
    return parts.joinToString(" ") { format.formatMeasures(it) }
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
    ExpandableResultsCard(
        segmented = true,
        resultCount = results.size,
        isExpanded = false,
        showAllResults = true,
        showExpandControls = false,
        expandedCardMaxHeight = Dp.Infinity,
        hasScrollableContent = false,
        fillExpandedHeight = false,
        showWallpaperBackground = showWallpaperBackground,
        overlayCardColor = LocalOverlayResultCardColor.current,
    ) { contentModifier, _ ->
        Column(
            modifier =
                contentModifier.padding(
                    horizontal = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                    vertical = resultRowsContainerVerticalPadding(DesignTokens.SpacingXSmall),
                ),
        ) {
            results.forEachIndexed { index, result ->
                key(result.id) {
                    ResultSegment(index = index, count = results.size) { OtherResultRow(type, result) }
                    if (index < results.lastIndex) ResultRowDivider(showWallpaperBackground)
                }
            }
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
            )
            val rating = result.rating
            if (rating is ExtensionRating.Stars) {
                StarsLine(rating, owner = result.subtitle, language = null)
            } else {
                subtitleOf(result.subtitle, result.category)?.let { subtitle ->
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
