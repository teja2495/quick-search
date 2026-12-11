package com.tk.quicksearch.widgets.calendarWidget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as DateTextStyle

/** Rows a compact month needs besides its weeks: the month name (taller) and the weekday letters. */
private const val COMPACT_EXTRA_ROWS = 2.6f

/** A month spans at most six weeks of the grid. */
private const val MAX_WEEKS_IN_MONTH = 6

/** Today's events the wide layout's panel lists before a "+N". */
private const val PANEL_EVENT_COUNT = 2

/** Width of the today panel as a share of the wide widget. */
private const val PANEL_WIDTH_FRACTION = 0.38f

private class CompactSizes(
    val dateSp: Float,
    val todaySizeDp: Float,
)

/**
 * Text and badge sizes for a compact grid. They assume the most weeks a month can span, so the text
 * stays the same size when the arrows move between 5- and 6-week months.
 */
private fun compactSizes(
    gridWidthDp: Float,
    gridHeightDp: Float,
    textScale: Float,
): CompactSizes {
    val rowHeight = gridHeightDp / (MAX_WEEKS_IN_MONTH + COMPACT_EXTRA_ROWS)
    val cellWidth = gridWidthDp / 7f
    val dateSp =
        (minOf(rowHeight * 0.45f, cellWidth * 0.45f) * textScale)
            .coerceIn(CalendarWidgetDimensions.MIN_DATE_SP, CalendarWidgetDimensions.MAX_DATE_SP * textScale)
    return CompactSizes(dateSp, minOf(rowHeight, cellWidth) * 0.95f)
}

@Composable
private fun openTodayModifier(context: Context): GlanceModifier =
    GlanceModifier.clickable(actionStartActivity(CalendarWidgetActionActivity.openDayIntent(context, System.currentTimeMillis(), LocalCalendarAppChoice.current)))

/**
 * [month] under its name and month arrows; a tap elsewhere opens the calendar app at today.
 * [showEvents] off leaves out the event dots, as the launcher's picker preview does.
 */
@Composable
internal fun MonthOnly(
    context: Context,
    month: YearMonth,
    today: LocalDate,
    colors: CalendarWidgetColors,
    dimensions: CalendarWidgetDimensions,
    showEvents: Boolean = true,
) {
    val locale = context.widgetLocale()
    val events = if (showEvents) loadCalendarWidgetEvents(context, month.atDay(1), month.atEndOfMonth()) else emptyMap()
    val pad = CalendarWidgetDimensions.COMPACT_PADDING.value
    val sizes =
        compactSizes(dimensions.widthDp - 2 * pad, dimensions.heightDp - 2 * pad, dimensions.textScale)
    CompactMonthGrid(
        month = month,
        today = today,
        locale = locale,
        events = events,
        colors = colors,
        dateSize = sizes.dateSp.sp,
        todaySize = sizes.todaySizeDp.dp,
        // The header's arrow boxes are taller than the name, which left more space above the name than
        // below it; a smaller top padding centers the name between the card's edge and the weekdays.
        modifier =
            GlanceModifier
                .fillMaxSize()
                .padding(
                    start = CalendarWidgetDimensions.COMPACT_PADDING,
                    top = CalendarWidgetDimensions.COMPACT_HEADER_TOP_PADDING,
                    end = CalendarWidgetDimensions.COMPACT_PADDING,
                    bottom = CalendarWidgetDimensions.COMPACT_PADDING,
                ).then(openTodayModifier(context)),
    ) {
        CompactMonthHeader(context, month, today, colors, (sizes.dateSp * 1.6f).sp, compactWeekdaySize(sizes.dateSp.sp), widthDp = dimensions.widthDp - 2 * pad)
    }
}

/**
 * A tonal panel with today's date and today's remaining events ([todayEvents]), beside [month].
 * A tap opens the calendar app at today.
 */
