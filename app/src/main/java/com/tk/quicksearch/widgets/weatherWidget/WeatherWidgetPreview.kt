package com.tk.quicksearch.widgets.weatherWidget

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.tools.aiTools.WeatherCondition
import com.tk.quicksearch.tools.aiTools.WeatherDay
import com.tk.quicksearch.tools.aiTools.WeatherHour
import com.tk.quicksearch.tools.aiTools.WeatherReport
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import com.tk.quicksearch.widgets.utils.LocalWidgetAccent
import java.time.LocalDate

private val PreviewWallpaperPadding = 16.dp

/**
 * Settings-screen preview of [WeatherWidget] at its default height, over the wallpaper. Shows the
 * chosen place's weather, or a made-up day until [report] is known.
 */
@Composable
internal fun WeatherWidgetPreview(
    config: WeatherWidgetConfig,
    report: WeatherReport?,
    wallpaperBitmap: ImageBitmap?,
) {
    val context = LocalContext.current
    val sampleLocation = stringResource(R.string.settings_shortcut_location)
    val content =
        remember(context, report, sampleLocation, config.temperatureUnit) {
            weatherWidgetContent(
                context,
                (report ?: sampleWeatherReport(sampleLocation)).inUnit(config.temperatureUnit),
            )
        }
    val style = config.style
    val colors = NoteWidgetColors.forWidget(style, isSystemDark = isSystemInDarkTheme(), context)
    val accent = weatherWidgetAccent(context, LocalWidgetAccent.current, style, colors)
    // Launchers draw the widget at the system font scale only, so the preview drops the app's multiplier.
    val density = LocalDensity.current
    val widgetDensity = Density(density.density, LocalConfiguration.current.fontScale)
    val shape = RoundedCornerShape(style.borderRadiusDp.dp)

    Box(
        modifier = Modifier.fillMaxWidth().clip(AppShapes.large),
        contentAlignment = Alignment.Center,
    ) {
        // Drawn behind at the card's size, so the preview is only as tall as its content.
        wallpaperBitmap?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        CompositionLocalProvider(LocalDensity provides widgetDensity) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .padding(PreviewWallpaperPadding)
                        .fillMaxWidth()
                        .height(DEFAULT_HEIGHT_DP.dp)
                        .clip(shape)
                        .background(colors.background, shape),
            ) {
                val layout =
                    resolveWeatherWidgetLayout(
                        width = maxWidth,
                        height = maxHeight,
                        textScale = style.textScale * widgetDensity.fontScale,
                        parts = content.parts,
                    )
                PreviewWeather(content, layout, colors, accent, style.textScale)
            }
        }
    }
}

/** Mirrors [WeatherWidget]'s sections; the preview is always wide enough for more than the mini one. */
@Composable
private fun PreviewWeather(
    content: WeatherWidgetContent,
    layout: WeatherWidgetLayout,
    colors: NoteWidgetColors,
    accent: Color,
    textScale: Float,
) {
    val isWide = layout.arrangement == WeatherWidgetArrangement.WIDE
    val bodySize = WeatherWidgetDimens.BODY_FONT_SIZE * textScale
    val sectionModifier = Modifier.fillMaxWidth().padding(top = layout.sectionGap)
    Column(
        modifier = Modifier.fillMaxSize().padding(layout.padding),
        verticalArrangement = Arrangement.Center,
    ) {
        if (layout.showLocation) {
            PreviewLabel(
                if (isWide) content.location else content.shortLocation,
                bodySize,
                colors.body,
                modifier = Modifier.padding(bottom = layout.locationGap),
            )
        }
        if (isWide) {
            PreviewWideHeader(content, layout, colors, accent, textScale)
        } else {
            PreviewCompactHeader(content, layout, colors, accent, textScale)
        }
        if (layout.showOutlook && content.outlook != null) {
            PreviewLabel(
                content.outlook,
                bodySize,
                colors.title,
                maxLines = if (isWide) 1 else 2,
                modifier = sectionModifier,
            )
        }
        if (layout.showAlerts) PreviewAlerts(content, layout, colors, textScale, sectionModifier)
        if (layout.hourCount > 0) PreviewHours(content, layout, colors, accent, textScale, sectionModifier)
        if (layout.showAttribution) {
            PreviewLabel(
                stringResource(R.string.weather_attribution),
                WeatherWidgetDimens.ATTRIBUTION_FONT_SIZE * textScale,
                colors.body,
                modifier = sectionModifier,
            )
        }
    }
}

@Composable
private fun PreviewWideHeader(
    content: WeatherWidgetContent,
    layout: WeatherWidgetLayout,
    colors: NoteWidgetColors,
    accent: Color,
    textScale: Float,
) {
    val bodySize = WeatherWidgetDimens.BODY_FONT_SIZE * textScale
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WeatherWidgetDimens.ICON_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PreviewIcon(content.icon, layout.headerStyle.iconSize, accent)
        PreviewLabel(content.temperature, layout.headerStyle.temperatureFontSize * textScale, colors.title)
        Column(modifier = Modifier.weight(1f)) {
            content.condition?.let {
                PreviewLabel(it, WeatherWidgetDimens.TITLE_FONT_SIZE * textScale, colors.title, FontWeight.Medium)
            }
            content.secondLine(layout)?.let { PreviewLabel(it, bodySize, colors.body) }
        }
        if (layout.showHighLow) {
            Column(horizontalAlignment = Alignment.End) {
                content.high?.let { PreviewLabel(it, bodySize, colors.body) }
                content.low?.let { PreviewLabel(it, bodySize, colors.body) }
            }
        }
    }
}

