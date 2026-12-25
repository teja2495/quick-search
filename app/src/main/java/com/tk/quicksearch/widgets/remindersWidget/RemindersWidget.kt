package com.tk.quicksearch.widgets.remindersWidget

import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.DpSize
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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.color.ColorProvider as DayNightColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetActionActivity
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetDimens
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetIcons
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetRowColors
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetRowContent
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetTap
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetTapType
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetDimens
import com.tk.quicksearch.widgets.utils.WidgetBitmapUtils
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import kotlin.math.roundToInt

/** Default size (4 columns by 2 rows) used until the host reports the placed widget's size. */
private const val DEFAULT_WIDTH_DP = 250f
private const val DEFAULT_HEIGHT_DP = 180f

/**
 * Lists overdue reminders and those due in the next few days, in the Note widget's look. Tapping a
 * reminder opens it in Quick Search and the check marks it done. It redraws when reminders change
 * (see [com.tk.quicksearch.widgets.utils.requestRemindersWidgetsRefresh]), when one turns overdue,
 * at midnight, and on clock and locale changes.
 */
class RemindersWidget : GlanceAppWidget() {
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
        // Reading the state keeps this composition subscribed to refreshRemindersWidgets' revision bump.
        val prefs = currentState<Preferences>()
        val context = LocalContext.current
        val config = prefs.toRemindersWidgetConfig(context)
        val snapshot = loadRemindersWidgetSnapshot(context, config.upcomingDays)
        LaunchedEffect(snapshot.nextChangeMillis) {
            RemindersWidgetReceiver.scheduleRefresh(context, snapshot.nextChangeMillis)
        }

        val size = LocalSize.current
        val widthDp = WidgetLayoutUtils.resolveOr(size.width, DEFAULT_WIDTH_DP.dp)
        val heightDp = WidgetLayoutUtils.resolveOr(size.height, DEFAULT_HEIGHT_DP.dp)
        val resources = context.resources
        val density = resources.displayMetrics.density
        val isDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val style = config.style
        // Identical unless the background follows the system theme.
        val dayColors = NoteWidgetColors.forWidget(style, isSystemDark = false)
        val nightColors = NoteWidgetColors.forWidget(style, isSystemDark = true)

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

        Column(modifier = GlanceModifier.fillMaxSize().then(backgroundModifier)) {
            Header(context, dayColors, nightColors, style.backgroundAlpha, style.textScale)
            if (snapshot.rows.isEmpty()) {
                Text(
                    text = context.getString(R.string.widget_reminders_empty),
                    style =
                        TextStyle(
                            color = DayNightColorProvider(day = dayColors.placeholder, night = nightColors.placeholder),
                            fontSize = NoteWidgetDimens.BODY_FONT_SIZE * style.textScale,
                        ),
                    modifier =
                        GlanceModifier.padding(
                            start = RemindersWidgetDefaults.HEADER_START_PADDING,
                            end = NoteWidgetDimens.CONTENT_PADDING,
                        ),
                )
            } else {
                ReminderList(context, snapshot, dayColors, nightColors, style.backgroundAlpha, style.textScale)
            }
        }
    }

    /** The title, with a button that opens the New Reminder dialog in the app. */
    @Composable
    private fun Header(
        context: Context,
        dayColors: NoteWidgetColors,
        nightColors: NoteWidgetColors,
        backgroundAlpha: Float,
        textScale: Float,
    ) {
        val color = DayNightColorProvider(day = dayColors.title, night = nightColors.title)
        val newReminder =
            AtAGlanceWidgetActionActivity.createIntent(
                context,
                sourceKey = "reminders-widget-header",
                tap = AtAGlanceWidgetTap(AtAGlanceWidgetTapType.NEW_REMINDER),
            )
        Row(
            modifier =
                GlanceModifier
                    .fillMaxWidth()
                    .padding(
                        start = RemindersWidgetDefaults.HEADER_START_PADDING,
                        top = RemindersWidgetDefaults.HEADER_TOP_PADDING,
                        // Lines the add icon up with the rows' check icons.
                        end = AtAGlanceWidgetDimens.rowListHorizontalPadding(backgroundAlpha),
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = context.getString(R.string.section_reminders),
                style =
                    TextStyle(
                        color = color,
                        fontSize = NoteWidgetDimens.TITLE_FONT_SIZE * textScale,
                        fontWeight = FontWeight.Medium,
                    ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Box(
                modifier =
                    GlanceModifier
                        .size(AtAGlanceWidgetDimens.DISMISS_BUTTON_SIZE)
                        .clickable(actionStartActivity(newReminder)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(AtAGlanceWidgetIcons.vector(context, MaterialSymbols.Add)),
                    contentDescription = context.getString(R.string.reminder_new_title),
                    modifier = GlanceModifier.size(AtAGlanceWidgetDimens.BUTTON_ICON_SIZE),
                    colorFilter = ColorFilter.tint(color),
                )
            }
        }
    }

    @Composable
    private fun ReminderList(
        context: Context,
        snapshot: RemindersWidgetSnapshot,
        dayColors: NoteWidgetColors,
        nightColors: NoteWidgetColors,
        backgroundAlpha: Float,
        textScale: Float,
    ) {
        val rowColors = AtAGlanceWidgetRowColors(dayColors, nightColors)
        val dividerColor =
            DayNightColorProvider(
                day = dayColors.title.copy(alpha = AtAGlanceWidgetDimens.DIVIDER_ALPHA),
                night = nightColors.title.copy(alpha = AtAGlanceWidgetDimens.DIVIDER_ALPHA),
            )
        val lastKey = snapshot.rows.lastOrNull()?.key
        LazyColumn(
            modifier =
                GlanceModifier
                    .fillMaxSize()
                    .padding(
                        horizontal = AtAGlanceWidgetDimens.rowListHorizontalPadding(backgroundAlpha),
                        vertical = AtAGlanceWidgetDimens.LIST_VERTICAL_PADDING,
                    ),
        ) {
            items(snapshot.rows, itemId = { it.key.hashCode().toLong() }) { row ->
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    AtAGlanceWidgetRowContent(context, row, rowColors, textScale)
                    if (row.key != lastKey) {
                        Box(
                            modifier =
                                GlanceModifier
                                    .fillMaxWidth()
                                    .height(AtAGlanceWidgetDimens.DIVIDER_HEIGHT)
                                    .background(dividerColor),
                        ) {}
                    }
                }
            }
        }
    }
}
