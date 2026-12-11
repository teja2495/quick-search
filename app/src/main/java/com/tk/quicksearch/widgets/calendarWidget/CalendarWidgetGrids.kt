package com.tk.quicksearch.widgets.calendarWidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetIcons
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.time.format.TextStyle as DateTextStyle

/** Sizes derived from the placed widget's size, so text grows and shrinks with it. */
internal class CalendarWidgetDimensions(
    val widthDp: Float,
    val heightDp: Float,
    val textScale: Float,
) {
    companion object {
        val COMPACT_PADDING = 14.dp
        val COMPACT_HEADER_TOP_PADDING = 9.dp
        val EVENTS_PADDING = 10.dp
        val PANEL_GAP = 12.dp
        val PANEL_CORNER = 22.dp
        val PANEL_PADDING = 14.dp
        val HEADER_HEIGHT = 48.dp
        val HEADER_BUTTON_TOUCH = 48.dp
        val HEADER_BUTTON_WIDTH = 40.dp
        val HEADER_BUTTON_HEIGHT = 36.dp
        val HEADER_ICON_SIZE = 22.dp
        val COMPACT_ARROW_TOUCH = 40.dp
        val COMPACT_ARROW_ICON = 20.dp
        val TILE_GAP = 1.5.dp
        val TILE_CORNER = 10.dp
        val CHIP_CORNER = 6.dp
        val CHIP_SPACING = 1.5.dp
        val CHIP_VERTICAL_PADDING = 1.dp
        val EVENTS_TILE_PADDING = 2.dp
        val EVENT_DOT_SIZE = 4.dp
        const val MIN_DATE_SP = 9f
        const val MAX_DATE_SP = 17f
        const val CHIP_SP = 10.5f
        const val MIN_CHIP_SP = 8f
        const val EVENTS_DATE_SP = 12.5f

        /** Glance drops children past ten, so a cell keeps room for the date and a "+N" row. */
        const val MAX_CHIPS_PER_DAY = 6
    }
}

internal fun Context.widgetLocale(): Locale = resources.configuration.locales[0] ?: Locale.getDefault()

internal fun formatNumber(
    locale: Locale,
    value: Int,
): String = String.format(locale, "%d", value)

/**
 * "December", in the form a month takes on its own. ICU's stand-alone pattern is used because
 * java.time's stand-alone names fall back to numbers on some Android versions.
 */
internal fun monthName(
    month: YearMonth,
    locale: Locale,
): String = formatMonth(month, locale, "LLLL").replaceFirstChar { it.titlecase(locale) }

/** "DEC", for headers too narrow for [monthName]. */
internal fun shortMonthName(
    month: YearMonth,
    locale: Locale,
): String = formatMonth(month, locale, "LLL").trimEnd('.').uppercase(locale)

private fun formatMonth(
    month: YearMonth,
    locale: Locale,
    skeleton: String,
): String {
    val date = Date.from(month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant())
    return android.icu.text.DateFormat.getInstanceForSkeleton(skeleton, locale).format(date)
}

/** Rough width of a character as a share of its font size; enough to tell whether a month name fits. */
private const val AVERAGE_CHAR_WIDTH_EM = 0.58f

internal fun weekdayLetters(
    firstDay: DayOfWeek,
    locale: Locale,
): List<String> = (0L until 7L).map { firstDay.plus(it).getDisplayName(DateTextStyle.NARROW, locale) }

internal fun DayOfWeek.isWeekend(): Boolean = this == DayOfWeek.SATURDAY || this == DayOfWeek.SUNDAY

internal fun startOfDayMillis(day: LocalDate): Long = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

internal fun navigateAction(delta: Int): Action =
    actionRunCallback<CalendarWidgetNavigateAction>(actionParametersOf(CalendarWidgetNavigateAction.MONTH_DELTA_KEY to delta))

/** Away from the current month the month name brings it back; on it, the name opens the calendar app at today. */
@Composable
internal fun monthTitleAction(
    context: Context,
    month: YearMonth,
    today: LocalDate,
): Action =
    if (month == YearMonth.from(today)) {
        actionStartActivity(CalendarWidgetActionActivity.openDayIntent(context, startOfDayMillis(today), LocalCalendarAppChoice.current))
    } else {
        navigateAction(0)
    }

/**
 * The month name and plain previous/next arrows, for the small and wide layouts. The name shortens
 * to "DEC" when it wouldn't fit in [widthDp] beside the arrows.
 */
@Composable
internal fun CompactMonthHeader(
    context: Context,
    month: YearMonth,
    today: LocalDate,
    colors: CalendarWidgetColors,
    titleSize: TextUnit,
    weekdaySize: TextUnit,
    widthDp: Float,
    modifier: GlanceModifier = GlanceModifier,
) {
    val titleAction = monthTitleAction(context, month, today)
    val locale = context.widgetLocale()
    val fullName = monthName(month, locale)
    val fontScale = context.resources.configuration.fontScale
    // The name starts where the first weekday letter does, so it lines up with the grid below.
    val letterWidth = weekdaySize.value * fontScale * AVERAGE_CHAR_WIDTH_EM
    val titleInset = (widthDp / 7f - letterWidth) / 2f
    val titleRoom = widthDp - 2 * CalendarWidgetDimensions.COMPACT_ARROW_TOUCH.value - titleInset
    val fullNameWidth = fullName.length * titleSize.value * fontScale * AVERAGE_CHAR_WIDTH_EM
    val title = if (fullNameWidth <= titleRoom) fullName else shortMonthName(month, locale)
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = TextStyle(color = colors.text, fontSize = titleSize, fontWeight = FontWeight.Medium),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight().padding(start = titleInset.coerceAtLeast(0f).dp).clickable(titleAction),
        )
        CompactArrow(context, MaterialSymbols.ChevronLeft, R.string.widget_calendar_previous_month, colors, navigateAction(-1))
        CompactArrow(context, MaterialSymbols.ChevronRight, R.string.widget_calendar_next_month, colors, navigateAction(1))
    }
}