@Composable
private fun PreviewCompactHeader(
    content: WeatherWidgetContent,
    layout: WeatherWidgetLayout,
    colors: NoteWidgetColors,
    accent: Color,
    textScale: Float,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(WeatherWidgetDimens.COMPACT_ICON_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PreviewIcon(content.icon, layout.headerStyle.iconSize, accent)
        PreviewLabel(content.temperature, layout.headerStyle.temperatureFontSize * textScale, colors.title)
    }
    if (layout.showCondition && content.condition != null) {
        PreviewLabel(
            content.condition,
            WeatherWidgetDimens.TITLE_FONT_SIZE * textScale,
            colors.title,
            FontWeight.Medium,
        )
    }
    if (layout.showHighLow && content.highLow != null) {
        PreviewLabel(content.highLow, WeatherWidgetDimens.BODY_FONT_SIZE * textScale, colors.body)
    }
}

@Composable
private fun PreviewAlerts(
    content: WeatherWidgetContent,
    layout: WeatherWidgetLayout,
    colors: NoteWidgetColors,
    textScale: Float,
    modifier: Modifier,
) {
    val resources = LocalContext.current.resources
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(WeatherWidgetDimens.ALERT_SPACING)) {
        content.alertsFitting(resources, layout.contentWidth, textScale).forEach { alert ->
            Row(
                modifier =
                    Modifier
                        .background(
                            colors.title.copy(alpha = ALERT_CHIP_ALPHA),
                            RoundedCornerShape(WeatherWidgetDimens.ALERT_CORNER_RADIUS),
                        ).padding(horizontal = 8.dp, vertical = WeatherWidgetDimens.ALERT_VERTICAL_PADDING),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PreviewIcon(alert.icon, WeatherWidgetDimens.ALERT_ICON_SIZE, colors.title)
                PreviewLabel(alert.label, WeatherWidgetDimens.LABEL_FONT_SIZE * textScale, colors.title)
            }
        }
    }
}

@Composable
private fun PreviewHours(
    content: WeatherWidgetContent,
    layout: WeatherWidgetLayout,
    colors: NoteWidgetColors,
    accent: Color,
    textScale: Float,
    modifier: Modifier,
) {
    val labelSize = WeatherWidgetDimens.LABEL_FONT_SIZE * textScale
    Row(modifier = modifier) {
        content.hours.take(layout.hourCount).forEach { hour ->
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                PreviewLabel(hour.label, labelSize, colors.body)
                Spacer(modifier = Modifier.height(WeatherWidgetDimens.HOUR_SPACING))
                PreviewIcon(hour.icon, WeatherWidgetDimens.HOUR_ICON_SIZE, colors.body)
                Spacer(modifier = Modifier.height(WeatherWidgetDimens.HOUR_SPACING))
                PreviewLabel(hour.temperature, WeatherWidgetDimens.BODY_FONT_SIZE * textScale, colors.title)
                if (layout.showHourChance) PreviewLabel(hour.chance.orEmpty(), labelSize, accent)
            }
        }
    }
}

@Composable
private fun PreviewIcon(
    icon: ImageVector,
    size: Dp,
    color: Color,
) {
    Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(size))
}

@Composable
private fun PreviewLabel(
    text: String,
    fontSize: TextUnit,
    color: Color,
    fontWeight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = TextStyle(color = color, fontSize = fontSize, fontWeight = fontWeight),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** A mild afternoon that ends in rain, to show the design before there is a forecast. */
private fun sampleWeatherReport(location: String): WeatherReport {
    val date = LocalDate.now()
    val hours =
        listOf(21.0, 22.0, 22.0, 21.0, 20.0, 19.0, 18.0, 17.0).mapIndexed { index, temperature ->
            WeatherHour(
                time = date.atTime(SAMPLE_START_HOUR + index, 0),
                condition = if (index < SAMPLE_RAIN_INDEX) WeatherCondition.PARTLY_CLOUDY else WeatherCondition.RAIN,
                temperature = temperature,
                precipitationProbabilityPercent = if (index < SAMPLE_RAIN_INDEX) 0 else 70,
                windGusts = null,
                isDay = true,
            )
        }
    return WeatherReport(
        locationName = location,
        temperature = 21.0,
        apparentTemperature = 20.0,
        windSpeed = null,
        windGusts = null,
        condition = WeatherCondition.PARTLY_CLOUDY,
        isDay = true,
        hours = hours,
        days =
            listOf(
                WeatherDay(
                    date = date,
                    condition = WeatherCondition.RAIN,
                    maxTemperature = 22.0,
                    minTemperature = 14.0,
                    precipitationProbabilityPercent = 70,
                ),
            ),
        temperatureUnit = WeatherTemperatureUnit.CELSIUS,
        windSpeedUnit = WeatherWindSpeedUnit.KILOMETERS_PER_HOUR,
    )
}

private const val SAMPLE_START_HOUR = 12
private const val SAMPLE_RAIN_INDEX = 4
