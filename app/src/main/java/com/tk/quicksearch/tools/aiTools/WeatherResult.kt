package com.tk.quicksearch.tools.aiTools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.WeatherState
import com.tk.quicksearch.search.core.WeatherStatus
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.aiSearch.GeminiResultCard
import com.tk.quicksearch.tools.aiSearch.InformationCardLoadingAnimation
import java.util.Locale

// "Now" plus the next six hours fit across a phone-width card without scrolling.
private const val HOURLY_COLUMNS = 7

@Composable
fun WeatherResult(
    weatherState: WeatherState,
    showWallpaperBackground: Boolean = false,
    onSearchOnGoogle: (String) -> Unit = {},
) {
    if (weatherState.status == WeatherStatus.Idle) return

    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val report = weatherState.report.takeIf { weatherState.status == WeatherStatus.Success }
    val formatter = remember(locale) { WeatherFormatter(context, locale) }
    val outlook = remember(report) { report?.let(::weatherOutlook) }
    val alerts = remember(report) { report?.let(::weatherAlerts).orEmpty() }
    val copyText =
        remember(report, formatter) {
            report?.let { formatter.copyText(it, outlook, alerts) }
        }

    GeminiResultCard(
        showWallpaperBackground = showWallpaperBackground,
        showAttribution = false,
        usedModelId = null,
        copyText = copyText,
        // Open-Meteo data is CC BY 4.0, so the card credits it wherever the data is shown.
        footerText = report?.let { stringResource(R.string.weather_attribution) },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        ) {
            when (weatherState.status) {
                WeatherStatus.Loading -> InformationCardLoadingAnimation()
                WeatherStatus.Success ->
                    if (report != null) WeatherReportContent(report, outlook, alerts, formatter)
                WeatherStatus.Error ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
                    ) {
                        Text(
                            text = weatherState.errorMessage
                                ?: stringResource(R.string.direct_search_error_generic),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                            color = MaterialTheme.colorScheme.error,
                        )
                        weatherState.activeQuery?.takeIf { it.isNotBlank() }?.let { query ->
                            SearchOnGoogleButton(
                                text = stringResource(R.string.dictionary_search_on_google),
                                onClick = { onSearchOnGoogle(query) },
                            )
                        }
                    }
                WeatherStatus.Idle -> Unit
            }
        }
    }
}