/** A borderless arrow; smaller than the large layout's buttons so the dates keep their room. */
@Composable
private fun CompactArrow(
    context: Context,
    icon: ImageVector,
    labelRes: Int,
    colors: CalendarWidgetColors,
    action: Action,
) {
    Box(
        modifier = GlanceModifier.size(CalendarWidgetDimensions.COMPACT_ARROW_TOUCH).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(AtAGlanceWidgetIcons.vector(context, icon)),
            contentDescription = context.getString(labelRes),
            modifier = GlanceModifier.size(CalendarWidgetDimensions.COMPACT_ARROW_ICON),
            colorFilter = ColorFilter.tint(colors.secondaryText),
        )
    }
}

@Composable
internal fun WeekdayRow(
    firstDay: DayOfWeek,
    locale: Locale,
    colors: CalendarWidgetColors,
    size: TextUnit,
    modifier: GlanceModifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        weekdayLetters(firstDay, locale).forEach { letter ->
            Text(
                text = letter,
                style = TextStyle(color = colors.secondaryText, fontSize = size, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
    }
}

/** A date; today sits on the Material 3 Expressive 4-sided cookie in the text color ([CalendarWidgetTodayBadge]). */
@Composable
internal fun DateLabel(
    day: LocalDate,
    isToday: Boolean,
    locale: Locale,
    colors: CalendarWidgetColors,
    size: TextUnit,
    todaySize: Dp,
    textColor: ColorProvider = colors.text,
) {
    val text = formatNumber(locale, day.dayOfMonth)
    if (!isToday) {
        Text(
            text = text,
            style = TextStyle(color = textColor, fontSize = size, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
            maxLines = 1,
        )
        return
    }
    val context = LocalContext.current
    Box(modifier = GlanceModifier.size(todaySize)) {
        Image(
            provider = ImageProvider(R.drawable.widget_calendar_today_shape),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(),
            colorFilter = ColorFilter.tint(colors.text),
        )
        Image(
            provider = ImageProvider(CalendarWidgetTodayBadge.numberMask(context, text, todaySize.value, size.value)),
            contentDescription = text,
            modifier = GlanceModifier.fillMaxSize(),
            colorFilter = ColorFilter.tint(colors.onText),
        )
    }
}

/**
 * [month]'s dates under its name, with weekends in the secondary color and a dot under days that
 * have events. [title] replaces the plain month name row when given.
 */
@Composable
internal fun CompactMonthGrid(
    month: YearMonth,
    today: LocalDate,
    locale: Locale,
    events: Map<LocalDate, List<CalendarWidgetEvent>>,
    colors: CalendarWidgetColors,
    dateSize: TextUnit,
    todaySize: Dp,
    modifier: GlanceModifier,
    title: @Composable () -> Unit,
) {
    val firstDay = firstDayOfWeek(locale)
    val weeks = monthWeeks(month, firstDay)
    Column(modifier = modifier) {
        title()
        WeekdayRow(firstDay, locale, colors, compactWeekdaySize(dateSize), GlanceModifier.fillMaxWidth().defaultWeight())
        weeks.forEach { week ->
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                week.forEach { day ->
                    Column(
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Days of the neighbouring months stay blank, as in a printed calendar.
                        if (YearMonth.from(day) == month) {
                            val isToday = day == today
                            DateLabel(
                                day = day,
                                isToday = isToday,
                                locale = locale,
                                colors = colors,
                                size = dateSize,
                                todaySize = todaySize,
                                textColor = if (day.dayOfWeek.isWeekend()) colors.secondaryText else colors.text,
                            )
                            // Every date keeps the dot's space, so numbers line up whether or not a day has events.
                            val dotColor =
                                events[day]?.firstOrNull()?.takeIf { !isToday }?.let { event ->
                                    event.color?.let { ColorProvider(eventColor(it)) } ?: colors.text
                                }
                            Spacer(modifier = GlanceModifier.height(1.dp))
                            Box(
                                modifier =
                                    GlanceModifier
                                        .size(CalendarWidgetDimensions.EVENT_DOT_SIZE)
                                        .then(
                                            if (dotColor != null) {
                                                GlanceModifier.background(dotColor).cornerRadius(CalendarWidgetDimensions.EVENT_DOT_SIZE / 2)
                                            } else {
                                                GlanceModifier
                                            },
                                        ),
                            ) {}
                        }
                    }
                }
            }
        }
    }
}

/** The weekday letters' size in the compact grids, which [CompactMonthHeader] lines the month name up with. */
internal fun compactWeekdaySize(dateSize: TextUnit): TextUnit = dateSize * 0.85f

/** An event's calendar color, made opaque. */
internal fun eventColor(argb: Int): androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(argb).copy(alpha = 1f)
