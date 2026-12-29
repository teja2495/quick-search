package com.tk.quicksearch.widgets.weatherWidget

import android.content.Context
import android.content.res.Resources
import android.text.TextPaint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.tools.aiTools.WeatherFormatter
import com.tk.quicksearch.tools.aiTools.WeatherReport
import com.tk.quicksearch.tools.aiTools.icon
import com.tk.quicksearch.tools.aiTools.weatherAlerts
import com.tk.quicksearch.tools.aiTools.weatherOutlook
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetAccent
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import java.util.Locale

internal data class WeatherWidgetHour(
    val label: String,
    val icon: ImageVector,
    val temperature: String,
    /** Null without a chance of rain. */
    val chance: String?,
    val description: String,
)

internal data class WeatherWidgetAlert(
    val icon: ImageVector,
    val label: String,
)

/** A report worded as on the weather card, shared by the placed widget and its preview. */
internal data class WeatherWidgetContent(
    val location: String,
    val icon: ImageVector,
    val temperature: String,
    val condition: String?,
    val feelsLike: String?,
    val high: String?,
    val low: String?,
    /** High and low on one line; null when neither is known. */
    val highLow: String?,
    val outlook: String?,
    val alerts: List<WeatherWidgetAlert>,
    val hours: List<WeatherWidgetHour>,
) {
    /** The place without its state and country, for narrow lines. */
    val shortLocation: String
        get() = location.substringBefore(',')

    val parts: WeatherWidgetParts
        get() =
            WeatherWidgetParts(
                hourCount = hours.size,
                hasChance = hours.take(WeatherWidgetDimens.MAX_HOURS).any { it.chance != null },
                hasCondition = condition != null,
                hasOutlook = outlook != null,
                hasAlerts = alerts.isNotEmpty(),
            )

    /** The line under a wide header's condition: whatever [layout] shows nowhere else. */
    fun secondLine(layout: WeatherWidgetLayout): String? =
        when {
            !layout.showHighLow && highLow != null -> highLow
            !layout.showLocation -> shortLocation
            else -> feelsLike
        }

    /** The alerts whose chips fit side by side in [width]. */
    fun alertsFitting(
        resources: Resources,
        width: Dp,
        textScale: Float,
    ): List<WeatherWidgetAlert> {
        val paint =
            TextPaint().apply {
                textSize = WeatherWidgetDimens.LABEL_FONT_SIZE.value * textScale * resources.configuration.fontScale
            }
        var remaining = width
        return alerts.takeWhile { alert ->
            // Padding on both sides, the icon, and the space after it and after the chip.
            remaining -= paint.measureText(alert.label).dp + WeatherWidgetDimens.ALERT_ICON_SIZE + 20.dp
            val fits = remaining >= 0.dp
            remaining -= WeatherWidgetDimens.ALERT_SPACING
            fits
        }
    }
}

internal fun weatherWidgetContent(
    context: Context,
    report: WeatherReport,
): WeatherWidgetContent {
    val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
    val formatter = WeatherFormatter(context, locale)
    val today = report.days.firstOrNull()
    val hasRange = today != null && (today.maxTemperature != null || today.minTemperature != null)
    return WeatherWidgetContent(
        location = report.locationName,
        icon = report.condition.icon(report.isDay),
        temperature = formatter.temperature(report.temperature),
        condition = formatter.conditionLabel(report.condition),
        feelsLike = formatter.feelsLike(report),
        high = today?.let(formatter::high),
        low = today?.let(formatter::low),
        highLow = today?.takeIf { hasRange }?.let(formatter::range),
        outlook = weatherOutlook(report)?.let(formatter::outlook),
        alerts = weatherAlerts(report).map { WeatherWidgetAlert(it.icon(), formatter.alert(it, report)) },
        hours =
            report.hours.mapIndexed { index, hour ->
                WeatherWidgetHour(
                    label =
                        if (index == 0) {
                            context.getString(R.string.calendar_relative_now)
                        } else {
                            formatter.hour(hour.time)
                        },
                    icon = hour.condition.icon(hour.isDay),
                    temperature = hour.temperature?.let(formatter::temperature) ?: "–",
                    chance = hour.precipitationProbabilityPercent?.takeIf { it > 0 }?.let(formatter::percent),
                    description = formatter.hourDescription(hour, isNow = index == 0),
                )
            },
    )
}

/** The room for the temperature beside the icon in a compact header. */
internal fun WeatherWidgetLayout.compactTemperatureWidth(): Dp =
    contentWidth - headerStyle.iconSize - WeatherWidgetDimens.COMPACT_ICON_SPACING

/**
 * The main icon and rain chances use the app's accent, as the card does. With a chosen black or white
 * text color, or no accent to read, they match the text.
 */
internal fun weatherWidgetAccent(
    context: Context,
    accent: WidgetAccent?,
    style: WidgetPreferences,
    colors: NoteWidgetColors,
): Color =
    if (accent == null || style.textIconColorOverride != TextIconColorOverride.THEME) {
        colors.title
    } else {
        accent.color(context, onDarkBackground = colors.title.luminance() > 0.5f)
    }
