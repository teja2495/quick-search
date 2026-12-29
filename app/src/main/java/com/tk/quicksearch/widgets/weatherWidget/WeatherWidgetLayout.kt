package com.tk.quicksearch.widgets.weatherWidget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp

internal object WeatherWidgetDimens {
    /** Tallest it can be made on Quick Search's Home: three launcher rows, where everything fits. */
    val HOME_MAX_HEIGHT = 340.dp

    val CONTENT_PADDING = 16.dp
    val SMALL_CONTENT_PADDING = 12.dp
    val SECTION_GAP = 8.dp
    val MAX_SECTION_GAP = 20.dp

    /** Height that must be left over before another section joins the header and the hourly strip. */
    val EXTRA_SECTION_ROOM = 24.dp
    val ICON_SPACING = 12.dp
    val COMPACT_ICON_SPACING = 8.dp
    val LOCATION_GAP = 4.dp
    val MAX_LOCATION_GAP = 10.dp
    val HOUR_ICON_SIZE = 22.dp
    val HOUR_SPACING = 4.dp
    val ALERT_ICON_SIZE = 16.dp
    val ALERT_SPACING = 8.dp
    val ALERT_CORNER_RADIUS = 8.dp
    val MINI_ICON_SIZE = 28.dp

    val TITLE_FONT_SIZE = 16.sp
    val BODY_FONT_SIZE = 14.sp
    val LABEL_FONT_SIZE = 12.sp
    val ATTRIBUTION_FONT_SIZE = 11.sp
    val MINI_TEMPERATURE_FONT_SIZE = 22.sp

    // Line heights at normal text size, for working out what fits.
    val TITLE_HEIGHT = 23.dp
    val BODY_HEIGHT = 20.dp
    val LABEL_HEIGHT = 17.dp
    val ATTRIBUTION_HEIGHT = 16.dp
    val MINI_TEMPERATURE_HEIGHT = 28.dp

    /** An alert chip's padding above and below its label. */
    val ALERT_VERTICAL_PADDING = 4.dp

    /** Narrower widgets, one launcher column wide, only show the icon over the temperature. */
    val COMPACT_MIN_WIDTH = 110.dp

    /** Narrower widgets put the condition under the temperature instead of beside it. */
    val WIDE_MIN_WIDTH = 240.dp

    /** High and low only get their own column in widgets at least this wide. */
    val HIGH_LOW_MIN_WIDTH = 300.dp

    /** Shorter widgets, one launcher row high, use the smaller padding. */
    val REGULAR_PADDING_MIN_HEIGHT = 100.dp

    val HOUR_MIN_WIDTH = 42.dp
    const val MIN_HOURS = 3
    const val MAX_HOURS = 8
}

/** The current conditions' icon and temperature; [height] fits both at normal text size. */
internal enum class WeatherWidgetHeaderStyle(
    val iconSize: Dp,
    val temperatureFontSize: TextUnit,
    val height: Dp,
) {
    SMALL(iconSize = 32.dp, temperatureFontSize = 28.sp, height = 36.dp),
    MEDIUM(iconSize = 40.dp, temperatureFontSize = 36.sp, height = 45.dp),
    LARGE(iconSize = 56.dp, temperatureFontSize = 48.sp, height = 60.dp),
}

internal enum class WeatherWidgetArrangement {
    /** Icon over temperature. */
    MINI,

    /** Icon and temperature with everything else under them. */
    COMPACT,

    /** The weather card's row: icon, temperature, condition, then high and low. */
    WIDE,
}

/** Which optional parts the forecast has to show. */
internal data class WeatherWidgetParts(
    val hourCount: Int,
    val hasChance: Boolean,
    val hasCondition: Boolean = true,
    val hasOutlook: Boolean,
    val hasAlerts: Boolean,
)

