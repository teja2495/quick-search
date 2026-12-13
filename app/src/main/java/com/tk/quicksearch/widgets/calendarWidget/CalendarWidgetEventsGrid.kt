package com.tk.quicksearch.widgets.calendarWidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetIcons
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * [month] as rounded day tiles with each day's events as chips in their calendar colors. A tile
 * opens the calendar app on that day and a chip opens its event.
 */
@Composable
internal fun EventsMonth(
    context: Context,
    month: YearMonth,
    today: LocalDate,
    colors: CalendarWidgetColors,
    dimensions: CalendarWidgetDimensions,
) {
    val locale = context.widgetLocale()
    val firstDay = firstDayOfWeek(locale)
    val weeks = monthWeeks(month, firstDay)
    val events = loadCalendarWidgetEvents(context, weeks.first().first(), weeks.last().last())
    val dateSp = CalendarWidgetDimensions.EVENTS_DATE_SP * dimensions.textScale
    val chipSp = CalendarWidgetDimensions.CHIP_SP * dimensions.textScale
    val fontScale = context.resources.configuration.fontScale
    val pad = CalendarWidgetDimensions.EVENTS_PADDING.value
    val weekdayRowHeight = dateSp * fontScale * 1.6f
    val gridHeight = dimensions.heightDp - 2 * pad - CalendarWidgetDimensions.HEADER_HEIGHT.value - weekdayRowHeight
    val tileHeight = gridHeight / weeks.size - 2 * CalendarWidgetDimensions.TILE_GAP.value
    val fittingChips = chipLayout(tileHeight, dateSp, chipSp, fontScale)
    val chips = fittingChips.copy(slots = limitChipSlots(weeks.size * 7, events.values.map { it.size }, fittingChips.slots))

    Column(modifier = GlanceModifier.fillMaxSize().padding(CalendarWidgetDimensions.EVENTS_PADDING)) {
        EventsHeader(context, month, today, locale, colors, dateSp)
        WeekdayRow(firstDay, locale, colors, (dateSp * 0.9f).sp, GlanceModifier.fillMaxWidth().height(weekdayRowHeight.dp))
        Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            weeks.forEach { week ->
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    week.forEach { day ->
                        DayTile(
                            context = context,
                            day = day,
                            inMonth = YearMonth.from(day) == month,
                            isToday = day == today,
                            events = events[day].orEmpty(),
                            chips = chips,
                            locale = locale,
                            colors = colors,
                            dateSp = dateSp,
                            modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

/** "December", then month arrows as a pair of tonal pills and a filled new-event button. */
@Composable
private fun EventsHeader(
    context: Context,
    month: YearMonth,
    today: LocalDate,
    locale: Locale,
    colors: CalendarWidgetColors,
    dateSp: Float,
) {
    val titleAction = monthTitleAction(context, month, today)
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(CalendarWidgetDimensions.HEADER_HEIGHT).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = monthName(month, locale),
            style = TextStyle(color = colors.text, fontSize = (dateSp * 1.9f).sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            // The line keeps room below the baseline for descenders, which month names rarely have,
            // so the bottom padding lifts the letters onto the buttons' center line.
            modifier = GlanceModifier.defaultWeight().padding(bottom = 4.dp).clickable(titleAction),
        )
        HeaderButton(context, MaterialSymbols.ChevronLeft, R.string.widget_calendar_previous_month, colors.tonal, colors.text, navigateAction(-1))
        HeaderButton(context, MaterialSymbols.ChevronRight, R.string.widget_calendar_next_month, colors.tonal, colors.text, navigateAction(1))
        HeaderButton(
            context,
            MaterialSymbols.Add,
            R.string.widget_calendar_new_event,
            colors.text,
            colors.onText,
            actionStartActivity(CalendarWidgetActionActivity.newEventIntent(context, LocalCalendarAppChoice.current)),
            cornerRadius = 12.dp,
            ripple = R.drawable.widget_calendar_ripple_add,
        )
    }
}

/** A 48dp touch target around a [container]-filled pill with [icon]. */
@Composable
private fun HeaderButton(
    context: Context,
    icon: ImageVector,
    labelRes: Int,
    container: ColorProvider,
    content: ColorProvider,
    action: Action,
    cornerRadius: androidx.compose.ui.unit.Dp = CalendarWidgetDimensions.HEADER_BUTTON_HEIGHT / 2,
    ripple: Int = R.drawable.widget_calendar_ripple_pill,
) {
    // The whole 48dp area takes the tap, but the ripple's mask keeps it inside the visible button.
    Box(
        modifier = GlanceModifier.size(CalendarWidgetDimensions.HEADER_BUTTON_TOUCH).clickable(action, rippleOverride = ripple),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                GlanceModifier
                    .size(CalendarWidgetDimensions.HEADER_BUTTON_WIDTH, CalendarWidgetDimensions.HEADER_BUTTON_HEIGHT)
                    .background(container)
                    .cornerRadius(cornerRadius),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(AtAGlanceWidgetIcons.vector(context, icon)),
                contentDescription = context.getString(labelRes),
                modifier = GlanceModifier.size(CalendarWidgetDimensions.HEADER_ICON_SIZE),
                colorFilter = ColorFilter.tint(content),
            )
        }
    }
}

@Composable
private fun DayTile(
    context: Context,
    day: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    events: List<CalendarWidgetEvent>,
    chips: ChipLayout,
    locale: Locale,
    colors: CalendarWidgetColors,
    dateSp: Float,
    modifier: GlanceModifier,
) {
    // Days of the neighbouring months get no tile, so this month's shape stands out.
    val tileModifier =
        when {
            isToday -> GlanceModifier.background(colors.todayTile).cornerRadius(CalendarWidgetDimensions.TILE_CORNER)
            !inMonth -> GlanceModifier
            day.dayOfWeek.isWeekend() -> GlanceModifier.background(colors.weekendTile).cornerRadius(CalendarWidgetDimensions.TILE_CORNER)
            else -> GlanceModifier.background(colors.tile).cornerRadius(CalendarWidgetDimensions.TILE_CORNER)
        }
    val shown = events.take(chips.slots)
    // Counted beside the date, so the chips keep every slot.
    val hidden = events.size - shown.size
    // A lone event may wrap onto a second line when the tile has room for it.
    val chipLines = if (shown.size == 1) chips.singleEventLines else 1
    // Glance folds padding into the area a background fills, so the gap between tiles is an outer box.
    Box(modifier = modifier.padding(CalendarWidgetDimensions.TILE_GAP)) {
        Column(
            modifier =
                GlanceModifier
                    .fillMaxSize()
                    .then(tileModifier)
                    .padding(CalendarWidgetDimensions.EVENTS_TILE_PADDING)
                    .clickable(actionStartActivity(CalendarWidgetActionActivity.openDayIntent(context, startOfDayMillis(day), LocalCalendarAppChoice.current))),
        ) {
            // The gap above the first chip is part of this row, which saves each tile a view (see limitChipSlots).
            Row(
                modifier =
                    GlanceModifier
                        .fillMaxWidth()
                        .height(chips.dateRowHeight.dp + CalendarWidgetDimensions.CHIP_SPACING)
                        .padding(bottom = CalendarWidgetDimensions.CHIP_SPACING),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The brighter tile marks today here, so the date needs no cookie.
                Text(
                    text = formatNumber(locale, day.dayOfMonth),
                    style =
                        TextStyle(
                            color = if (inMonth) colors.text else colors.dimText,
                            fontSize = dateSp.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                if (hidden > 0) {
                    Text(
                        text = "+${formatNumber(locale, hidden)}",
                        style =
                            TextStyle(
                                color = colors.secondaryText,
                                fontSize = chips.sp.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(end = 2.dp),
                    )
                }
            }
            shown.forEachIndexed { index, event ->
                if (index == 0) {
                    EventChip(context, event, inMonth, colors, chips.sp, chipLines)
                } else {
                    // A box rather than a spacer, which would count toward the ten children Glance keeps in a column.
                    Box(modifier = GlanceModifier.fillMaxWidth().padding(top = CalendarWidgetDimensions.CHIP_SPACING)) {
                        EventChip(context, event, inMonth, colors, chips.sp, chipLines)
                    }
                }
            }
        }
    }
}

/** An event as a rounded chip in its calendar color, faded on days outside the month. */
@Composable
private fun EventChip(
    context: Context,
    event: CalendarWidgetEvent,
    inMonth: Boolean,
    colors: CalendarWidgetColors,
    chipSp: Float,
    maxLines: Int,
) {
    val alpha = if (inMonth) 1f else 0.5f
    val fill = event.color?.let(::eventColor) ?: Color.Gray
    Text(
        text = event.title,
        style =
            TextStyle(
                color = ColorProvider(CalendarWidgetColors.contrastOn(fill).copy(alpha = alpha)),
                fontSize = chipSp.sp,
                fontWeight = FontWeight.Medium,
            ),
        maxLines = maxLines,
        modifier =
            GlanceModifier
                .fillMaxWidth()
                .background(ColorProvider(fill.copy(alpha = alpha)))
                .cornerRadius(CalendarWidgetDimensions.CHIP_CORNER)
                .padding(horizontal = 3.dp, vertical = CalendarWidgetDimensions.CHIP_VERTICAL_PADDING)
                .clickable(actionStartActivity(CalendarWidgetActionActivity.openEventIntent(context, event, LocalCalendarAppChoice.current))),
    )
}

/** How events fit in a day tile: their text size, how many chips, and the date row above them. */
internal data class ChipLayout(
    val sp: Float,
    val slots: Int,
    val singleEventLines: Int,
    val dateRowHeight: Float,
)

/** Glance fails the whole widget when one layout has more views than this. */
private const val GLANCE_MAX_VIEWS = 500

/** Views around the day tiles: the card, header, weekday letters and week rows, plus a few spare. */
private const val FRAME_VIEWS = 45

/** Views in a [DayTile] without events. Anything tappable counts three: Glance adds a wrapper and a ripple. */
private const val TILE_VIEWS = 6

/** Views in an [EventChip]; every chip after a tile's first has one more for the gap above it. */
private const val CHIP_VIEWS = 3

/**
 * At most [slots] chips a day, fewer when a month with [eventCounts] events on its days would
 * otherwise pass [GLANCE_MAX_VIEWS]; the rest count toward each day's "+N". One a day always fits.
 */
internal fun limitChipSlots(
    dayCount: Int,
    eventCounts: Collection<Int>,
    slots: Int,
): Int {
    val available = GLANCE_MAX_VIEWS - FRAME_VIEWS - dayCount * TILE_VIEWS
    return (slots downTo 1).firstOrNull { limit ->
        eventCounts.filter { it > 0 }.sumOf { count ->
            val hiddenLabel = if (count > limit) 1 else 0
            minOf(count, limit) * (CHIP_VIEWS + 1) - 1 + hiddenLabel
        } <= available
    } ?: 1
}

/**
 * Shrinks the chip text, down to [CalendarWidgetDimensions.MIN_CHIP_SP], until at least one
 * event name fits under the date, so short tiles still show names instead of only a count.
 */
internal fun chipLayout(
    tileHeight: Float,
    dateSp: Float,
    chipSp: Float,
    fontScale: Float,
): ChipLayout {
    val dateRowHeight = dateSp * fontScale * 1.35f
    val available = tileHeight - 2 * CalendarWidgetDimensions.EVENTS_TILE_PADDING.value - dateRowHeight
    val chrome = 2 * CalendarWidgetDimensions.CHIP_VERTICAL_PADDING.value + CalendarWidgetDimensions.CHIP_SPACING.value
    fun lineHeight(sp: Float) = sp * fontScale * 1.2f
    val minSp = minOf(CalendarWidgetDimensions.MIN_CHIP_SP, chipSp)
    var sp = chipSp
    while (sp > minSp && lineHeight(sp) + chrome > available) sp -= 0.5f
    sp = sp.coerceAtLeast(minSp)
    val slots = (available / (lineHeight(sp) + chrome)).toInt().coerceIn(1, CalendarWidgetDimensions.MAX_CHIPS_PER_DAY)
    val singleEventLines = ((available - chrome) / lineHeight(sp)).toInt().coerceIn(1, 2)
    return ChipLayout(sp, slots, singleEventLines, dateRowHeight)
}