@Composable
internal fun TodayAndMonth(
    context: Context,
    month: YearMonth,
    today: LocalDate,
    todayEvents: List<CalendarWidgetEvent>,
    colors: CalendarWidgetColors,
    dimensions: CalendarWidgetDimensions,
) {
    val locale = context.widgetLocale()
    val events = loadCalendarWidgetEvents(context, month.atDay(1), month.atEndOfMonth())
    val shown = todayEvents.take(PANEL_EVENT_COUNT)
    val pad = CalendarWidgetDimensions.COMPACT_PADDING.value
    val innerWidth = dimensions.widthDp - 2 * pad
    val panelWidth = innerWidth * PANEL_WIDTH_FRACTION
    val gridWidth = innerWidth - panelWidth - CalendarWidgetDimensions.PANEL_GAP.value
    val innerHeight = dimensions.heightDp - 2 * pad
    val sizes = compactSizes(gridWidth, innerHeight, dimensions.textScale)
    // The big date fills about a third of the panel's height.
    val heroSp = (innerHeight * 0.3f).coerceIn(28f, 64f) * dimensions.textScale
    val labelSp = (sizes.dateSp * 0.95f).coerceAtLeast(11f)

    Row(
        modifier = GlanceModifier.fillMaxSize().padding(CalendarWidgetDimensions.COMPACT_PADDING).then(openTodayModifier(context)),
    ) {
        Column(
            modifier =
                GlanceModifier
                    .width(panelWidth.dp)
                    .fillMaxHeight()
                    .background(colors.tonal)
                    .cornerRadius(CalendarWidgetDimensions.PANEL_CORNER)
                    .padding(CalendarWidgetDimensions.PANEL_PADDING),
        ) {
            Text(
                text = today.dayOfWeek.getDisplayName(DateTextStyle.FULL, locale),
                style = TextStyle(color = colors.secondaryText, fontSize = labelSp.sp),
                maxLines = 1,
            )
            Text(
                text = formatNumber(locale, today.dayOfMonth),
                style = TextStyle(color = colors.text, fontSize = heroSp.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Text(
                text = monthName(YearMonth.from(today), locale),
                style = TextStyle(color = colors.secondaryText, fontSize = labelSp.sp),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (shown.isEmpty()) {
                Text(
                    text = context.getString(R.string.widget_calendar_no_events_today),
                    style = TextStyle(color = colors.secondaryText, fontSize = (labelSp * 0.9f).sp),
                    maxLines = 2,
                )
            }
            shown.forEach { event ->
                // Glance folds a modifier's padding into the view the background fills, so gaps are spacers.
                Spacer(modifier = GlanceModifier.height(CalendarWidgetDimensions.CHIP_SPACING * 2))
                TodayEventChip(context, event, today, colors, labelSp * 0.9f)
            }
            val hidden = todayEvents.size - shown.size
            if (hidden > 0) {
                Text(
                    text = "+${formatNumber(locale, hidden)}",
                    style = TextStyle(color = colors.secondaryText, fontSize = (labelSp * 0.85f).sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(start = 8.dp, top = 2.dp),
                )
            }
        }
        Spacer(modifier = GlanceModifier.width(CalendarWidgetDimensions.PANEL_GAP))
        CompactMonthGrid(
            month = month,
            today = today,
            locale = locale,
            events = events,
            colors = colors,
            dateSize = sizes.dateSp.sp,
            todaySize = sizes.todaySizeDp.dp,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
        ) {
            CompactMonthHeader(context, month, today, colors, (sizes.dateSp * 1.25f).sp, compactWeekdaySize(sizes.dateSp.sp), widthDp = gridWidth)
        }
    }
}

/** "3:00 PM · 1:1 with Sunny" on the event's color; all-day events and ones that began before today show only their title. */
@Composable
private fun TodayEventChip(
    context: Context,
    event: CalendarWidgetEvent,
    today: LocalDate,
    colors: CalendarWidgetColors,
    textSp: Float,
) {
    val startsToday = !event.allDay && event.startMillis >= startOfDayMillis(today)
    val label =
        if (startsToday) "${DateFormat.getTimeFormat(context).format(event.startMillis)} · ${event.title}" else event.title
    val fill = event.color?.let(::eventColor)
    Text(
        text = label,
        style =
            TextStyle(
                color = fill?.let { ColorProvider(CalendarWidgetColors.contrastOn(it)) } ?: colors.text,
                fontSize = textSp.sp,
                fontWeight = FontWeight.Medium,
            ),
        maxLines = 1,
        modifier =
            GlanceModifier
                .fillMaxWidth()
                .background(fill?.let(::ColorProvider) ?: colors.tonal)
                .cornerRadius(50.dp)
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .clickable(actionStartActivity(CalendarWidgetActionActivity.openEventIntent(context, event, LocalCalendarAppChoice.current))),
    )
}
