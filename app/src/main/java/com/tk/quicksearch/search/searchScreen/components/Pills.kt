package com.tk.quicksearch.search.searchScreen.components

import com.tk.quicksearch.shared.ui.components.AppButtonTone
import androidx.compose.ui.graphics.RectangleShape
import com.tk.quicksearch.search.searchScreen.insetCardBackdrop
import com.tk.quicksearch.search.searchScreen.insetCardBackground
import android.content.Intent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.floor
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.tools.tickTick.TickTickTaskHandler
import androidx.core.graphics.drawable.toBitmap
import com.tk.quicksearch.R
import com.tk.quicksearch.overlay.overlayCard
import com.tk.quicksearch.searchEngines.engineStrip.SearchEngineSectionConstants
import com.tk.quicksearch.searchEngines.engineStrip.ToolActionButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.ui.theme.pressMorphButtonShape
import com.tk.quicksearch.shared.ui.components.ConnectedButtonRow

private val QuickActionIconSize = 16.dp

private val QuickActionMinFontSize = 10.sp

/** Auto-size step in sp, shared by the labels and the size they report to [QuickActionLabelSizing]. */
private const val AutoSizeStep = 0.25f

/** Container opacity of the search quick actions (50% transparent). */
private const val QuickActionTranslucentAlpha = 0.5f

/** How far a dark-mode pill steps up from what it sits on, so it reads as raised. */
private const val DARK_PILL_LIFT = 0.14f

/**
 * The quick-action pills' fill: a raised step above the surface they sit on (the overlay's card,
 * or the engine strip, band or wallpaper), not the theme's secondary container, which can nearly
 * match the strip. In the overlay they step up from its row tone; elsewhere a white lift in dark
 * mode and the standard accent tint in light mode work over any surface behind them. The accent
 * tint is already translucent, so [translucent] only thins the other fills.
 */
@Composable
private fun quickActionPillContainer(translucent: Boolean): Color {
    val isDark = LocalAppIsDarkTheme.current
    val overlayRow = com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones.current?.row
    if (overlayRow == null && !isDark) return AppColors.AccentTintTonal
    val container = when {
        overlayRow != null && isDark -> androidx.compose.ui.graphics.lerp(overlayRow, Color.White, DARK_PILL_LIFT / 2)
        overlayRow != null -> Color.White
        else -> Color.White.copy(alpha = DARK_PILL_LIFT)
    }
    return if (translucent) container.copy(alpha = container.alpha * QuickActionTranslucentAlpha) else container
}

/**
 * Shared label size for one row of quick actions. Each label auto-shrinks on its own, so a longer
 * label would otherwise end up smaller than its neighbours; every label reports the size it settled
 * on and the row caps all of them at the smallest. Recreate it when the row's buttons change.
 */
@Stable
internal class QuickActionLabelSizing {
    var fontSize by mutableStateOf(TextUnit.Unspecified)
        private set

    fun report(size: TextUnit) {
        if (!size.isSp) return
        if (!fontSize.isSpecified || size < fontSize) fontSize = size
    }
}

/** The pills sit straight on the overlay's dimmed backdrop, so each one is an overlay card itself. */
internal val LocalQuickActionPillsFloat = staticCompositionLocalOf { false }

internal val LocalQuickActionLabelSizing = staticCompositionLocalOf<QuickActionLabelSizing?> { null }

/**
 * Material 3 Expressive extra-small button for the search screen's quick actions (Number Keyboard,
 * Call, New Contact, WhatsApp, Set Alarm, Start Timer, Reminder, All Apps): 32dp minimum visual height, round corners that square to
 * 8dp on press on the expressive fast spatial spring. The fill comes from [quickActionPillContainer];
 * light mode pairs it with an `onSurface` label and an accent icon. Content padding is symmetric so the icon and
 * label stay centered in the button. The label shrinks (down to 10sp) rather than wrapping or
 * ellipsizing, so a row of quick actions always fits on one line.
 */
