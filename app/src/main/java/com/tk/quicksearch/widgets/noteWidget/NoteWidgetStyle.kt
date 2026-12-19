package com.tk.quicksearch.widgets.noteWidget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tk.quicksearch.search.notes.NotesTextUtils
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.WidgetTheme
import com.tk.quicksearch.widgets.utils.WidgetMaterialYou
import com.tk.quicksearch.widgets.utils.usesMaterialYou
import kotlin.math.floor

/** Shared by the placed widget and the configure-screen preview so both render the same card. */
internal object NoteWidgetDimens {
    val CONTENT_PADDING = 16.dp

    /** Around the rows when several notes are listed; with the rows' own 12dp, 20dp on every side. */
    val LIST_HORIZONTAL_PADDING = 20.dp
    val LIST_VERTICAL_PADDING = 8.dp
    val TITLE_BODY_SPACING = 6.dp
    val TITLE_FONT_SIZE = 16.sp
    val BODY_FONT_SIZE = 14.sp

    /** The Note widget's 100% text size, relative to the font sizes it shares with the other widgets. */
    private const val BASE_TEXT_SCALE = 1.15f

    /** Multiplier for the Note widget's fonts at its text size setting. */
    fun textScale(config: WidgetPreferences): Float = config.textScale * BASE_TEXT_SCALE

    /** Line height of the widget text relative to its font size, rounded up so lines never clip. */
    private const val LINE_HEIGHT_MULTIPLIER = 1.3f

    /** Longer bodies are cut before they reach RemoteViews, which caps how much a widget can hold. */
    private const val MAX_BODY_CHARS = 1500

    private const val MAX_ROW_PREVIEW_CHARS = 200

    /** Height of the preview card, roughly that of the default 2-row widget on a phone launcher. */
    val PREVIEW_HEIGHT = 170.dp

    const val DEFAULT_CORNER_RADIUS_DP = 24f
    const val DEFAULT_BACKGROUND_ALPHA = 0.6f

    /** How many body lines fit under the title in a card of [heightDp]. */
    fun bodyMaxLines(
        heightDp: Float,
        hasTitle: Boolean,
        fontScale: Float,
    ): Int {
        val titleHeight =
            if (hasTitle) {
                TITLE_FONT_SIZE.value * fontScale * LINE_HEIGHT_MULTIPLIER + TITLE_BODY_SPACING.value
            } else {
                0f
            }
        val available = heightDp - CONTENT_PADDING.value * 2 - titleHeight
        val lineHeight = BODY_FONT_SIZE.value * fontScale * LINE_HEIGHT_MULTIPLIER
        return floor(available / lineHeight).toInt().coerceAtLeast(1)
    }

    fun bodyText(
        markdownContent: String,
        maxLines: Int,
    ): String = NotesTextUtils.firstLinesPreview(markdownContent, maxLines).take(MAX_BODY_CHARS)

    /** One-line preview under a note's title when the widget lists several. */
    fun rowPreview(markdownContent: String): String =
        markdownContent.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(MAX_ROW_PREVIEW_CHARS).orEmpty()
}

/** Note widget colors; the transparency setting applies to [background]. */
internal data class NoteWidgetColors(
    val background: Color,
    val title: Color,
    val body: Color,
    val placeholder: Color,
) {
    companion object {
        private const val BODY_ALPHA = 0.75f
        private const val PLACEHOLDER_ALPHA = 0.5f

        /**
         * Colors for [config]'s background and text choices while the system is in [isSystemDark]
         * mode. Only the System and Material You backgrounds depend on the system mode. Pass [context]
         * for the real Material You color, as previews do; placed widgets draw it from a resource. Automatic text
         * ([TextIconColorOverride.THEME]) is white or black, whichever reads on the background.
         */
        fun forWidget(
            config: WidgetPreferences,
            isSystemDark: Boolean,
            context: Context? = null,
        ): NoteWidgetColors {
            val materialYou = config.usesMaterialYou
            val customBackground = if (materialYou) null else config.backgroundColor?.let(::Color)
            val isDark =
                when {
                    materialYou -> isSystemDark
                    customBackground != null -> customBackground.luminance() < 0.5f
                    config.theme == WidgetTheme.LIGHT -> false
                    config.theme == WidgetTheme.DARK -> true
                    else -> isSystemDark
                }
            val content =
                when (config.textIconColorOverride) {
                    TextIconColorOverride.WHITE -> AppColors.WidgetTextLight
                    TextIconColorOverride.BLACK -> AppColors.WidgetTextDark
                    TextIconColorOverride.THEME, TextIconColorOverride.ACCENT -> if (isDark) AppColors.WidgetTextLight else AppColors.WidgetTextDark
                }
            val background =
                customBackground
                    ?: context?.takeIf { materialYou }?.let { WidgetMaterialYou.surface(it, isSystemDark) }
                    ?: if (isDark) AppColors.WidgetBackgroundDark else AppColors.WidgetBackgroundLight
            return NoteWidgetColors(
                background = background.copy(alpha = config.backgroundAlpha),
                title = content,
                body = content.copy(alpha = BODY_ALPHA),
                placeholder = content.copy(alpha = PLACEHOLDER_ALPHA),
            )
        }
    }
}

/** Starting look for a newly placed Note widget: a system-themed, partly transparent card. */
internal fun WidgetPreferences.withNoteWidgetDefaults(): WidgetPreferences =
    copy(
        theme = WidgetTheme.SYSTEM,
        backgroundColor = null,
        textIconColorOverride = TextIconColorOverride.THEME,
        customTextIconColor = null,
        borderRadiusDp = NoteWidgetDimens.DEFAULT_CORNER_RADIUS_DP,
        backgroundAlpha = NoteWidgetDimens.DEFAULT_BACKGROUND_ALPHA,
    )
