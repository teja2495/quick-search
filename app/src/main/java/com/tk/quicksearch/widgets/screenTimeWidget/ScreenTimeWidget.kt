package com.tk.quicksearch.widgets.screenTimeWidget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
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
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.currentState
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
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetActionActivity
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetDimens
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetIcons
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetTap
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetTapType
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import com.tk.quicksearch.widgets.utils.WidgetBitmapUtils
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import kotlin.math.roundToInt

/** Default size (4 columns by 1 launcher row) used until the host reports the placed widget's size. */
private const val DEFAULT_WIDTH_DP = 250f
internal const val DEFAULT_HEIGHT_DP = 130f

/**
 * Today's screen time over a list of the most used apps, in the Note widget's look. Tapping it opens Quick
 * Search, or the Usage Access settings while access is missing. It redraws every half hour, at
 * midnight, and on returning to Quick Search.
 */
class ScreenTimeWidget : GlanceAppWidget() {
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
        // Reading the state keeps this composition subscribed to refreshScreenTimeWidgets' revision bump.
        val prefs = currentState<Preferences>()
        val context = LocalContext.current
        val style = prefs.toScreenTimeWidgetConfig(context).style
        val snapshot = remember(prefs) { loadScreenTimeWidgetSnapshot(context) }
        LaunchedEffect(prefs) { ScreenTimeWidgetReceiver.scheduleRefresh(context) }

        val size = LocalSize.current
        val widthDp = WidgetLayoutUtils.resolveOr(size.width, DEFAULT_WIDTH_DP.dp)
        val resources = context.resources
        // Text grows with both the widget's text size and the system font scale.
        val textScale = style.textScale
        val fullTextScale = textScale * resources.configuration.fontScale
        val slotHeightDp = WidgetLayoutUtils.resolveOr(size.height, DEFAULT_HEIGHT_DP.dp)
        val heightDp = screenTimeCardHeight(slotHeightDp, fullTextScale)
        val density = resources.displayMetrics.density
        val isDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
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
        val tapIntent =
            AtAGlanceWidgetActionActivity.createIntent(
                context,
                sourceKey = "screen-time-widget",
                tap = AtAGlanceWidgetTap(AtAGlanceWidgetTapType.SCREEN_TIME),
            )
        val rootModifier =
            GlanceModifier
                .fillMaxWidth()
                .then(if (heightDp < slotHeightDp) GlanceModifier.height(heightDp) else GlanceModifier.fillMaxHeight())
                .then(backgroundModifier)
                .clickable(actionStartActivity(tapIntent))
                .padding(ScreenTimeWidgetDimens.CONTENT_PADDING)