@Composable
private fun QuickActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    translucent: Boolean = true,
    iconOnly: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val labelStyle = MaterialTheme.typography.labelLarge
    val labelSizing = LocalQuickActionLabelSizing.current
    val sharedFontSize = labelSizing?.fontSize ?: TextUnit.Unspecified
    val maxFontSize =
        if (sharedFontSize.isSpecified && sharedFontSize < labelStyle.fontSize) sharedFontSize else labelStyle.fontSize
    val textMeasurer = rememberTextMeasurer()
    val fullLabelWidth =
        remember(label, labelStyle, textMeasurer) {
            if (labelSizing == null || iconOnly) 0 else textMeasurer.measure(label, labelStyle, maxLines = 1, softWrap = false).size.width
        }
    val floats = LocalQuickActionPillsFloat.current
    val shape = pressMorphButtonShape(interactionSource, DesignTokens.ButtonHeightExtraSmall, DesignTokens.ButtonPressedCornerSmall)
    Surface(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = DesignTokens.ButtonHeightExtraSmall)
                // An icon-only button still announces its label to screen readers.
                .then(if (iconOnly) Modifier.semantics { contentDescription = label } else Modifier)
                // Clickable here, not through Surface(onClick), whose own 48dp touch padding would sit
                // inside overlayCard and make the card taller than the button.
                .then(if (floats) Modifier.overlayCard(shape) else Modifier)
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = shape,
        // Floating, the fill and outline come from overlayCard.
        color = if (floats) Color.Transparent else quickActionPillContainer(translucent),
        contentColor =
            if (LocalAppIsDarkTheme.current) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        tonalElevation = DesignTokens.ElevationLevel0,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                if (!iconOnly) Spacer(modifier = Modifier.width(DesignTokens.SpacingSmall))
            }
            if (!iconOnly) Text(
                text = label,
                style = labelStyle,
                maxLines = 1,
                // Without this the label wraps onto a clipped second line instead of auto-shrinking.
                softWrap = false,
                autoSize =
                    TextAutoSize.StepBased(
                        minFontSize = QuickActionMinFontSize,
                        maxFontSize = maxFontSize,
                        stepSize = AutoSizeStep.sp,
                    ),
                onTextLayout = { result ->
                    // The layout result keeps the unshrunk style, so derive the size that fits the
                    // label's width; text width scales linearly with font size.
                    val available = result.layoutInput.constraints.maxWidth
                    if (labelSizing != null && available != Constraints.Infinity && fullLabelWidth > 0) {
                        val fullSize = labelStyle.fontSize.value
                        val fitted =
                            if (fullLabelWidth <= available) {
                                fullSize
                            } else {
                                floor(fullSize * available / fullLabelWidth / AutoSizeStep) * AutoSizeStep
                            }
                        labelSizing.report(fitted.coerceAtLeast(QuickActionMinFontSize.value).sp)
                    }
                },
            )
        }
    }
}

@Composable
private fun QuickActionVectorIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (LocalAppIsDarkTheme.current) LocalContentColor.current else AppColors.Accent,
        modifier = Modifier.size(QuickActionIconSize),
    )
}

@Composable
internal fun KeyboardSwitchPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
) = QuickActionButton(
    label = text,
    onClick = onClick,
    modifier = modifier,
    leadingIcon = if (showIcon) ({ QuickActionVectorIcon(MaterialSymbols.Keyboard) }) else null,
)

@Composable
internal fun PhoneCallPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
) {
    val context = LocalContext.current
    val phoneAppIcon =
        remember(context) {
            runCatching {
                val dialIntent = Intent(Intent.ACTION_DIAL)
                val resolveInfo = context.packageManager.resolveActivity(dialIntent, 0)
                resolveInfo?.loadIcon(context.packageManager)?.toBitmap()?.asImageBitmap()
            }.getOrNull()
        }
    QuickActionButton(
        label = stringResource(R.string.contact_method_call_label),
        onClick = onClick,
        modifier = modifier,
        leadingIcon = if (!showIcon) null else {
            {
            if (phoneAppIcon != null) {
                Image(
                    painter = BitmapPainter(phoneAppIcon),
                    contentDescription = null,
                    modifier = Modifier.size(QuickActionIconSize),
                )
            } else {
                Icon(
                    imageVector = MaterialSymbols.Call,
                    contentDescription = null,
                    tint = AppColors.ActionPhone,
                    modifier = Modifier.size(QuickActionIconSize),
                )
            }
            }
        },
    )
}

@Composable
internal fun NewContactPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    iconOnly: Boolean = false,
) = QuickActionButton(
    label = stringResource(R.string.contact_action_new_contact),
    onClick = onClick,
    modifier = modifier,
    iconOnly = iconOnly,
    leadingIcon = if (showIcon || iconOnly) ({ QuickActionVectorIcon(MaterialSymbols.PersonAdd) }) else null,
)

