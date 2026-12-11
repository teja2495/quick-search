package com.tk.quicksearch.widgets.calendarWidget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as DateTextStyle

private val PreviewWallpaperPadding = 16.dp
private val PreviewCardPadding = 12.dp
private val PreviewCardWidth = 240.dp
private val PreviewRowHeight = 26.dp
private const val PREVIEW_DATE_SP = 13f

/** Settings-screen preview of [CalendarWidget] at its one-month size, over the wallpaper; mirrors [MonthOnly]. */
@Composable
fun CalendarWidgetPreview(
    config: CalendarWidgetConfig,
    wallpaperBitmap: ImageBitmap?,
) {
    val style = config.style
    val colors = NoteWidgetColors.forWidget(style, isSystemDark = isSystemInDarkTheme(), LocalContext.current)
    val locale = LocalConfiguration.current.locales[0]
    val today = remember { LocalDate.now() }
    val month = YearMonth.from(today)
    val firstDay = firstDayOfWeek(locale)
    val weeks = remember(month, firstDay) { monthWeeks(month, firstDay) }
    // Launchers draw the widget at the system font scale only, so the preview drops the app's multiplier.
    val density = LocalDensity.current
    val widgetDensity = Density(density.density, LocalConfiguration.current.fontScale)
    val shape = RoundedCornerShape(style.borderRadiusDp.dp)
    val secondary = colors.title.copy(alpha = 0.65f)
    val dateStyle =
        TextStyle(
            color = colors.title,
            fontSize = (PREVIEW_DATE_SP * style.textScale).sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )

    Box(modifier = Modifier.fillMaxWidth().clip(AppShapes.large), contentAlignment = Alignment.Center) {
        wallpaperBitmap?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        CompositionLocalProvider(LocalDensity provides widgetDensity) {
            Column(
                modifier =
                    Modifier
                        .padding(PreviewWallpaperPadding)
                        .width(PreviewCardWidth)
                        .clip(shape)
                        .background(colors.background, shape)
                        .padding(PreviewCardPadding),
            ) {
                // As in the widget, the name starts where the first weekday letter does.
                val columnWidth = (PreviewCardWidth - PreviewCardPadding * 2) / 7
                val letterWidth = (PREVIEW_DATE_SP * style.textScale * 0.85f * widgetDensity.fontScale * 0.58f).dp
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = ((columnWidth - letterWidth) / 2).coerceAtLeast(0.dp), end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = monthName(month, locale),
                        style = dateStyle.copy(fontSize = dateStyle.fontSize * 1.75f, textAlign = TextAlign.Start),
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    PreviewArrow(MaterialSymbols.ChevronLeft, secondary)
                    PreviewArrow(MaterialSymbols.ChevronRight, secondary)
                }
                Row(modifier = Modifier.fillMaxWidth().height(PreviewRowHeight), verticalAlignment = Alignment.CenterVertically) {
                    (0L until 7L).forEach { offset ->
                        Text(
                            text = firstDay.plus(offset).getDisplayName(DateTextStyle.NARROW, locale),
                            style = dateStyle.copy(color = secondary, fontSize = dateStyle.fontSize * 0.85f),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                weeks.forEach { week ->
                    Row(modifier = Modifier.fillMaxWidth().height(PreviewRowHeight), verticalAlignment = Alignment.CenterVertically) {
                        week.forEach { day ->
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                if (YearMonth.from(day) != month) return@Box
                                val label = String.format(locale, "%d", day.dayOfMonth)
                                if (day == today) {
                                    Box(modifier = Modifier.size(PreviewRowHeight - 1.dp), contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(R.drawable.widget_calendar_today_shape),
                                            contentDescription = null,
                                            tint = colors.title,
                                            modifier = Modifier.matchParentSize(),
                                        )
                                        Text(
                                            text = label,
                                            style =
                                                dateStyle.copy(
                                                    color = CalendarWidgetColors.contrastOn(colors.title),
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                        )
                                    }
                                } else {
                                    Text(text = label, style = if (day.dayOfWeek.isWeekend()) dateStyle.copy(color = secondary) else dateStyle)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewArrow(
    icon: ImageVector,
    tint: Color,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.padding(horizontal = 6.dp).size(18.dp),
    )
}
