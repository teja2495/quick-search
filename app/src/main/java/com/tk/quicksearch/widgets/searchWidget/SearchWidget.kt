package com.tk.quicksearch.widgets.searchWidget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.background
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.app.MainActivity
import com.tk.quicksearch.media.MediaCommand
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.widgets.customButtonsWidget.CustomButtonsWidgetMediaAction
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.WidgetActionActivity
import com.tk.quicksearch.widgets.customButtonsWidget.playPauseIconRes
import com.tk.quicksearch.widgets.customButtonsWidget.rememberWidgetButtonIcon
import com.tk.quicksearch.widgets.utils.BorderColorOption
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.WidgetVariant
import com.tk.quicksearch.widgets.utils.WidgetBitmapUtils
import com.tk.quicksearch.widgets.utils.WidgetColorUtils
import com.tk.quicksearch.widgets.utils.WidgetDefaults
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import com.tk.quicksearch.widgets.utils.WidgetTheme
import com.tk.quicksearch.widgets.utils.applyWidgetPreferences
import com.tk.quicksearch.widgets.utils.enforceVariantConstraints
import com.tk.quicksearch.widgets.utils.toWidgetPreferences
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val MIN_RENDERABLE_WIDTH_DP = 48f
internal const val DEFAULT_FLOAT_COMPARISON_EPSILON = 0.001f