@Composable
internal fun WhatsAppChatPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
) = QuickActionButton(
    label = stringResource(R.string.contact_method_whatsapp_message_label),
    onClick = onClick,
    modifier = modifier,
    leadingIcon = if (!showIcon) null else {
        {
            Image(
                painter = painterResource(R.drawable.whatsapp),
                contentDescription = null,
                modifier = Modifier.size(QuickActionIconSize),
            )
        }
    },
)

@Composable
internal fun SetAlarmPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    useShortLabel: Boolean = false,
) = ClockActionPill(
    icon = MaterialSymbols.Alarm,
    label = stringResource(if (useShortLabel) R.string.set_alarm_short_label else R.string.set_alarm_action_label),
    onClick = onClick,
    modifier = modifier,
    showIcon = showIcon,
)

@Composable
internal fun AllAppsPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showWallpaperBackground: Boolean = false,
    aboveBottomSearchBar: Boolean = false,
) {
    // Over a bottom search bar the pill needs room off the bar; with the bar on top, the next
    // section's own spacing already separates them.
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(bottom = if (aboveBottomSearchBar) DesignTokens.SpacingMedium else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Same pill as the Collapse button so the two section actions match, at the smaller size
        // so it doesn't compete with the app grid above it.
        SectionActionPill(
            text = stringResource(R.string.settings_app_shortcuts_filter_all_apps),
            icon = MaterialSymbols.Apps,
            onClick = onClick,
            showWallpaperBackground = showWallpaperBackground,
            compact = true,
        )
    }
}

@Composable
internal fun StartTimerPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    useShortLabel: Boolean = false,
) = ClockActionPill(
    icon = MaterialSymbols.Timer,
    label = stringResource(if (useShortLabel) R.string.start_timer_short_label else R.string.start_timer_action_label),
    onClick = onClick,
    modifier = modifier,
    showIcon = showIcon,
)

@Composable
internal fun CreateReminderPill(
    onClick: () -> Unit,
    useShortLabel: Boolean = false,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
) = ClockActionPill(
    icon = MaterialSymbols.Notifications,
    label = stringResource(if (useShortLabel) R.string.reminder_name_hint else R.string.app_setting_create_reminder),
    onClick = onClick,
    modifier = modifier,
    showIcon = showIcon,
)

@Composable
internal fun TickTickTaskPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    iconOnly: Boolean = false,
) {
    val appIcon = rememberAppIcon(TickTickTaskHandler.PACKAGE_NAME).bitmap
    QuickActionButton(
        label = stringResource(R.string.ticktick_app_name),
        onClick = onClick,
        modifier = modifier,
        iconOnly = iconOnly,
        leadingIcon = if (!showIcon && !iconOnly) null else {
            {
                if (appIcon != null) {
                    Image(
                        painter = BitmapPainter(appIcon),
                        contentDescription = null,
                        modifier = Modifier.size(QuickActionIconSize),
                    )
                } else {
                    QuickActionVectorIcon(MaterialSymbols.CheckCircle)
                }
            }
        },
    )
}

@Composable
private fun ClockActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    translucent: Boolean = true,
) = QuickActionButton(
    label = label,
    onClick = onClick,
    modifier = modifier,
    leadingIcon = if (showIcon) ({ QuickActionVectorIcon(icon) }) else null,
    translucent = translucent,
)

/**
 * Home's bottom keyboard strip: a Material 3 Expressive connected button group. Voice search and
 * Open Keyboard sit 2dp apart with pill outer corners and tight inner corners; a pressed button
 * squares its corners on the expressive fast spatial spring. Buttons take a light tint of the strip's
 * foreground, so they stay neutral over every background (theme gradient, wallpaper, custom image,
 * AMOLED, Material You).
 *
 * In the overlay's bottom card ([overlayButtonColor] set) the buttons take its row tone instead. On the
 * overlay's dimmed backdrop, [FloatingOpenKeyboardAction] replaces this.
 */