@Composable
private fun WeatherReportContent(
    report: WeatherReport,
    outlook: WeatherOutlook?,
    alerts: List<WeatherAlert>,
    formatter: WeatherFormatter,
) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
        Text(
            text = report.locationName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        WeatherCurrentConditions(report, formatter)
        if (outlook != null) {
            Text(
                text = formatter.outlook(outlook),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (alerts.isNotEmpty()) WeatherAlertChips(alerts, report, formatter)
        if (report.hours.isNotEmpty()) {
            WeatherDivider()
            WeatherHourlyStrip(report.hours.take(HOURLY_COLUMNS), formatter)
        }
        if (report.days.size > 1) {
            WeatherDivider()
            WeatherDayRow(report.days[1], index = 1, formatter = formatter, showCondition = true)
            if (report.days.size > 2) WeatherWeekSection(report.days.drop(2), formatter)
        }
    }
}

/** Icon, temperature, condition with feels-like, and today's high and low, on one row. */
@Composable
private fun WeatherCurrentConditions(
    report: WeatherReport,
    formatter: WeatherFormatter,
) {
    val today = report.days.firstOrNull()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
    ) {
        // Decorative: the condition label beside it is read instead.
        Icon(
            imageVector = report.condition.icon(report.isDay),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(CurrentConditionIconSize),
        )
        Text(
            text = formatter.temperature(report.temperature),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Column(modifier = Modifier.weight(1f)) {
            formatter.conditionLabel(report.condition)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            formatter.feelsLike(report)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (today != null) {
            Column(horizontalAlignment = Alignment.End) {
                listOfNotNull(formatter.high(today), formatter.low(today)).forEach {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Status chips for unusual weather. They aren't actions, so they're plain tonal labels. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeatherAlertChips(
    alerts: List<WeatherAlert>,
    report: WeatherReport,
    formatter: WeatherFormatter,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        alerts.forEach { alert ->
            val (container, content) = alert.chipColors()
            Surface(shape = AppShapes.small, color = container, contentColor = content) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = DesignTokens.SpacingSmall,
                        vertical = DesignTokens.SpacingXSmall,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
                ) {
                    Icon(
                        imageVector = alert.icon(),
                        contentDescription = null,
                        modifier = Modifier.size(DesignTokens.ButtonIconSizeExtraSmall),
                    )
                    Text(text = formatter.alert(alert, report), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Equal columns for the current hour and the hours after it; each is read as one sentence. */
@Composable
private fun WeatherHourlyStrip(
    hours: List<WeatherHour>,
    formatter: WeatherFormatter,
) {
    // The chance line only appears when some hour has one; otherwise it leaves a blank gap.
    val showChance = hours.any { (it.precipitationProbabilityPercent ?: 0) > 0 }
    Row(modifier = Modifier.fillMaxWidth()) {
        hours.forEachIndexed { index, hour ->
            val description = formatter.hourDescription(hour, isNow = index == 0)
            Column(
                modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
            ) {
                Text(
                    text = if (index == 0) {
                        stringResource(R.string.calendar_relative_now)
                    } else {
                        formatter.hour(hour.time)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Icon(
                    imageVector = hour.condition.icon(hour.isDay),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(DesignTokens.IconSize),
                )
                Text(
                    text = hour.temperature?.let(formatter::temperature) ?: "–",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                // An empty line keeps the columns level when only some hours have a chance of rain.
                if (showChance) {
                    Text(
                        text = hour.precipitationProbabilityPercent?.takeIf { it > 0 }
                            ?.let(formatter::percent)
                            .orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** The days after tomorrow, collapsed behind a toggle row until the user asks for them. */
@Composable
private fun WeatherWeekSection(
    days: List<WeatherDay>,
    formatter: WeatherFormatter,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "weatherWeekChevron",
    )
    val actionLabel = stringResource(if (expanded) R.string.desc_collapse else R.string.desc_expand)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = DesignTokens.MinTouchTarget)
                .clickable(role = Role.Button, onClickLabel = actionLabel) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pluralStringResource(R.plurals.weather_next_days, days.size, days.size),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = MaterialSymbols.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = rotation },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = AppMotion.defaultSpatial()) + fadeIn(),
            exit = shrinkVertically(animationSpec = AppMotion.defaultSpatial()) + fadeOut(),
        ) {
            Column {
                days.forEachIndexed { offset, day ->
                    WeatherDayRow(day, index = offset + 2, formatter = formatter, showCondition = false)
                }
            }
        }
    }
}

/** One forecast day, read by TalkBack as a single sentence instead of five fragments. */
@Composable
private fun WeatherDayRow(
    day: WeatherDay,
    index: Int,
    formatter: WeatherFormatter,
    showCondition: Boolean,
) {
    val description = formatter.dayDescription(day, index)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.MinTouchTarget)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatter.dayLabel(day.date, index),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showCondition) {
                formatter.conditionLabel(day.condition)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Text(
            text = day.precipitationProbabilityPercent?.takeIf { it > 0 }?.let(formatter::percent).orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = PrecipitationColumnMinWidth),
        )
        Icon(
            imageVector = day.condition.icon(isDay = true),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(DesignTokens.IconSize),
        )
        Text(
            text = formatter.range(day),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = TemperatureRangeMinWidth),
        )
    }
}

@Composable
private fun WeatherDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = DesignTokens.SpacingXSmall),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = AppColors.ContentFaintAlpha),
    )
}

// Between IconSize and IconSizeXLarge: large enough to anchor the row without making it taller.
private val CurrentConditionIconSize = 40.dp

// Fixed minimums keep the precipitation and range columns aligned across days.
private val PrecipitationColumnMinWidth = 40.dp
private val TemperatureRangeMinWidth = 72.dp

/** Rain, snow, and fog use the secondary role; storms, wind, and temperature extremes use tertiary. */
@Composable
private fun WeatherAlert.chipColors(): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val tertiary = scheme.tertiaryContainer to scheme.onTertiaryContainer
    val secondary = scheme.secondaryContainer to scheme.onSecondaryContainer
    return when (this) {
        is WeatherAlert.Precipitation -> if (kind == PrecipitationKind.STORM) tertiary else secondary
        is WeatherAlert.Fog -> secondary
        is WeatherAlert.Wind, is WeatherAlert.Freezing, is WeatherAlert.Heat -> tertiary
    }
}

private fun WeatherAlert.icon(): ImageVector =
    when (this) {
        is WeatherAlert.Precipitation ->
            when (kind) {
                PrecipitationKind.RAIN -> MaterialSymbols.Umbrella
                PrecipitationKind.SNOW -> MaterialSymbols.WeatherSnowy
                PrecipitationKind.STORM -> MaterialSymbols.Thunderstorm
            }
        is WeatherAlert.Wind -> MaterialSymbols.Air
        is WeatherAlert.Freezing -> MaterialSymbols.AcUnit
        is WeatherAlert.Heat -> MaterialSymbols.Thermostat
        is WeatherAlert.Fog -> MaterialSymbols.Foggy
    }

private fun WeatherCondition.icon(isDay: Boolean): ImageVector =
    when (this) {
        WeatherCondition.CLEAR -> if (isDay) MaterialSymbols.Sunny else MaterialSymbols.Bedtime
        WeatherCondition.MAINLY_CLEAR,
        WeatherCondition.PARTLY_CLOUDY,
        -> if (isDay) MaterialSymbols.PartlyCloudyDay else MaterialSymbols.PartlyCloudyNight
        WeatherCondition.OVERCAST, WeatherCondition.UNKNOWN -> MaterialSymbols.Cloud
        WeatherCondition.FOG -> MaterialSymbols.Foggy
        else ->
            when (precipitationKind()) {
                PrecipitationKind.STORM -> MaterialSymbols.Thunderstorm
                PrecipitationKind.SNOW -> MaterialSymbols.WeatherSnowy
                else -> MaterialSymbols.Rainy
            }
    }
