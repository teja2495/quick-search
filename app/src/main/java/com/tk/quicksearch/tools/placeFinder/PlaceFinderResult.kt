package com.tk.quicksearch.tools.placeFinder

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import com.tk.quicksearch.shared.ui.components.StackedTonalButton
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.aiTools.SearchOnGoogleButton
import com.tk.quicksearch.tools.quickAnswer.GeminiResultCard
import com.tk.quicksearch.tools.quickAnswer.InformationCardLoadingAnimation
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Material 3 card: headline, supporting text, detail tiles, then the place's actions along the bottom. */
@Composable
fun PlaceFinderResult(
    state: PlaceFinderState,
    showWallpaperBackground: Boolean = false,
    onGeminiModelInfoClick: () -> Unit = {},
    onOpenQuickAnswerConfigure: () -> Unit = {},
    onSearchOnGoogle: (String) -> Unit = {},
) {
    if (state.status == PlaceFinderStatus.Idle) return
    val place = state.place.takeIf { state.status == PlaceFinderStatus.Success }

    GeminiResultCard(
        showWallpaperBackground = showWallpaperBackground,
        showAttribution = place?.llmProviderId != null,
        usedModelId = place?.usedModelId,
        llmProviderId = place?.llmProviderId ?: QuickAnswerLlmProviderId.GEMINI,
        isAttributionClickable = true,
        onGeminiModelInfoClick = onGeminiModelInfoClick,
        onOpenQuickAnswerConfigure = onOpenQuickAnswerConfigure,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            when (state.status) {
                PlaceFinderStatus.Loading -> InformationCardLoadingAnimation()
                PlaceFinderStatus.Success -> if (place != null) PlaceContent(place)
                PlaceFinderStatus.Error -> PlaceError(state, onSearchOnGoogle)
                PlaceFinderStatus.Idle -> Unit
            }
        }
    }
}