/** What a Weather widget shows at one size. */
internal data class WeatherWidgetLayout(
    val arrangement: WeatherWidgetArrangement,
    val padding: Dp,
    val headerStyle: WeatherWidgetHeaderStyle,
    /** The current conditions' icon; off only in the smallest widget. */
    val showIcon: Boolean = true,
    /** The place on its own line; without it, a wide header has it under the condition. */
    val showLocation: Boolean = false,
    val showCondition: Boolean = false,
    /** Today's high and low: a column in a wide header, otherwise on one line. */
    val showHighLow: Boolean = false,
    val showOutlook: Boolean = false,
    val showAlerts: Boolean = false,
    /** Zero hides the hourly strip. */
    val hourCount: Int = 0,
    val showHourChance: Boolean = false,
    val showAttribution: Boolean = false,
    /** Between the place and the header under it. */
    val locationGap: Dp = WeatherWidgetDimens.LOCATION_GAP,
    val sectionGap: Dp = WeatherWidgetDimens.SECTION_GAP,
    val contentWidth: Dp,
)

/** Hands out a widget's spare height, first come first served. */
private class HeightBudget(var remaining: Dp) {
    fun take(height: Dp): Boolean {
        if (remaining < height) return false
        remaining -= height
        return true
    }

    /** Takes [height] only if [room] would still be left. */
    fun takeLeaving(
        height: Dp,
        room: Dp,
    ): Boolean = remaining >= height + room && take(height)
}

/**
 * Picks the arrangement from the width, then adds parts in order of importance while the height
 * lasts. [textScale] includes the system font scale.
 */
internal fun resolveWeatherWidgetLayout(
    width: Dp,
    height: Dp,
    textScale: Float,
    parts: WeatherWidgetParts,
): WeatherWidgetLayout {
    // Larger text needs a wider widget for the same arrangement, up to a point.
    val widthScale = textScale.coerceIn(1f, 1.3f)
    val arrangement =
        when {
            width < WeatherWidgetDimens.COMPACT_MIN_WIDTH -> WeatherWidgetArrangement.MINI
            width < WeatherWidgetDimens.WIDE_MIN_WIDTH * widthScale -> WeatherWidgetArrangement.COMPACT
            else -> WeatherWidgetArrangement.WIDE
        }
    val padding =
        if (arrangement == WeatherWidgetArrangement.MINI || height < WeatherWidgetDimens.REGULAR_PADDING_MIN_HEIGHT) {
            WeatherWidgetDimens.SMALL_CONTENT_PADDING
        } else {
            WeatherWidgetDimens.CONTENT_PADDING
        }
    val contentWidth = (width - padding * 2).coerceAtLeast(0.dp)
    val contentHeight = (height - padding * 2).coerceAtLeast(0.dp)
    return when (arrangement) {
        WeatherWidgetArrangement.MINI -> miniLayout(padding, contentWidth, contentHeight, textScale)
        WeatherWidgetArrangement.COMPACT -> compactLayout(padding, contentWidth, contentHeight, textScale, parts)
        WeatherWidgetArrangement.WIDE ->
            wideLayout(
                padding = padding,
                contentWidth = contentWidth,
                contentHeight = contentHeight,
                textScale = textScale,
                parts = parts,
                hasHighLowColumn = width >= WeatherWidgetDimens.HIGH_LOW_MIN_WIDTH * widthScale,
            )
    }
}

private fun miniLayout(
    padding: Dp,
    contentWidth: Dp,
    contentHeight: Dp,
    textScale: Float,
): WeatherWidgetLayout {
    val budget = HeightBudget(contentHeight - WeatherWidgetDimens.MINI_TEMPERATURE_HEIGHT * textScale)
    return WeatherWidgetLayout(
        arrangement = WeatherWidgetArrangement.MINI,
        padding = padding,
        headerStyle = WeatherWidgetHeaderStyle.SMALL,
        showIcon = budget.take(WeatherWidgetDimens.MINI_ICON_SIZE),
        showHighLow = budget.take(WeatherWidgetDimens.LABEL_HEIGHT * textScale),
        contentWidth = contentWidth,
    )
}

