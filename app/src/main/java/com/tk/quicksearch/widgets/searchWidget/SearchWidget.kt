package com.tk.quicksearch.widgets.searchWidget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.unit.ColorProvider
import com.tk.quicksearch.R
import com.tk.quicksearch.app.MainActivity
import com.tk.quicksearch.widgets.utils.BorderColorOption
import com.tk.quicksearch.widgets.utils.TextIconColorOverride
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.WidgetVariant
import com.tk.quicksearch.widgets.utils.WidgetBitmapUtils
import com.tk.quicksearch.widgets.utils.WidgetColorUtils
import com.tk.quicksearch.widgets.utils.WidgetLayoutUtils
import com.tk.quicksearch.widgets.utils.WidgetTheme
import com.tk.quicksearch.widgets.utils.enforceVariantConstraints
import com.tk.quicksearch.widgets.utils.toWidgetPreferences
import com.tk.quicksearch.widgets.utils.withSearchBarDefaults
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.widgets.utils.WidgetAccent
import com.tk.quicksearch.widgets.utils.OuterLayerColor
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
        val storedConfig = prefs.toWidgetPreferences(context).enforceVariantConstraints(variant)
        // The app's accent; the widgets redraw when it changes.
        val accent = WidgetAccent.resolve(context)
        // Until it is configured, a search bar draws with the same defaults its settings start from.
        val config =
            if (variant == WidgetVariant.STANDARD && prefs.asMap().isEmpty()) {
                storedConfig.withSearchBarDefaults(
                    useAccent = WidgetAccent.readsWallpaper(context),
                    appThemeMode = UiPreferences(context).getAppThemeMode(),
                )
            } else {
                storedConfig
            }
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
        // The search bar sits inside a pill with its side buttons (the mic, or with the mic off each
        // custom button) in their own containers beside it, so the bar is that much smaller.
        val isSearchBar = variant == WidgetVariant.STANDARD
        val showMic = config.micAction != MicAction.OFF
        val searchIconSize = (WidgetLayoutUtils.SEARCH_BAR_ICON_BASE_DP * config.iconSizeScale).dp
        // Hide label only when width is very narrow (≈2 columns) to keep icon visible
        val showSearchLabel = config.showLabel && !isNarrowWidth
        val searchBarButtons =
            if (isSearchBar) {
                customButtons.take(
                    WidgetLayoutUtils.searchShortcutCapacity(
                        widgetWidth = widthDp,
                        innerWidth = widthDp - outerHorizontalPadding * 2,
                        showLabel = showSearchLabel,
                        showSearchIcon = config.showSearchIcon,
                        iconSize = searchIconSize,
                        showMic = showMic,
                    ),
                )
            } else {
                emptyList()
            }
        val sideButtonCount = if (!isSearchBar) 0 else if (showMic) 1 else searchBarButtons.size
        val groupPadding = if (isSearchBar) WidgetLayoutUtils.searchGroupPadding else 0.dp
        val groupHeightDp = (displayedHeightDp - (verticalInset * 2)).coerceAtLeast(1.dp)
        val renderedBarHeightDp = (groupHeightDp - groupPadding * 2).coerceAtLeast(1.dp)
        val sideButtonsReserve =
            WidgetLayoutUtils.searchActionLayout(renderedBarHeightDp).sideButtonReserve * sideButtonCount
        val renderedBarWidthDp =
            (displayedWidthDp - (outerHorizontalPadding * 2) - groupPadding * 2 - sideButtonsReserve)
                .coerceAtLeast(1.dp)

        val density = context.resources.displayMetrics.density
        val widthPx = (renderedBarWidthDp.value * density).roundToInt().coerceAtLeast(1)
        val heightPx = (renderedBarHeightDp.value * density).roundToInt().coerceAtLeast(1)
        val borderWidthPx = (config.borderWidthDp * density).roundToInt()
        // On the search bar the outer pill takes the corner radius and everything inside stays
        // concentric with it.
        val cornerRadiusPx =
            if (isSearchBar) {
                WidgetLayoutUtils.searchInnerCornerRadius(config.borderRadiusDp.dp, groupHeightDp).value * density
            } else {
                config.borderRadiusDp * density
            }
        val groupCornerRadiusPx =
            WidgetLayoutUtils.searchGroupCornerRadius(config.borderRadiusDp.dp, groupHeightDp).value * density
        val groupWidthPx =
            ((displayedWidthDp - (outerHorizontalPadding * 2)).coerceAtLeast(1.dp).value * density)
                .roundToInt()
                .coerceAtLeast(1)
        val groupHeightPx = (groupHeightDp.value * density).roundToInt().coerceAtLeast(1)
        val colors = calculateColors(config, borderWidthPx, accent)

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

        // On the search bar the border goes around the pill holding the bar and side buttons, not
        // around the bar and buttons themselves.
        val barBorderColor = if (isSearchBar) null else colors.borderColor
        val barBorderWidthPx = if (isSearchBar) 0 else borderWidthPx
        val backgroundBitmap =
            if (!hasDefaultBackground && !useResourceBackedBackground) {
                WidgetBitmapUtils.createWidgetBitmap(
                    widthPx = widthPx,
                    heightPx = heightPx,
                    backgroundColor = colors.backgroundColor,
                    borderColor = barBorderColor,
                    borderWidthPx = barBorderWidthPx,
                    cornerRadiusPx = cornerRadiusPx,
                )
            } else {
                null
            }
        // The pill is the theme background at half its opacity, so the background opacity slider
        // changes it too. The color is drawn into the bitmap: a tint drops the color's alpha.
        val groupFillBitmap =
            if (isSearchBar) {
                WidgetBitmapUtils.createWidgetBitmap(
                    widthPx = groupWidthPx,
                    heightPx = groupHeightPx,
                    backgroundColor =
                        (colors.outerLayerColor ?: colors.backgroundColor)
                            .copy(alpha = colors.backgroundColor.alpha * SEARCH_GROUP_FILL_ALPHA),
                    borderColor = null,
                    borderWidthPx = 0,
                    cornerRadiusPx = groupCornerRadiusPx,
                )
            } else {
                null
            }
        val groupBorderBitmap =
            if (isSearchBar && borderWidthPx > 0 && colors.borderColor != null) {
                WidgetBitmapUtils.createWidgetBitmap(
                    widthPx = groupWidthPx,
                    heightPx = groupHeightPx,
                    backgroundColor = Color.Transparent,
                    borderColor = colors.borderColor,
                    borderWidthPx = borderWidthPx,
                    cornerRadiusPx = groupCornerRadiusPx,
                )
            } else {
                null
            }
        val sideButtonBackgroundBitmap =
            if (sideButtonCount > 0 && !hasDefaultBackground && !useResourceBackedBackground) {
                WidgetBitmapUtils.createWidgetBitmap(
                    widthPx = heightPx,
                    heightPx = heightPx,
                    backgroundColor = colors.backgroundColor,
                    borderColor = null,
                    borderWidthPx = 0,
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
                    sideButtonBackgroundBitmap = sideButtonBackgroundBitmap,
                    groupFillBitmap = groupFillBitmap,
                    groupBorderBitmap = groupBorderBitmap,
                    useDefaultBackground = hasDefaultBackground,
                    textIconColor = colors.textIconColor,
                    textIconColorProvider = colors.textIconColorProvider,
                    searchIconColorProvider = colors.searchIconColorProvider,
                    backgroundColorProvider = colors.backgroundColorProvider,
                    cornerRadius = config.borderRadiusDp.dp,
                    iconSize = searchIconSize,
                    showLabel = showSearchLabel,
                    showSearchIcon = config.showSearchIcon,
                    showMicIcon = showMic,
                    // Force left alignment for icons when the widget collapses to ~2 columns.
                    iconAlignLeft = config.iconAlignLeft || isNarrowWidth,
                    internalHorizontalPaddingDp = config.internalHorizontalPaddingDp,
                    internalVerticalPaddingDp = config.internalVerticalPaddingDp,
                    launchIntent = launchIntent,
                    voiceLaunchIntent = voiceLaunchIntent,
                    customButtons = searchBarButtons,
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
        val searchIconColorProvider: ColorProvider = textIconColorProvider,
        /** The outer layer's opaque color when it isn't the background's; drawn at the background's opacity. */
        val outerLayerColor: Color? = null,
    )

    @Composable
    private fun calculateColors(
        config: WidgetPreferences,
        borderWidthPx: Int,
        widgetAccent: WidgetAccent?,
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
        val resolvedAccent = widgetAccent ?: WidgetAccent.System
        val fixedAccent = resolvedAccent as? WidgetAccent.Fixed

        fun accent(onDarkBackground: Boolean): Color = resolvedAccent.color(context, onDarkBackground)
        val isDarkBackground =
            resolvedCustomBackgroundColor?.let { it.luminance() < 0.5f } ?: (effectiveTheme == WidgetTheme.DARK)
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
                        accentColor = accent(isDarkBackground),
                    )
                }
            } else {
                null
            }
        val themeTextIconColor =
            WidgetColorUtils.getTextIconColor(
                config.theme,
                config.backgroundAlpha,
                config.textIconColorOverride,
                customBackgroundColor = resolvedCustomBackgroundColor,
                isSystemInDarkTheme,
            )
        val usesAccentText = config.textIconColorOverride == TextIconColorOverride.ACCENT
        // Accent text takes the accent shade that reads where the theme would put white or black.
        val textIconColor =
            if (usesAccentText) accent(themeTextIconColor.luminance() > 0.5f) else themeTextIconColor
        val textIconFollowsSystem =
            useDynamicSystemColors && config.textIconColorOverride == TextIconColorOverride.THEME

        val searchIconColorRes =
            WidgetColorUtils.searchIconAccentColorRes(
                textIconColor = themeTextIconColor,
                followsSystem = useDynamicSystemColors && (textIconFollowsSystem || usesAccentText),
            )
        return WidgetColors(
            backgroundColor = backgroundColor,
            borderColor = borderColor,
            textIconColor = textIconColor,
            outerLayerColor =
                if (config.outerLayerColor == OuterLayerColor.ACCENT) accent(isDarkBackground) else null,
            searchIconColorProvider =
                when {
                    fixedAccent == null -> ColorProvider(searchIconColorRes)
                    useDynamicSystemColors && (textIconFollowsSystem || usesAccentText) ->
                        DayNightColorProvider(day = accent(false), night = accent(true))
                    else -> ColorProvider(accent(themeTextIconColor.luminance() > 0.5f))
                },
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
                                    accentColor = accent(onDarkBackground = false),
                                ).compositeOver(lightBackground),
                            night =
                                WidgetColorUtils.getBorderColor(
                                    config.borderColor,
                                    config.borderAlpha,
                                    WidgetTheme.DARK,
                                    config.borderColorOption,
                                    accentColor = accent(onDarkBackground = true),
                                ).compositeOver(darkBackground),
                        )
                    } else {
                        borderColor?.let(::ColorProvider)
                    }
                } else {
                    null
                },
            textIconColorProvider =
                if (useDynamicSystemColors && usesAccentText) {
                    if (fixedAccent == null) {
                        // A resource, so the launcher switches the accent shade with dark mode.
                        ColorProvider(R.color.quick_search_widget_search_accent)
                    } else {
                        DayNightColorProvider(day = accent(false), night = accent(true))
                    }
                } else if (textIconFollowsSystem) {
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

/** Opacity of the search bar's outer pill relative to the theme background. */
private const val SEARCH_GROUP_FILL_ALPHA = 0.5f