@Composable
private fun PlaceContent(place: PlaceDetails) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall)) {
        Text(
            text = place.name,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        place.tagline?.let { tagline ->
            Text(
                text = tagline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (place.rating != null || place.address != null || place.hoursToday != null) PlaceTiles(place)
    if (!place.usedWebSearch) {
        Text(
            text = stringResource(R.string.place_finder_without_web_search),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    PlaceButtons(place)
}

/** Rating beside today's hours with the address below, or beside the address when the hours are unknown. */
@Composable
private fun PlaceTiles(place: PlaceDetails) {
    val hours = place.hoursToday
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
        if (place.rating != null || hours != null) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
            ) {
                val isAlone = hours == null && place.address == null
                place.rating?.let { RatingTile(it, if (isAlone) Modifier.weight(1f) else Modifier) }
                if (hours != null) {
                    HoursTile(hours, place.nextOpen, Modifier.weight(1f).fillMaxHeight())
                } else if (place.address != null) {
                    AddressTile(place.address, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        if (place.address != null && (hours != null || place.rating == null)) {
            AddressTile(place.address, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun RatingTile(
    rating: Double,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val formatted = remember(rating, locale) { formatRating(rating, locale) }
    val ratingDescription = stringResource(R.string.place_finder_rating_description, formatted)
    PlaceTile(
        modifier = modifier.fillMaxHeight().clearAndSetSemantics { contentDescription = ratingDescription },
    ) {
        PlaceTileIcon(MaterialSymbols.Star)
        Text(
            text = formatted,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Today's hours, one line for each stretch the place is open, or when it next opens if closed today. */
@Composable
private fun HoursTile(
    hours: List<OpenHours>,
    nextOpen: LocalDateTime?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val is24Hour = DateFormat.is24HourFormat(context)
    val text =
        when {
            hours.isEmpty() -> {
                val closed = stringResource(R.string.place_finder_closed_today)
                if (nextOpen == null) {
                    closed
                } else {
                    val (time, day) =
                        remember(nextOpen, locale, is24Hour) { formatNextOpen(nextOpen, locale, is24Hour) }
                    "$closed\n${stringResource(R.string.place_finder_opens_next, time, day)}"
                }
            }
            hours.any { it.isAllDay } -> stringResource(R.string.place_finder_open_24_hours)
            else -> remember(hours, locale, is24Hour) { formatHours(hours, locale, is24Hour) }
        }
    PlaceTile(modifier = modifier.semantics(mergeDescendants = true) {}) {
        PlaceTileIcon(MaterialSymbols.Schedule, stringResource(R.string.place_finder_hours_today))
        PlaceTileText(text)
    }
}

@Composable
private fun AddressTile(
    address: String,
    modifier: Modifier = Modifier,
) {
    PlaceTile(modifier = modifier) {
        PlaceTileIcon(MaterialSymbols.LocationOn)
        PlaceTileText(address)
    }
}

@Composable
private fun PlaceTileText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** One detail with its icon, on the same faint tint as the card's footer. */
@Composable
private fun PlaceTile(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            modifier
                .clip(AppShapes.medium)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.TintFaintAlpha))
                .padding(horizontal = DesignTokens.SpacingMedium, vertical = DesignTokens.SpacingSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        content = content,
    )
}

@Composable
private fun PlaceTileIcon(
    icon: ImageVector,
    contentDescription: String? = null,
) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall),
    )
}

private class PlaceButton(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/** Two actions sit side by side as pills; with Website as a third, icons move above the labels to make room. */
@Composable
private fun PlaceButtons(place: PlaceDetails) {
    val actions = LocalPlaceFinderActions.current
    val buttons =
        listOfNotNull(
            place.phone?.let { phone ->
                PlaceButton(R.string.contact_method_call_label, MaterialSymbols.Call) { actions.call(phone) }
            },
            PlaceButton(R.string.place_finder_directions, MaterialSymbols.Directions) { actions.startNavigation(place) },
            place.websiteUrl?.let { url ->
                PlaceButton(R.string.place_finder_website, MaterialSymbols.Language) { actions.openWebsite(url) }
            },
        )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        buttons.forEach { button ->
            val label = stringResource(button.labelRes)
            val modifier = Modifier.weight(1f)
            if (buttons.size > 2) {
                StackedTonalButton(label, button.onClick, button.icon, modifier, AppButtonTone.Secondary)
            } else {
                TonalButton(label, button.onClick, modifier, button.icon, tone = AppButtonTone.Secondary)
            }
        }
    }
}

@Composable
private fun PlaceError(
    state: PlaceFinderState,
    onSearchOnGoogle: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        Text(
            text = state.errorMessage ?: stringResource(R.string.quick_answer_error_generic),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
            color = MaterialTheme.colorScheme.error,
        )
        state.activeQuery?.takeIf { it.isNotBlank() }?.let { query ->
            SearchOnGoogleButton(
                text = stringResource(R.string.dictionary_search_on_google),
                onClick = { onSearchOnGoogle(query) },
            )
        }
    }
}

private fun formatRating(
    rating: Double,
    locale: Locale,
): String =
    NumberFormat
        .getNumberInstance(locale)
        .apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }.format(rating)

private fun formatHours(
    hours: List<OpenHours>,
    locale: Locale,
    is24Hour: Boolean,
): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hma")
    val formatter = DateTimeFormatter.ofPattern(pattern, locale)
    return hours.joinToString("\n") { "${it.open.format(formatter)} – ${it.close.format(formatter)}" }
}

/** The time, without minutes on the hour ("9 AM"), and the weekday, or the date when a week or more away. */
private fun formatNextOpen(
    nextOpen: LocalDateTime,
    locale: Locale,
    is24Hour: Boolean,
): Pair<String, String> {
    val timeSkeleton =
        when {
            is24Hour -> "Hm"
            nextOpen.minute == 0 -> "ha"
            else -> "hma"
        }
    val isWithinWeek = ChronoUnit.DAYS.between(LocalDate.now(), nextOpen.toLocalDate()) < 7
    val dayPattern = if (isWithinWeek) "EEE" else DateFormat.getBestDateTimePattern(locale, "MMMd")
    val timePattern = DateFormat.getBestDateTimePattern(locale, timeSkeleton)
    return nextOpen.format(DateTimeFormatter.ofPattern(timePattern, locale)) to
        nextOpen.format(DateTimeFormatter.ofPattern(dayPattern, locale))
}