class SearchWidget(
    private val variant: WidgetVariant = WidgetVariant.STANDARD,
) : GlanceAppWidget() {
    companion object {
        const val EXTRA_START_VOICE_SEARCH = "com.tk.quicksearch.extra.START_VOICE_SEARCH"
        const val EXTRA_MIC_ACTION = "com.tk.quicksearch.extra.MIC_ACTION"

        /** Drawn at until the host reports the placed widget's size. */
        val DEFAULT_SIZE = DpSize(WidgetLayoutUtils.DEFAULT_WIDTH_DP.dp, WidgetLayoutUtils.DEFAULT_HEIGHT_DP.dp)
    }

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent { WidgetBody() }
    }

    @Composable
    private fun WidgetBody() {
        val prefs = currentState<Preferences>()
        val context = LocalContext.current
        val config = prefs.toWidgetPreferences(context).enforceVariantConstraints(variant)
        val widgetSize = LocalSize.current
        val defaultWidth = WidgetLayoutUtils.DEFAULT_WIDTH_DP.dp
        val defaultHeight = WidgetLayoutUtils.DEFAULT_HEIGHT_DP.dp
        val widgetPadding = 0.dp
        val resolvedWidth = WidgetLayoutUtils.resolveOr(widgetSize.width, defaultWidth)
        val widthDp = (resolvedWidth.value.finiteOr(defaultWidth.value)).dp
        val isNarrowWidth = widthDp <= WidgetLayoutUtils.TWO_COLUMN_WIDTH_DP.dp
        val displayedWidthDp = widthDp - (widgetPadding * 2)
        val outerHorizontalPadding =
            computeSafeOuterHorizontalPadding(
                widthDp = widthDp,
                requestedPaddingDp = config.internalHorizontalPaddingDp,
            )
        val verticalInset = config.internalVerticalPaddingDp.finiteOr(0f).dp
        val customButtons = config.customButtons.filterNotNull()
        // The Custom Buttons widget grows a row at a time when the widget is tall enough; the
        // search bar keeps a fixed height regardless of grid size.
        val customButtonsGrid =
            if (variant == WidgetVariant.CUSTOM_BUTTONS_ONLY) {
                customButtonsGridFor(
                    widthDp = widthDp,
                    outerHorizontalPadding = outerHorizontalPadding,
                    // The bar is drawn at its height minus twice the inset, so this keeps the drawn bar
                    // inside the widget.
                    availableHeight =
                        WidgetLayoutUtils.resolveOr(widgetSize.height, defaultHeight) + verticalInset * 2,
                    count = customButtons.size,
                    iconSize = (20f * config.iconSizeScale).dp,
                )
            } else {
                null
            }
        val heightDp = customButtonsGrid?.barHeight ?: defaultHeight
        val displayedHeightDp = heightDp - (widgetPadding * 2)
        val renderedBarWidthDp = (displayedWidthDp - (outerHorizontalPadding * 2)).coerceAtLeast(1.dp)
        val renderedBarHeightDp = (displayedHeightDp - (verticalInset * 2)).coerceAtLeast(1.dp)

        val density = context.resources.displayMetrics.density
        val widthPx = (renderedBarWidthDp.value * density).roundToInt().coerceAtLeast(1)
        val heightPx = (renderedBarHeightDp.value * density).roundToInt().coerceAtLeast(1)
        val borderWidthPx = (config.borderWidthDp * density).roundToInt()
        val cornerRadiusPx = config.borderRadiusDp * density
        val colors = calculateColors(config, borderWidthPx)

        val hasDefaultBackground = isDefaultBackgroundStyle(config)
        val useDynamicSystemBackground =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                config.theme == WidgetTheme.SYSTEM &&
                config.backgroundColor == null &&
                !config.useDeviceThemeBackground
        // Arbitrary colors are not reliably applied by launchers through a Glance
        // ColorProvider. Render custom borders into the background bitmap instead.
        val useResourceBackedBackground =
            useDynamicSystemBackground && config.borderColorOption != BorderColorOption.CUSTOM

        val backgroundBitmap =
            if (!hasDefaultBackground && !useResourceBackedBackground) {
                WidgetBitmapUtils.createWidgetBitmap(
                    widthPx = widthPx,
                    heightPx = heightPx,
                    backgroundColor = colors.backgroundColor,
                    borderColor = colors.borderColor,
                    borderWidthPx = borderWidthPx,
                    cornerRadiusPx = cornerRadiusPx,
                )
            } else {
                null
            }

        val launchIntent = createLaunchIntent(context)
        // The assistant opens from an invisible activity so the search screen doesn't flash first.
        val voiceLaunchIntent =
            if (config.micAction == MicAction.DIGITAL_ASSISTANT) {
                AssistantLaunchActivity.createIntent(context)
            } else {
                createLaunchIntent(
                    context = context,
                    startVoiceSearch = true,
                    micAction = config.micAction,
                )
            }

        when (variant) {
            WidgetVariant.STANDARD ->
                WidgetContent(
                    widthDp = widthDp,
                    heightDp = displayedHeightDp, // Pass displayed height for strict sizing
                    backgroundBitmap = backgroundBitmap,
                    useDefaultBackground = hasDefaultBackground,
                    textIconColor = colors.textIconColor,
                    textIconColorProvider = colors.textIconColorProvider,
                    backgroundColorProvider = colors.backgroundColorProvider,
                    borderColorProvider = colors.borderColorProvider,
                    borderWidthDp = config.borderWidthDp.dp,
                    cornerRadius = config.borderRadiusDp.dp,
                    iconSize = (20f * config.iconSizeScale).dp,
                    // Hide label only when width is very narrow (≈2 columns) to keep icon visible
                    showLabel = config.showLabel && !isNarrowWidth,
                    showSearchIcon = config.showSearchIcon,
                    showMicIcon = config.micAction != MicAction.OFF,
                    // Force left alignment for icons when the widget collapses to ~2 columns.
                    iconAlignLeft = config.iconAlignLeft || isNarrowWidth,
                    internalHorizontalPaddingDp = config.internalHorizontalPaddingDp,
                    internalVerticalPaddingDp = config.internalVerticalPaddingDp,
                    launchIntent = launchIntent,
                    voiceLaunchIntent = voiceLaunchIntent,
                    customButtons = customButtons,
                )
            WidgetVariant.CUSTOM_BUTTONS_ONLY ->
                CustomButtonsOnlyWidgetContent(
                    widthDp = widthDp,
                    heightDp = displayedHeightDp,
                    backgroundBitmap = backgroundBitmap,
                    useDefaultBackground = hasDefaultBackground,
                    textIconColor = colors.textIconColor,
                    textIconColorProvider = colors.textIconColorProvider,
                    backgroundColorProvider = colors.backgroundColorProvider,
                    borderColorProvider = colors.borderColorProvider,
                    borderWidthDp = config.borderWidthDp.dp,
                    cornerRadius = config.borderRadiusDp.dp,
                    iconSize = (20f * config.iconSizeScale).dp,
                    internalHorizontalPaddingDp = config.internalHorizontalPaddingDp,
                    internalVerticalPaddingDp = config.internalVerticalPaddingDp,
                    customButtons = customButtons,
                    grid = customButtonsGrid ?: WidgetLayoutUtils.CustomButtonsGrid(columns = 0, rows = 1),
                )
            // Rendered by MediaControlsWidget, NoteWidget and AtAGlanceWidget; SearchWidget is never bound to those providers.
            WidgetVariant.MEDIA_CONTROLS,
            WidgetVariant.NOTE,
            WidgetVariant.AT_A_GLANCE,
            -> Unit
        }
    }

    private data class WidgetColors(
        val backgroundColor: Color,
        val borderColor: Color?,
        val textIconColor: Color,
        val backgroundColorProvider: ColorProvider = ColorProvider(backgroundColor),
        val borderColorProvider: ColorProvider? = borderColor?.let(::ColorProvider),
        val textIconColorProvider: ColorProvider = ColorProvider(textIconColor),
    )

    @Composable
    private fun calculateColors(
        config: WidgetPreferences,
        borderWidthPx: Int,
    ): WidgetColors {
        val context = LocalContext.current
        val isSystemInDarkTheme =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        // Determine effective theme based on user selection
        val effectiveTheme =
            when (config.theme) {
                WidgetTheme.SYSTEM -> if (isSystemInDarkTheme) WidgetTheme.DARK else WidgetTheme.LIGHT
                else -> config.theme
            }

        val customBackgroundColor = config.backgroundColor?.let(::Color)
        val deviceThemeBackgroundColorRes =
            if (config.useDeviceThemeBackground) {
                deviceThemeBackgroundColorRes(config.backgroundAlpha)
            } else {
                null
            }
        val deviceThemeBackgroundColor =
            deviceThemeBackgroundColorRes?.let { colorRes ->
                Color(ContextCompat.getColor(context, colorRes))
            }
        val resolvedCustomBackgroundColor = deviceThemeBackgroundColor ?: customBackgroundColor
        val useDynamicSystemColors =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                config.theme == WidgetTheme.SYSTEM &&
                resolvedCustomBackgroundColor == null
        val backgroundColor =
            resolvedCustomBackgroundColor?.copy(alpha = config.backgroundAlpha)
                ?: WidgetColorUtils.getBackgroundColor(
                    effectiveTheme,
                    config.backgroundAlpha,
                )
        val borderColor =
            if (borderWidthPx > 0) {
                if (config.borderColorOption == BorderColorOption.DEVICE_THEME && deviceThemeBackgroundColor != null) {
                    deviceThemeBackgroundColor.copy(alpha = config.borderAlpha.coerceAtMost(0.4f))
                } else {
                    WidgetColorUtils.getBorderColor(
                        config.borderColor,
                        config.borderAlpha,
                        effectiveTheme,
                        config.borderColorOption,
                    )
                }
            } else {
                null
            }
        val textIconColor =
            WidgetColorUtils.getTextIconColor(
                config.theme,
                config.backgroundAlpha,
                config.textIconColorOverride,
                customBackgroundColor = resolvedCustomBackgroundColor,
                isSystemInDarkTheme,
            )

        return WidgetColors(
            backgroundColor = backgroundColor,
            borderColor = borderColor,
            textIconColor = textIconColor,
            backgroundColorProvider =
                if (deviceThemeBackgroundColorRes != null) {
                    ColorProvider(deviceThemeBackgroundColorRes)
                } else if (useDynamicSystemColors) {
                    DayNightColorProvider(
                        day = WidgetColorUtils.getBackgroundColor(WidgetTheme.LIGHT, config.backgroundAlpha),
                        night = WidgetColorUtils.getBackgroundColor(WidgetTheme.DARK, config.backgroundAlpha),
                    )
                } else {
                    ColorProvider(backgroundColor)
                },
            borderColorProvider =
                if (borderWidthPx > 0) {
                    if (useDynamicSystemColors && config.borderColorOption != BorderColorOption.CUSTOM) {
                        val lightBackground = WidgetColorUtils.getBackgroundColor(WidgetTheme.LIGHT, config.backgroundAlpha)
                        val darkBackground = WidgetColorUtils.getBackgroundColor(WidgetTheme.DARK, config.backgroundAlpha)
                        DayNightColorProvider(
                            day =
                                WidgetColorUtils.getBorderColor(
                                    config.borderColor,
                                    config.borderAlpha,
                                    WidgetTheme.LIGHT,
                                    config.borderColorOption,
                                ).compositeOver(lightBackground),
                            night =
                                WidgetColorUtils.getBorderColor(
                                    config.borderColor,
                                    config.borderAlpha,
                                    WidgetTheme.DARK,
                                    config.borderColorOption,
                                ).compositeOver(darkBackground),
                        )
                    } else {
                        borderColor?.let(::ColorProvider)
                    }
                } else {
                    null
                },
            textIconColorProvider =
                if (useDynamicSystemColors && config.textIconColorOverride == TextIconColorOverride.THEME) {
                    DayNightColorProvider(
                        day =
                            WidgetColorUtils.getTextIconColor(
                                WidgetTheme.LIGHT,
                                config.backgroundAlpha,
                                config.textIconColorOverride,
                            ),
                        night =
                            WidgetColorUtils.getTextIconColor(
                                WidgetTheme.DARK,
                                config.backgroundAlpha,
                                config.textIconColorOverride,
                            ),
                    )
                } else {
                    ColorProvider(textIconColor)
                },
        )
    }

    private fun createLaunchIntent(
        context: Context,
        startVoiceSearch: Boolean = false,
        micAction: MicAction = MicAction.DEFAULT_VOICE_SEARCH,
    ): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_START_VOICE_SEARCH, startVoiceSearch)
            putExtra(EXTRA_MIC_ACTION, micAction.value)
        }
}