private fun compactLayout(
    padding: Dp,
    contentWidth: Dp,
    contentHeight: Dp,
    textScale: Float,
    parts: WeatherWidgetParts,
): WeatherWidgetLayout {
    val conditionHeight = if (parts.hasCondition) WeatherWidgetDimens.TITLE_HEIGHT * textScale else 0.dp
    val baseStyle =
        if (contentHeight >= WeatherWidgetHeaderStyle.MEDIUM.scaledHeight(textScale) + conditionHeight) {
            WeatherWidgetHeaderStyle.MEDIUM
        } else {
            WeatherWidgetHeaderStyle.SMALL
        }
    val budget = HeightBudget(contentHeight - baseStyle.scaledHeight(textScale))
    val showCondition = parts.hasCondition && budget.take(conditionHeight)
    val showHighLow = budget.take(WeatherWidgetDimens.BODY_HEIGHT * textScale)
    val showLocation = budget.take(WeatherWidgetDimens.BODY_HEIGHT * textScale + WeatherWidgetDimens.LOCATION_GAP)
    val hours = takeHours(budget, contentWidth, textScale, parts)
    val showOutlook = parts.hasOutlook && budget.takeLeaving(outlookHeight(textScale, lines = 2), extraSectionRoom(hours))
    val isLarge = takeLargeHeader(budget, baseStyle, textScale)
    val locationGap = takeLocationGap(budget, showLocation)
    val sections = 1 + (if (showOutlook) 1 else 0) + (if (hours.count > 0) 1 else 0)
    return WeatherWidgetLayout(
        arrangement = WeatherWidgetArrangement.COMPACT,
        padding = padding,
        headerStyle = if (isLarge) WeatherWidgetHeaderStyle.LARGE else baseStyle,
        showLocation = showLocation,
        showCondition = showCondition,
        showHighLow = showHighLow,
        showOutlook = showOutlook,
        hourCount = hours.count,
        showHourChance = hours.showChance,
        locationGap = locationGap,
        sectionGap = sectionGap(budget.remaining, sections),
        contentWidth = contentWidth,
    )
}

private fun wideLayout(
    padding: Dp,
    contentWidth: Dp,
    contentHeight: Dp,
    textScale: Float,
    parts: WeatherWidgetParts,
    hasHighLowColumn: Boolean,
): WeatherWidgetLayout {
    // The condition and the line under it sit beside the temperature.
    val labelsHeight = (WeatherWidgetDimens.TITLE_HEIGHT + WeatherWidgetDimens.BODY_HEIGHT) * textScale
    val headerHeight = max(WeatherWidgetHeaderStyle.MEDIUM.scaledHeight(textScale), labelsHeight)
    val baseStyle =
        if (contentHeight >= headerHeight) WeatherWidgetHeaderStyle.MEDIUM else WeatherWidgetHeaderStyle.SMALL
    val budget = HeightBudget(contentHeight - headerHeight)
    val hours = takeHours(budget, contentWidth, textScale, parts)
    val showLocation = budget.take(WeatherWidgetDimens.BODY_HEIGHT * textScale + WeatherWidgetDimens.LOCATION_GAP)
    val isLarge = takeLargeHeader(budget, baseStyle, textScale)
    // Squeezed in above the hourly strip, these look like part of it, and it covers the same hours.
    val room = extraSectionRoom(hours)
    val showOutlook = parts.hasOutlook && budget.takeLeaving(outlookHeight(textScale, lines = 1), room)
    val showAlerts =
        parts.hasAlerts &&
            budget.takeLeaving(
                WeatherWidgetDimens.LABEL_HEIGHT * textScale +
                    WeatherWidgetDimens.ALERT_VERTICAL_PADDING * 2 + WeatherWidgetDimens.SECTION_GAP,
                room,
            )
    val showAttribution =
        budget.takeLeaving(WeatherWidgetDimens.ATTRIBUTION_HEIGHT * textScale + WeatherWidgetDimens.SECTION_GAP, room)
    val locationGap = takeLocationGap(budget, showLocation)
    val sections = 1 + listOf(hours.count > 0, showOutlook, showAlerts, showAttribution).count { it }
    return WeatherWidgetLayout(
        arrangement = WeatherWidgetArrangement.WIDE,
        padding = padding,
        headerStyle = if (isLarge) WeatherWidgetHeaderStyle.LARGE else baseStyle,
        showLocation = showLocation,
        showCondition = parts.hasCondition,
        showHighLow = hasHighLowColumn,
        showOutlook = showOutlook,
        showAlerts = showAlerts,
        hourCount = hours.count,
        showHourChance = hours.showChance,
        showAttribution = showAttribution,
        locationGap = locationGap,
        sectionGap = sectionGap(budget.remaining, sections),
        contentWidth = contentWidth,
    )
}

