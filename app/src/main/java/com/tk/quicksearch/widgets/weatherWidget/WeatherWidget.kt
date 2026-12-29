package com.tk.quicksearch.widgets.weatherWidget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.tools.aiTools.weatherLocationLabel
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetActionActivity
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetIcons
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetTap
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetTapType
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import com.tk.quicksearch.widgets.screenTimeWidget.fitTotalFontSize
import com.tk.quicksearch.widgets.utils.WidgetAccent
import com.tk.quicksearch.widgets.utils.WidgetBitmapUtils
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import kotlin.math.roundToInt

/** Default size (4 columns by 2 launcher rows) used until the host reports the placed widget's size. */
private const val DEFAULT_WIDTH_DP = 320f
internal const val DEFAULT_HEIGHT_DP = 180f

/** Sharp for the largest icon on dense screens; a mask this size is under 40 KB. */
private const val MAX_WEATHER_ICON_PX = 192

/** An alert chip's fill, as a share of the text color, so it reads on any background. */
internal const val ALERT_CHIP_ALPHA = 0.12f

/** The widget's text and icon colors, each switching with light and dark mode. */
private class WeatherWidgetColors(
    day: NoteWidgetColors,
    night: NoteWidgetColors,
    dayAccent: Color,
    nightAccent: Color,
) {
    val title: ColorProvider = DayNightColorProvider(day = day.title, night = night.title)
    val body: ColorProvider = DayNightColorProvider(day = day.body, night = night.body)
    val accent: ColorProvider = DayNightColorProvider(day = dayAccent, night = nightAccent)
    val chip: ColorProvider =
        DayNightColorProvider(
            day = day.title.copy(alpha = ALERT_CHIP_ALPHA),
            night = night.title.copy(alpha = ALERT_CHIP_ALPHA),
        )
}

/**
 * Today's weather for the device's location or a typed place, in the weather card's design. It shows
 * more of the card as it gets larger, down to an icon and temperature in one cell. Tapping it
 * searches for that weather in Quick Search. [WeatherWidgetUpdater] keeps the forecast current.
 */
class WeatherWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Exact

    companion object {
        /** Drawn at until the host reports the placed widget's size. */
        val DEFAULT_SIZE = DpSize(DEFAULT_WIDTH_DP.dp, DEFAULT_HEIGHT_DP.dp)
    }

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent { WidgetBody() }
    }

    @Composable
    private fun WidgetBody() {
        // Reading the state keeps this composition subscribed to refreshWeatherWidgets' revision bump.
        val prefs = currentState<Preferences>()
        val context = LocalContext.current
        val config = prefs.toWeatherWidgetConfig(context)
        val style = config.style
        val content =
            remember(prefs) {
                prefs.weatherWidgetForecast()?.report?.asOf(System.currentTimeMillis())?.let {
                    weatherWidgetContent(context, it.inUnit(config.temperatureUnit))
                }
            }
        val accent = remember(prefs) { WidgetAccent.resolve(context) }
        LaunchedEffect(prefs) { WeatherWidgetReceiver.scheduleRedraw(context) }

        val size = LocalSize.current
        val widthDp = WidgetLayoutUtils.resolveOr(size.width, DEFAULT_WIDTH_DP.dp)
        val heightDp = WidgetLayoutUtils.resolveOr(size.height, DEFAULT_HEIGHT_DP.dp)
        val resources = context.resources
        // Text grows with both the widget's text size and the system font scale.
        val textScale = style.textScale
        val density = resources.displayMetrics.density
        val isDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        // Identical unless the background follows the system theme.
        val dayColors = NoteWidgetColors.forWidget(style, isSystemDark = false)
        val nightColors = NoteWidgetColors.forWidget(style, isSystemDark = true)
        val colors =
            WeatherWidgetColors(
                day = dayColors,
                night = nightColors,
                dayAccent = weatherWidgetAccent(context, accent, style, dayColors),
                nightAccent = weatherWidgetAccent(context, accent, style, nightColors),
            )

        val backgroundModifier =
            when {
                style.backgroundAlpha <= 0f -> GlanceModifier
                // Day/night colors let the launcher switch the card with the system theme.
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    GlanceModifier
                        .background(WidgetMaterialYou.backgroundProvider(style, dayColors.background, nightColors.background))
                        .cornerRadius(style.borderRadiusDp.dp)
                // Corner radii need Android 12+ in Glance, so older versions draw the card as a bitmap.
                else ->
                    GlanceModifier.background(
                        ImageProvider(
                            WidgetBitmapUtils.createWidgetBitmap(
                                widthPx = (widthDp.value * density).roundToInt().coerceAtLeast(1),
                                heightPx = (heightDp.value * density).roundToInt().coerceAtLeast(1),
                                backgroundColor = if (isDark) nightColors.background else dayColors.background,
                                borderColor = null,
                                borderWidthPx = 0,
                                cornerRadiusPx = style.borderRadiusDp * density,
                            ),
                        ),
                    )
            }
        val locationLabel = config.location?.let { weatherLocationLabel(context, it) }.orEmpty()
        val tapIntent =
            AtAGlanceWidgetActionActivity.createIntent(
                context,
                sourceKey = "weather-widget-$locationLabel",
                tap = AtAGlanceWidgetTap(AtAGlanceWidgetTapType.WEATHER, extra = "weather $locationLabel".trim()),
            )
        val layout =
            resolveWeatherWidgetLayout(
                width = widthDp,
                height = heightDp,
                textScale = textScale * resources.configuration.fontScale,
                parts = content?.parts ?: WeatherWidgetParts(0, hasChance = false, hasOutlook = false, hasAlerts = false),
            )
        val isMini = layout.arrangement == WeatherWidgetArrangement.MINI
        Column(
            modifier =
                GlanceModifier
                    .fillMaxSize()
                    .then(backgroundModifier)
                    .clickable(actionStartActivity(tapIntent))
                    .padding(layout.padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = if (isMini) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            when {
                content == null -> Message(context, prefs.weatherWidgetError(), layout, colors, textScale)
                isMini -> MiniWeather(context, content, layout, colors, textScale)
                else -> Weather(context, content, layout, colors, textScale)
            }
        }
    }

    /** Before the first forecast loads, or why it couldn't. */
    @Composable
    private fun Message(
        context: Context,
        error: String?,
        layout: WeatherWidgetLayout,
        colors: WeatherWidgetColors,
        textScale: Float,
    ) {
        val title = context.getString(R.string.weather_toggle_title)
        if (layout.arrangement == WeatherWidgetArrangement.MINI) {
            WeatherIcon(context, MaterialSymbols.PartlyCloudyDay, WeatherWidgetDimens.MINI_ICON_SIZE, colors.accent, title)
            return
        }
        Label(title, WeatherWidgetDimens.TITLE_FONT_SIZE * textScale, colors.title, FontWeight.Medium)
        if (error != null) {
            Label(error, WeatherWidgetDimens.BODY_FONT_SIZE * textScale, colors.body, maxLines = 4)
        }
    }

    @Composable
    private fun MiniWeather(
        context: Context,
        content: WeatherWidgetContent,
        layout: WeatherWidgetLayout,
        colors: WeatherWidgetColors,
        textScale: Float,
    ) {
        if (layout.showIcon) {
            WeatherIcon(context, content.icon, WeatherWidgetDimens.MINI_ICON_SIZE, colors.accent, content.condition)
        }
        Label(
            content.temperature,
            fitTotalFontSize(
                context.resources,
                content.temperature,
                WeatherWidgetDimens.MINI_TEMPERATURE_FONT_SIZE * textScale,
                layout.contentWidth,
            ),
            colors.title,
            FontWeight.Medium,
        )
        if (layout.showHighLow && content.highLow != null) {
            Label(content.highLow, WeatherWidgetDimens.LABEL_FONT_SIZE * textScale, colors.body)
        }
    }

    /** The card's sections, top to bottom; [layout] decides which fit. */
    @Composable
    private fun Weather(
        context: Context,
        content: WeatherWidgetContent,
        layout: WeatherWidgetLayout,
        colors: WeatherWidgetColors,
        textScale: Float,
    ) {
        val isWide = layout.arrangement == WeatherWidgetArrangement.WIDE
        val sectionModifier = GlanceModifier.fillMaxWidth().padding(top = layout.sectionGap)
        val bodySize = WeatherWidgetDimens.BODY_FONT_SIZE * textScale
        if (layout.showLocation) {
            Label(
                if (isWide) content.location else content.shortLocation,
                bodySize,
                colors.body,
                modifier = GlanceModifier.padding(bottom = layout.locationGap),
            )
        }
        if (isWide) {
            WideHeader(context, content, layout, colors, textScale)
        } else {
            CompactHeader(context, content, layout, colors, textScale)
        }
        if (layout.showOutlook && content.outlook != null) {
            Label(content.outlook, bodySize, colors.title, maxLines = if (isWide) 1 else 2, modifier = sectionModifier)
        }
        if (layout.showAlerts) AlertChips(context, content, layout, colors, textScale, sectionModifier)
        if (layout.hourCount > 0) HourlyStrip(context, content, layout, colors, textScale, sectionModifier)
        if (layout.showAttribution) {
            Label(
                context.getString(R.string.weather_attribution),
                WeatherWidgetDimens.ATTRIBUTION_FONT_SIZE * textScale,
                colors.body,
                modifier = sectionModifier,
            )
        }
    }

    /** Icon, temperature, condition with a second line, and today's high and low, on one row. */
    @Composable
    private fun WideHeader(
        context: Context,
        content: WeatherWidgetContent,
        layout: WeatherWidgetLayout,
        colors: WeatherWidgetColors,
        textScale: Float,
    ) {
        val bodySize = WeatherWidgetDimens.BODY_FONT_SIZE * textScale
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WeatherIcon(context, content.icon, layout.headerStyle.iconSize, colors.accent)
            Spacer(modifier = GlanceModifier.width(WeatherWidgetDimens.ICON_SPACING))
            Label(content.temperature, layout.headerStyle.temperatureFontSize * textScale, colors.title)
            Spacer(modifier = GlanceModifier.width(WeatherWidgetDimens.ICON_SPACING))
            Column(modifier = GlanceModifier.defaultWeight()) {
                content.condition?.let {
                    Label(it, WeatherWidgetDimens.TITLE_FONT_SIZE * textScale, colors.title, FontWeight.Medium)
                }
                content.secondLine(layout)?.let { Label(it, bodySize, colors.body) }
            }
            if (layout.showHighLow) {
                Spacer(modifier = GlanceModifier.width(WeatherWidgetDimens.ICON_SPACING))
                Column(horizontalAlignment = Alignment.End) {
                    content.high?.let { Label(it, bodySize, colors.body) }
                    content.low?.let { Label(it, bodySize, colors.body) }
                }
            }
        }
    }

    /** Icon and temperature over the condition, high and low. */
    @Composable
    private fun CompactHeader(
        context: Context,
        content: WeatherWidgetContent,
        layout: WeatherWidgetLayout,
        colors: WeatherWidgetColors,
        textScale: Float,
    ) {
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeatherIcon(context, content.icon, layout.headerStyle.iconSize, colors.accent)
                Spacer(modifier = GlanceModifier.width(WeatherWidgetDimens.COMPACT_ICON_SPACING))
                Label(
                    content.temperature,
                    fitTotalFontSize(
                        context.resources,
                        content.temperature,
                        layout.headerStyle.temperatureFontSize * textScale,
                        layout.compactTemperatureWidth(),
                    ),
                    colors.title,
                )
            }
            if (layout.showCondition && content.condition != null) {
                Label(content.condition, WeatherWidgetDimens.TITLE_FONT_SIZE * textScale, colors.title, FontWeight.Medium)
            }
            if (layout.showHighLow && content.highLow != null) {
                Label(content.highLow, WeatherWidgetDimens.BODY_FONT_SIZE * textScale, colors.body)
            }
        }
    }

    @Composable
    private fun AlertChips(
        context: Context,
        content: WeatherWidgetContent,
        layout: WeatherWidgetLayout,
        colors: WeatherWidgetColors,
        textScale: Float,
        modifier: GlanceModifier,
    ) {
        // Glance can't round a tinted box before Android 12, so older versions show the label alone.
        val chipModifier =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceModifier.background(colors.chip).cornerRadius(WeatherWidgetDimens.ALERT_CORNER_RADIUS)
            } else {
                GlanceModifier
            }
        Row(modifier = modifier) {
            content.alertsFitting(context.resources, layout.contentWidth, textScale).forEach { alert ->
                Row(
                    modifier =
                        chipModifier.padding(
                            horizontal = 8.dp,
                            vertical = WeatherWidgetDimens.ALERT_VERTICAL_PADDING,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeatherIcon(context, alert.icon, WeatherWidgetDimens.ALERT_ICON_SIZE, colors.title)
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Label(alert.label, WeatherWidgetDimens.LABEL_FONT_SIZE * textScale, colors.title)
                }
                Spacer(modifier = GlanceModifier.width(WeatherWidgetDimens.ALERT_SPACING))
            }
        }
    }

    /** Equal columns for the current hour and the hours after it; each is read as one sentence. */
    @Composable
    private fun HourlyStrip(
        context: Context,
        content: WeatherWidgetContent,
        layout: WeatherWidgetLayout,
        colors: WeatherWidgetColors,
        textScale: Float,
        modifier: GlanceModifier,
    ) {
        val labelSize = WeatherWidgetDimens.LABEL_FONT_SIZE * textScale
        Row(modifier = modifier) {
            content.hours.take(layout.hourCount).forEach { hour ->
                Column(
                    modifier = GlanceModifier.defaultWeight().semantics { contentDescription = hour.description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Label(hour.label, labelSize, colors.body)
                    Spacer(modifier = GlanceModifier.height(WeatherWidgetDimens.HOUR_SPACING))
                    WeatherIcon(context, hour.icon, WeatherWidgetDimens.HOUR_ICON_SIZE, colors.body)
                    Spacer(modifier = GlanceModifier.height(WeatherWidgetDimens.HOUR_SPACING))
                    Label(hour.temperature, WeatherWidgetDimens.BODY_FONT_SIZE * textScale, colors.title)
                    // An empty line keeps the columns level when only some hours have a chance of rain.
                    if (layout.showHourChance) Label(hour.chance.orEmpty(), labelSize, colors.accent)
                }
            }
        }
    }

    @Composable
    private fun WeatherIcon(
        context: Context,
        icon: ImageVector,
        size: Dp,
        color: ColorProvider,
        description: String? = null,
    ) {
        Image(
            provider = ImageProvider(AtAGlanceWidgetIcons.vector(context, icon, size, MAX_WEATHER_ICON_PX)),
            contentDescription = description,
            modifier = GlanceModifier.size(size),
            colorFilter = ColorFilter.tint(color),
        )
    }

    @Composable
    private fun Label(
        text: String,
        fontSize: TextUnit,
        color: ColorProvider,
        fontWeight: FontWeight = FontWeight.Normal,
        maxLines: Int = 1,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Text(
            text = text,
            style = TextStyle(color = color, fontSize = fontSize, fontWeight = fontWeight),
            maxLines = maxLines,
            modifier = modifier,
        )
    }
}
