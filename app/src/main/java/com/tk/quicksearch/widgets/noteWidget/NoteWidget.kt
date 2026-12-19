package com.tk.quicksearch.widgets.noteWidget

import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.color.ColorProvider as DayNightColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.notes.NotesRoomStore
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.overlay.OverlayModeController
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetDimens
import com.tk.quicksearch.widgets.searchWidget.SearchWidgetConfigureActivity
import com.tk.quicksearch.widgets.utils.WidgetBitmapUtils
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import com.tk.quicksearch.widgets.utils.WidgetVariant
import com.tk.quicksearch.widgets.utils.enforceVariantConstraints
import com.tk.quicksearch.widgets.utils.toWidgetPreferences
import kotlin.math.roundToInt

/** Default size (3 columns by 2 rows) used until the host reports the placed widget's size. */
private const val DEFAULT_WIDTH_DP = 180f
private const val DEFAULT_HEIGHT_DP = 110f

class NoteWidget : GlanceAppWidget() {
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
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent { WidgetBody(appWidgetId) }
    }

    @Composable
    private fun WidgetBody(appWidgetId: Int) {
        // Reading the state keeps this composition subscribed to refreshNoteWidgets' revision
        // bump, so the notes below are re-read whenever notes change.
        val prefs = currentState<Preferences>()
        val context = LocalContext.current
        val storedConfig = prefs.toWidgetPreferences(context).enforceVariantConstraints(WidgetVariant.NOTE)
        // Until a note is saved, show the look the configure screen starts from.
        val config = if (storedConfig.noteIds.isEmpty()) storedConfig.withNoteWidgetDefaults() else storedConfig
        val notes = NotesRoomStore(context).getByIds(config.noteIds)
        val note = notes.singleOrNull()

        val size = LocalSize.current
        val widthDp = WidgetLayoutUtils.resolveOr(size.width, DEFAULT_WIDTH_DP.dp)
        val heightDp = WidgetLayoutUtils.resolveOr(size.height, DEFAULT_HEIGHT_DP.dp)
        val resources = context.resources
        val density = resources.displayMetrics.density
        val isDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        // Identical unless the background follows the system theme.
        val dayColors = NoteWidgetColors.forWidget(config, isSystemDark = false)
        val nightColors = NoteWidgetColors.forWidget(config, isSystemDark = true)

        val backgroundModifier =
            when {
                config.backgroundAlpha <= 0f -> GlanceModifier
                // Day/night colors let the launcher switch the card with the system theme.
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    GlanceModifier
                        .background(WidgetMaterialYou.backgroundProvider(config, dayColors.background, nightColors.background))
                        .cornerRadius(config.borderRadiusDp.dp)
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
                                cornerRadiusPx = config.borderRadiusDp * density,
                            ),
                        ),
                    )
            }

        if (notes.size > 1) {
            NoteList(
                context = context,
                notes = notes,
                backgroundModifier = backgroundModifier,
                textScale = NoteWidgetDimens.textScale(config),
                dayColors = dayColors,
                nightColors = nightColors,
            )
            return
        }

        Column(
            modifier =
                GlanceModifier
                    .fillMaxSize()
                    .then(backgroundModifier)
                    .padding(NoteWidgetDimens.CONTENT_PADDING)
                    .clickable(
                        onClick = clickAction(context, note, appWidgetId),
                        rippleOverride = android.R.color.transparent,
                    ),
        ) {
            NoteContent(
                context = context,
                note = note,
                hasSelectedNote = config.noteIds.isNotEmpty(),
                heightDp = heightDp.value,
                fontScale = resources.configuration.fontScale,
                textScale = NoteWidgetDimens.textScale(config),
                dayColors = dayColors,
                nightColors = nightColors,
            )
        }
    }

    /** Several notes as scrolling rows, each opening its own note. */
    @Composable
    private fun NoteList(
        context: Context,
        notes: List<NoteInfo>,
        backgroundModifier: GlanceModifier,
        textScale: Float,
        dayColors: NoteWidgetColors,
        nightColors: NoteWidgetColors,
    ) {
        val dividerColor =
            DayNightColorProvider(
                day = dayColors.title.copy(alpha = AtAGlanceWidgetDimens.DIVIDER_ALPHA),
                night = nightColors.title.copy(alpha = AtAGlanceWidgetDimens.DIVIDER_ALPHA),
            )
        val lastId = notes.last().noteId
        Column(modifier = GlanceModifier.fillMaxSize().then(backgroundModifier)) {
            LazyColumn(
                modifier =
                    GlanceModifier
                        .fillMaxSize()
                        .padding(
                            horizontal = NoteWidgetDimens.LIST_HORIZONTAL_PADDING,
                            vertical = NoteWidgetDimens.LIST_VERTICAL_PADDING,
                        ),
            ) {
                items(notes, itemId = { it.noteId }) { note ->
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        NoteListRow(context, note, textScale, dayColors, nightColors)
                        if (note.noteId != lastId) {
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

    @Composable
    private fun NoteListRow(
        context: Context,
        note: NoteInfo,
        textScale: Float,
        dayColors: NoteWidgetColors,
        nightColors: NoteWidgetColors,
    ) {
        val preview = NoteWidgetDimens.rowPreview(note.markdownContent)
        Column(
            modifier =
                GlanceModifier
                    .fillMaxWidth()
                    .padding(vertical = AtAGlanceWidgetDimens.ROW_VERTICAL_PADDING)
                    .clickable(onClick = openNoteAction(context, note)),
        ) {
            Text(
                text = note.title.ifBlank { context.getString(R.string.notes_untitled) },
                style =
                    TextStyle(
                        color = DayNightColorProvider(day = dayColors.title, night = nightColors.title),
                        fontSize = AtAGlanceWidgetDimens.TITLE_FONT_SIZE * textScale,
                        fontWeight = FontWeight.Medium,
                    ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(AtAGlanceWidgetDimens.TEXT_SPACING))
            Text(
                text = preview.ifEmpty { context.getString(R.string.notes_empty_note_subtext) },
                style =
                    TextStyle(
                        color =
                            if (preview.isEmpty()) {
                                DayNightColorProvider(day = dayColors.placeholder, night = nightColors.placeholder)
                            } else {
                                DayNightColorProvider(day = dayColors.body, night = nightColors.body)
                            },
                        fontSize = AtAGlanceWidgetDimens.SUBTITLE_FONT_SIZE * textScale,
                    ),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun NoteContent(
        context: Context,
        note: NoteInfo?,
        hasSelectedNote: Boolean,
        heightDp: Float,
        fontScale: Float,
        textScale: Float,
        dayColors: NoteWidgetColors,
        nightColors: NoteWidgetColors,
    ) {
        val placeholderStyle =
            TextStyle(
                color = DayNightColorProvider(day = dayColors.placeholder, night = nightColors.placeholder),
                fontSize = NoteWidgetDimens.BODY_FONT_SIZE * textScale,
            )
        if (note == null) {
            Text(
                text =
                    context.getString(
                        if (hasSelectedNote) R.string.widget_note_deleted else R.string.widget_note_picker_title,
                    ),
                style = placeholderStyle,
            )
            return
        }

        val title = note.title.takeIf { it.isNotBlank() }
        if (title != null) {
            Text(
                text = title,
                style =
                    TextStyle(
                        color = DayNightColorProvider(day = dayColors.title, night = nightColors.title),
                        fontSize = NoteWidgetDimens.TITLE_FONT_SIZE * textScale,
                        fontWeight = FontWeight.Medium,
                    ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(NoteWidgetDimens.TITLE_BODY_SPACING))
        }
        val maxLines = NoteWidgetDimens.bodyMaxLines(heightDp, hasTitle = title != null, fontScale = fontScale * textScale)
        val body = NoteWidgetDimens.bodyText(note.markdownContent, maxLines)
        if (body.isBlank()) {
            Text(text = context.getString(R.string.notes_empty_note_subtext), style = placeholderStyle, maxLines = 1)
        } else {
            Text(
                text = body,
                style =
                    TextStyle(
                        color = DayNightColorProvider(day = dayColors.body, night = nightColors.body),
                        fontSize = NoteWidgetDimens.BODY_FONT_SIZE * textScale,
                    ),
                maxLines = maxLines,
            )
        }
    }

    private fun openNoteAction(
        context: Context,
        note: NoteInfo,
    ): Action =
        // Straight to MainActivity, not through WidgetActionActivity: that trampoline shares
        // MainActivity's task, so when Quick Search was still in the background its old task
        // came forward on the search screen instead of the note. CLEAR_TASK starts the editor
        // fresh rather than showing the old task's screen and then sliding to the note.
        actionStartActivity(
            OverlayModeController.createMainActivityIntent(
                context = context,
                openSettings = true,
                settingsDetailType = SettingsDetailType.NOTE_EDITOR,
                noteId = note.noteId,
                returnToOverlay = false,
            ).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )

    /** Opens the note, or the note picker when no note is set or all were deleted. */
    private fun clickAction(
        context: Context,
        note: NoteInfo?,
        appWidgetId: Int,
    ): Action =
        if (note != null) {
            openNoteAction(context, note)
        } else {
            actionStartActivity(
                Intent(context, SearchWidgetConfigureActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    // A task of its own, so finishing it returns to the home screen, not Quick Search.
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                },
            )
        }
}
