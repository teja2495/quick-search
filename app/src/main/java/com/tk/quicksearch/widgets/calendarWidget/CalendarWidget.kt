package com.tk.quicksearch.widgets.calendarWidget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import com.tk.quicksearch.widgets.utils.WidgetBitmapUtils
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt
import androidx.glance.color.ColorProvider as DayNightColorProvider

/** Default size (4 columns by 3 rows) used until the host reports the placed widget's size. */
private const val DEFAULT_WIDTH_DP = 250f
private const val DEFAULT_HEIGHT_DP = 220f

/** The placed widget's [CalendarWidgetConfig.calendarApp], for the taps its grids build. */
internal val LocalCalendarAppChoice = staticCompositionLocalOf<String?> { null }

/** Which grid fits the placed size. */
internal enum class CalendarWidgetLayout {
    /** This month's dates only. */
    MONTH,

    /** Today's date and next events beside this month. */
    TODAY_AND_MONTH,

    /** A month with each day's events, month arrows and a new-event button. */
    EVENTS,
    ;

    companion object {
        private const val EVENTS_MIN_WIDTH_DP = 260f
        private const val EVENTS_MIN_HEIGHT_DP = 280f
        private const val TODAY_AND_MONTH_MIN_WIDTH_DP = 290f

        /** The today panel and the month need roughly twice a month's width for their height. */
        private const val TODAY_AND_MONTH_MIN_ASPECT = 1.35f

        fun forSize(
            widthDp: Float,
            heightDp: Float,
        ): CalendarWidgetLayout =
            when {
                widthDp >= EVENTS_MIN_WIDTH_DP && heightDp >= EVENTS_MIN_HEIGHT_DP -> EVENTS
                widthDp >= TODAY_AND_MONTH_MIN_WIDTH_DP && widthDp >= heightDp * TODAY_AND_MONTH_MIN_ASPECT -> TODAY_AND_MONTH
                else -> MONTH
            }
    }
}

/**
 * Light and dark colors for the widget, so the launcher can switch them with the system theme. Every
 * tonal surface (tiles, panel, buttons) is the text color at a low alpha, so it follows the card's
 * background and text settings.
 */
internal class CalendarWidgetColors(
    private val day: NoteWidgetColors,
    private val night: NoteWidgetColors,
) {
    val text: ColorProvider = DayNightColorProvider(day = day.title, night = night.title)
    val secondaryText: ColorProvider = alpha(SECONDARY_ALPHA)
    val dimText: ColorProvider = alpha(DIM_ALPHA)
    val tile: ColorProvider = alpha(TILE_ALPHA)
    val weekendTile: ColorProvider = alpha(WEEKEND_TILE_ALPHA)
    val tonal: ColorProvider = alpha(TONAL_ALPHA)

    /** Today's tile in the large layout: clearly brighter than the other tiles, but light enough for the white date and chips. */
    val todayTile: ColorProvider = alpha(TODAY_TILE_ALPHA)

    /** The text color read on a background of the text color itself. */
    val onText: ColorProvider = DayNightColorProvider(day = contrastOn(day.title), night = contrastOn(night.title))

    fun alpha(alpha: Float): ColorProvider =
        DayNightColorProvider(day = day.title.copy(alpha = alpha), night = night.title.copy(alpha = alpha))

    companion object {
        private const val SECONDARY_ALPHA = 0.65f
        private const val DIM_ALPHA = 0.4f
        private const val TILE_ALPHA = 0.06f
        private const val WEEKEND_TILE_ALPHA = 0.1f
        private const val TODAY_TILE_ALPHA = 0.28f
        private const val TONAL_ALPHA = 0.12f

        fun contrastOn(color: Color): Color = if (color.luminance() > 0.5f) AppColors.WidgetTextDark else AppColors.WidgetTextLight
    }
}

/**
 * A month calendar that fits the space it is given: one month when small, today's date and
 * remaining events beside the month when wide, and a month with each day's events when large. Taps
 * open the calendar app chosen in its settings, and arrows move between months for a few minutes.
 * It redraws at midnight, when one of today's listed events ends, when the calendar changes while
 * Quick Search runs, at least every half hour, and on clock and locale changes.
 */
class CalendarWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    /**
     * Prepared sizes the launcher switches between by itself while the widget is resized, so the
     * layout changes at once (Android 12+). With exact sizes it had to wait for the app to redraw,
     * which took seconds once the widget's update session had closed. Each layout gets a few sizes
     * so its text still scales; the framework allows at most 16.
     */
    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_SIZES)

    companion object {
        /** Drawn at until the host reports the placed widget's size. */
        val DEFAULT_SIZE = DpSize(DEFAULT_WIDTH_DP.dp, DEFAULT_HEIGHT_DP.dp)

        private val RESPONSIVE_SIZES: Set<DpSize> =
            setOf(
                // One month.
                DpSize(140.dp, 140.dp),
                DpSize(180.dp, 180.dp),
                DpSize(220.dp, 220.dp),
                DpSize(250.dp, 250.dp),
                DpSize(200.dp, 300.dp),
                // Today beside the month.
                DpSize(290.dp, 140.dp),
                DpSize(300.dp, 200.dp),
                DpSize(360.dp, 220.dp),
                DpSize(420.dp, 260.dp),
                // A month with each day's events.
                DpSize(260.dp, 290.dp),
                DpSize(300.dp, 340.dp),
                DpSize(340.dp, 400.dp),
                DpSize(380.dp, 460.dp),
                DpSize(440.dp, 540.dp),
            )
    }

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent { WidgetBody() }
    }

    /** The launcher's picker preview (Android 15+): this month in the default look, without events. */
    override suspend fun providePreview(
        context: Context,
        widgetCategory: Int,
    ) {
        provideContent { PreviewBody() }
    }

    @Composable
    private fun PreviewBody() {
        val context = LocalContext.current
        val size = LocalSize.current
        val widthDp = WidgetLayoutUtils.resolveOr(size.width, DEFAULT_WIDTH_DP.dp).value
        val heightDp = WidgetLayoutUtils.resolveOr(size.height, DEFAULT_HEIGHT_DP.dp).value
        val style = CalendarWidgetConfig().style
        val colors =
            CalendarWidgetColors(
                day = NoteWidgetColors.forWidget(style, isSystemDark = false),
                night = NoteWidgetColors.forWidget(style, isSystemDark = true),
            )
        val today = LocalDate.now()
        Box(modifier = GlanceModifier.fillMaxSize().then(backgroundModifier(context, style, widthDp, heightDp))) {
            MonthOnly(
                context = context,
                month = YearMonth.from(today),
                today = today,
                colors = colors,
                dimensions = CalendarWidgetDimensions(widthDp, heightDp, style.textScale),
                showEvents = false,
            )
        }
    }

    @Composable
    private fun WidgetBody() {
        // Reading the state keeps this composition subscribed to refreshes and the month arrows.
        val prefs = currentState<Preferences>()
        val context = LocalContext.current
        val config = prefs.toCalendarWidgetConfig(context)
        val today = LocalDate.now()
        val size = LocalSize.current
        val widthDp = WidgetLayoutUtils.resolveOr(size.width, DEFAULT_WIDTH_DP.dp).value
        val heightDp = WidgetLayoutUtils.resolveOr(size.height, DEFAULT_HEIGHT_DP.dp).value
        val layout = CalendarWidgetLayout.forSize(widthDp, heightDp)
        // Read at every size so all placed widgets ask for the same shared refresh time: when the
        // next of today's events ends (the wide layout lists them) or at midnight.
        val todayEvents = loadTodayCalendarWidgetEvents(context, today)
        val nowMillis = System.currentTimeMillis()
        val displayedMonth = prefs.displayedMonth(today, nowMillis)
        val nextChangeMillis =
            todayEvents.mapNotNull { event -> event.endMillis.takeIf { it > nowMillis } }.minOrNull()
                ?.coerceAtMost(nextMidnightMillis(today))
                ?: nextMidnightMillis(today)
        LaunchedEffect(nextChangeMillis) { CalendarWidgetReceiver.scheduleRefresh(context, nextChangeMillis) }
        val style = config.style
        val colors =
            CalendarWidgetColors(
                day = NoteWidgetColors.forWidget(style, isSystemDark = false),
                night = NoteWidgetColors.forWidget(style, isSystemDark = true),
            )
        val dimensions = CalendarWidgetDimensions(widthDp, heightDp, style.textScale)

        CompositionLocalProvider(LocalCalendarAppChoice provides config.calendarApp) {
            Box(modifier = GlanceModifier.fillMaxSize().then(backgroundModifier(context, style, widthDp, heightDp))) {
                when (layout) {
                    CalendarWidgetLayout.MONTH -> MonthOnly(context, displayedMonth, today, colors, dimensions)
                    CalendarWidgetLayout.TODAY_AND_MONTH -> TodayAndMonth(context, displayedMonth, today, todayEvents, colors, dimensions)
                    CalendarWidgetLayout.EVENTS -> EventsMonth(context, displayedMonth, today, colors, dimensions)
                }
            }
        }
    }
}

private fun nextMidnightMillis(today: LocalDate): Long =
    today.plusDays(1).atTime(LocalTime.MIDNIGHT).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** The card behind the grid, as the Reminders and Note widgets draw theirs. */
private fun backgroundModifier(
    context: Context,
    style: WidgetPreferences,
    widthDp: Float,
    heightDp: Float,
): GlanceModifier {
    if (style.backgroundAlpha <= 0f) return GlanceModifier
    val dayColors = NoteWidgetColors.forWidget(style, isSystemDark = false)
    val nightColors = NoteWidgetColors.forWidget(style, isSystemDark = true)
    // Day/night colors let the launcher switch the card with the system theme.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return GlanceModifier
            .background(WidgetMaterialYou.backgroundProvider(style, dayColors.background, nightColors.background))
            .cornerRadius(style.borderRadiusDp.dp)
    }
    // Corner radii need Android 12+ in Glance, so older versions draw the card as a bitmap.
    val resources = context.resources
    val density = resources.displayMetrics.density
    val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    return GlanceModifier.background(
        ImageProvider(
            WidgetBitmapUtils.createWidgetBitmap(
                widthPx = (widthDp * density).roundToInt().coerceAtLeast(1),
                heightPx = (heightDp * density).roundToInt().coerceAtLeast(1),
                backgroundColor = if (isDark) nightColors.background else dayColors.background,
                borderColor = null,
                borderWidthPx = 0,
                cornerRadiusPx = style.borderRadiusDp * density,
            ),
        ),
    )
}