        val layout =
            resolveScreenTimeWidgetLayout(
                width = widthDp,
                height = heightDp,
                textScale = fullTextScale,
                appCount = snapshot.apps.size,
            )
        val apps = snapshot.apps.take(layout.rowCount)

        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
            if (layout.sideBySide) {
                Row(modifier = rootModifier, verticalAlignment = Alignment.CenterVertically) {
                    Summary(context, snapshot, layout, dayColors, nightColors, textScale, GlanceModifier.width(layout.totalWidth))
                    Spacer(modifier = GlanceModifier.width(ScreenTimeWidgetDimens.COLUMN_SPACING))
                    AppList(context, apps, layout, dayColors, nightColors, textScale, GlanceModifier.defaultWeight())
                }
            } else {
                Column(modifier = rootModifier, verticalAlignment = Alignment.CenterVertically) {
                    Summary(context, snapshot, layout, dayColors, nightColors, textScale, GlanceModifier.fillMaxWidth())
                    if (apps.isNotEmpty()) {
                        Spacer(modifier = GlanceModifier.height(layout.gap))
                        AppList(context, apps, layout, dayColors, nightColors, textScale, GlanceModifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    /** The title, where it fits, over today's total or how to allow Usage Access. */
    @Composable
    private fun Summary(
        context: Context,
        snapshot: ScreenTimeWidgetSnapshot,
        layout: ScreenTimeWidgetLayout,
        dayColors: NoteWidgetColors,
        nightColors: NoteWidgetColors,
        textScale: Float,
        modifier: GlanceModifier,
    ) {
        val titleColor = DayNightColorProvider(day = dayColors.title, night = nightColors.title)
        val bodyColor = DayNightColorProvider(day = dayColors.body, night = nightColors.body)
        val title = context.getString(R.string.other_screen_time_today_title)
        if (layout.inlineTotal) {
            Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = TextStyle(color = bodyColor, fontSize = AtAGlanceWidgetDimens.TITLE_FONT_SIZE * textScale),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                Spacer(modifier = GlanceModifier.width(ScreenTimeWidgetDimens.TIME_SPACING))
                TotalText(context, snapshot.total, layout, titleColor, textScale)
            }
            return
        }
        Column(modifier = modifier) {
            if (layout.showTitle) {
                Text(
                    text = title,
                    style = TextStyle(color = bodyColor, fontSize = AtAGlanceWidgetDimens.TITLE_FONT_SIZE * textScale),
                    maxLines = if (layout.sideBySide || !snapshot.hasUsageAccess) 2 else 1,
                )
                Spacer(modifier = GlanceModifier.height(AtAGlanceWidgetDimens.TEXT_SPACING))
            }
            if (snapshot.hasUsageAccess) {
                TotalText(context, snapshot.total, layout, titleColor, textScale, title.takeUnless { layout.showTitle })
            } else {
                Text(
                    text = context.getString(R.string.other_screen_time_allow_access),
                    style =
                        TextStyle(
                            color = titleColor,
                            fontSize = AtAGlanceWidgetDimens.TITLE_FONT_SIZE * textScale,
                            fontWeight = FontWeight.Medium,
                        ),
                    maxLines = 2,
                )
            }
        }
    }

    /** Today's total on one line. [spokenTitle] is read out before it when the title isn't shown. */
    @Composable
    private fun TotalText(
        context: Context,
        total: String,
        layout: ScreenTimeWidgetLayout,
        color: ColorProvider,
        textScale: Float,
        spokenTitle: String? = null,
    ) {
        Text(
            text = total,
            style =
                TextStyle(
                    color = color,
                    fontSize =
                        fitTotalFontSize(
                            context.resources,
                            total,
                            layout.maxTotalFontSize * textScale,
                            layout.totalWidth,
                        ),
                    fontWeight = FontWeight.Medium,
                ),
            maxLines = 1,
            modifier =
                if (spokenTitle == null) {
                    GlanceModifier
                } else {
                    GlanceModifier.semantics { contentDescription = "$spokenTitle, $total" }
                },
        )
    }

    @Composable
    private fun AppList(
        context: Context,
        apps: List<ScreenTimeWidgetApp>,
        layout: ScreenTimeWidgetLayout,
        dayColors: NoteWidgetColors,
        nightColors: NoteWidgetColors,
        textScale: Float,
        modifier: GlanceModifier,
    ) {
        val titleColor = DayNightColorProvider(day = dayColors.title, night = nightColors.title)
        val bodyColor = DayNightColorProvider(day = dayColors.body, night = nightColors.body)
        val rowStyle = layout.rowStyle
        val fontSize = rowStyle.fontSize * textScale
        Column(modifier = modifier) {
            apps.forEach { app ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().height(layout.rowHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(app.icon ?: AtAGlanceWidgetIcons.fallbackAppIcon(context)),
                        contentDescription = app.name.takeUnless { layout.showNames },
                        modifier = GlanceModifier.size(rowStyle.iconSize),
                        colorFilter = if (app.icon == null) ColorFilter.tint(titleColor) else null,
                    )
                    Spacer(modifier = GlanceModifier.width(rowStyle.spacing))
                    if (layout.showNames) {
                        Text(
                            text = app.name,
                            style = TextStyle(color = titleColor, fontSize = fontSize, fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Spacer(modifier = GlanceModifier.width(ScreenTimeWidgetDimens.TIME_SPACING))
                    }
                    Text(
                        text = app.duration,
                        style = TextStyle(color = if (layout.showNames) bodyColor else titleColor, fontSize = fontSize),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