private class HourStrip(
    val count: Int,
    val showChance: Boolean,
)

/** As many hours as fit side by side; the chance of rain is dropped before the whole strip is. */
private fun takeHours(
    budget: HeightBudget,
    contentWidth: Dp,
    textScale: Float,
    parts: WeatherWidgetParts,
): HourStrip {
    val columns =
        (contentWidth / (WeatherWidgetDimens.HOUR_MIN_WIDTH * textScale.coerceAtLeast(1f)))
            .toInt()
            .coerceAtMost(minOf(WeatherWidgetDimens.MAX_HOURS, parts.hourCount))
    if (columns < WeatherWidgetDimens.MIN_HOURS) return HourStrip(count = 0, showChance = false)
    val height =
        WeatherWidgetDimens.SECTION_GAP + WeatherWidgetDimens.HOUR_ICON_SIZE + WeatherWidgetDimens.HOUR_SPACING * 2 +
            (WeatherWidgetDimens.LABEL_HEIGHT + WeatherWidgetDimens.BODY_HEIGHT) * textScale
    if (parts.hasChance && budget.take(height + WeatherWidgetDimens.LABEL_HEIGHT * textScale)) {
        return HourStrip(columns, showChance = true)
    }
    return HourStrip(count = if (budget.take(height)) columns else 0, showChance = false)
}

private fun takeLargeHeader(
    budget: HeightBudget,
    baseStyle: WeatherWidgetHeaderStyle,
    textScale: Float,
): Boolean =
    baseStyle == WeatherWidgetHeaderStyle.MEDIUM &&
        budget.take(
            WeatherWidgetHeaderStyle.LARGE.scaledHeight(textScale) - baseStyle.scaledHeight(textScale),
        )

private fun extraSectionRoom(hours: HourStrip): Dp =
    if (hours.count > 0) WeatherWidgetDimens.EXTRA_SECTION_ROOM else 0.dp

private fun outlookHeight(
    textScale: Float,
    lines: Int,
): Dp = WeatherWidgetDimens.BODY_HEIGHT * textScale * lines + WeatherWidgetDimens.SECTION_GAP

/** Icons don't grow with the text, so a header is as tall as the larger of the two. */
private fun WeatherWidgetHeaderStyle.scaledHeight(textScale: Float): Dp = max(iconSize, height * textScale)

/** The place gets leftover height before the sections do, so it doesn't crowd the header. */
private fun takeLocationGap(
    budget: HeightBudget,
    showLocation: Boolean,
): Dp {
    if (!showLocation) return WeatherWidgetDimens.LOCATION_GAP
    val extra =
        budget.remaining.coerceIn(0.dp, WeatherWidgetDimens.MAX_LOCATION_GAP - WeatherWidgetDimens.LOCATION_GAP)
    budget.take(extra)
    return WeatherWidgetDimens.LOCATION_GAP + extra
}

/** Spreads leftover height between the sections. */
private fun sectionGap(
    remaining: Dp,
    sections: Int,
): Dp =
    (WeatherWidgetDimens.SECTION_GAP + remaining.coerceAtLeast(0.dp) / sections)
        .coerceAtMost(WeatherWidgetDimens.MAX_SECTION_GAP)