@Composable
internal fun OpenKeyboardAction(
    text: String,
    onClick: () -> Unit,
    onVoiceClick: () -> Unit,
    showWallpaperBackground: Boolean,
    modifier: Modifier = Modifier,
    showMic: Boolean = true,
    padTop: Boolean = false,
    contentAlpha: () -> Float = { 1f },
    overlayButtonColor: Color? = null,
) {
    val backgroundColor =
        if (overlayButtonColor != null) Color.Transparent else openKeyboardActionBackground(showWallpaperBackground)
    // Buttons are tinted from the strip's own foreground, so they sit in the same neutral family as
    // the strip and the cards above it in every theme instead of introducing a new hue.
    val contentColor = MaterialTheme.colorScheme.onSurface
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (overlayButtonColor != null) Modifier else Modifier.insetCardBackdrop(true, RectangleShape)),
        color = backgroundColor,
        tonalElevation = DesignTokens.ElevationLevel0,
    ) {
        ConnectedButtonRow(
            modifier =
                Modifier
                    .fillMaxWidth()
                    // Only the buttons fade; the surface stays solid so no wallpaper shows through.
                    .graphicsLayer { alpha = contentAlpha() }
                    // An engine strip above already ends with its own bottom padding; without one
                    // ([padTop]) the band needs the same space above the buttons as below them.
                    .padding(
                        start = DesignTokens.ContentHorizontalPadding,
                        top = if (padTop) DesignTokens.SpacingXLarge else 0.dp,
                        end = DesignTokens.ContentHorizontalPadding,
                        bottom = DesignTokens.SpacingXLarge,
                    ),
            tone = AppButtonTone.Custom(contentColor),
            containerColor = overlayButtonColor ?: Color.Unspecified,
        ) {
            if (showMic) {
                button(onClick = onVoiceClick, width = VoiceButtonWidth) {
                    Icon(
                        imageVector = MaterialSymbols.Mic,
                        contentDescription = stringResource(R.string.desc_voice_search_icon),
                        modifier = Modifier.size(DesignTokens.IconSize),
                    )
                }
            }
            button(onClick = onClick) {
                Icon(
                    imageVector = MaterialSymbols.Keyboard,
                    contentDescription = null,
                    modifier = Modifier.size(DesignTokens.IconSize),
                )
                Spacer(modifier = Modifier.size(DesignTokens.SpacingSmall))
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
            }
        }
    }
}


/**
 * Open Keyboard on the overlay's dimmed backdrop: the same floating cards as the tool actions (Get
 * weather, Ask follow up, …), with nothing behind them.
 */
@Composable
internal fun FloatingOpenKeyboardAction(
    text: String,
    onClick: () -> Unit,
    onVoiceClick: () -> Unit,
    showMic: Boolean,
    /** 0 hidden, 1 in place: the cards fade and grow in. */
    reveal: () -> Float,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(bottom = DesignTokens.SpacingXLarge)
                .graphicsLayer {
                    val progress = reveal()
                    alpha = progress
                    // An offscreen layer would cut the cards' shadow off at its edges.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    val scale = FloatingRevealScale + (1f - FloatingRevealScale) * progress
                    scaleX = scale
                    scaleY = scale
                }
                .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        if (showMic) {
            ToolActionButton(
                onClick = onVoiceClick,
                floats = true,
                modifier = Modifier.width(VoiceButtonWidth).fillMaxHeight(),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Mic,
                    contentDescription = stringResource(R.string.desc_voice_search_icon),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(SearchEngineSectionConstants.ICON_SIZE),
                )
            }
        }
        ToolActionButton(onClick = onClick, floats = true, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = MaterialSymbols.Keyboard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(SearchEngineSectionConstants.ICON_SIZE),
            )
            Spacer(modifier = Modifier.width(SearchEngineSectionConstants.TOOL_ICON_TEXT_SPACING))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** The Open Keyboard strip's surface colour, shared with the band behind the gesture bar below it. */
@Composable
internal fun openKeyboardActionBackground(showWallpaperBackground: Boolean): Color =
    insetCardBackground(true, AppColors.getSearchEngineSectionBackground(showWallpaperBackground))

/**
 * Carries the Open Keyboard strip's colour from the bottom of this element down behind the gesture
 * bar. It lives outside the strip's enter animation so the band is there the moment the keyboard
 * closes, instead of the wallpaper showing through until the strip has faded in.
 */
@Composable
internal fun Modifier.openKeyboardNavigationBarBand(visible: Boolean, showWallpaperBackground: Boolean): Modifier {
    val color = openKeyboardActionBackground(showWallpaperBackground)
    val navigationBarBottom = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    if (!visible || navigationBarBottom <= 0) return this
    return drawBehind {
        drawRect(
            color = color,
            topLeft = Offset(0f, size.height),
            size = Size(size.width, navigationBarBottom.toFloat()),
        )
    }
}

private val VoiceButtonWidth = 72.dp

/** Size the floating Open Keyboard cards grow in from. */
private const val FloatingRevealScale = 0.92f
