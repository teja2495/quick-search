package com.tk.quicksearch.settings.gestureSettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.FloatingButtonConfig
import com.tk.quicksearch.search.data.preferences.FloatingButtonKind
import com.tk.quicksearch.search.data.preferences.FloatingButtonPreferences
import com.tk.quicksearch.search.searchScreen.LockScreenAccessibilityService
import com.tk.quicksearch.settings.shared.SettingsCardItem
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.SettingsRevealVisibility
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.settings.shared.SettingsSegmentNavigationRow
import com.tk.quicksearch.settings.shared.SettingsToggleRow
import com.tk.quicksearch.settings.shared.SettingsToggleSliderDetails
import com.tk.quicksearch.shared.permissions.LockScreenAccessibilityDisclosureDialog
import com.tk.quicksearch.shared.permissions.shouldShowAccessibilityDisclosure
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlin.math.roundToInt

private const val SizeStepDp = 4

/** Enables the system-wide floating search button and customizes its size and transparency. */
@Composable
fun FloatingButtonSettingsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preferences =
        remember(context) { FloatingButtonPreferences(context.applicationContext, FloatingButtonKind.SEARCH) }
    var enabled by remember { mutableStateOf(preferences.getConfig().enabled) }
    var isAccessibilityEnabled by remember {
        mutableStateOf(LockScreenAccessibilityService.isEnabled(context))
    }
    var showDisclosure by remember { mutableStateOf(false) }

    fun requestAccessibility() {
        if (shouldShowAccessibilityDisclosure) {
            showDisclosure = true
        } else {
            LockScreenAccessibilityService.openAccessibilitySettings(context)
        }
    }

    FloatingButtonPreviewEffect(
        kind = FloatingButtonKind.SEARCH,
        onResume = { isAccessibilityEnabled = LockScreenAccessibilityService.isEnabled(context) },
    )

    if (showDisclosure) {
        LockScreenAccessibilityDisclosureDialog(
            onAgree = {
                showDisclosure = false
                LockScreenAccessibilityService.openAccessibilitySettings(context)
            },
            onDismiss = { showDisclosure = false },
        )
    }

    val showAccessibilityRow = enabled && !isAccessibilityEnabled
    Column(modifier = modifier) {
        SegmentedGroup {
            AnimatedSegmentedTiles {
                tile {
                    SettingsToggleRow(
                        title = stringResource(R.string.settings_floating_button_title),
                        subtitle = stringResource(R.string.settings_floating_button_desc),
                        checked = enabled,
                        onCheckedChange = { turnedOn ->
                            preferences.setEnabled(turnedOn)
                            enabled = turnedOn
                            if (turnedOn && !LockScreenAccessibilityService.isEnabled(context)) {
                                requestAccessibility()
                            }
                        },
                        leadingIcon = MaterialSymbols.Search,
                        isFirstItem = true,
                        isLastItem = true,
                    )
                }
                item(visible = showAccessibilityRow) { index, count ->
                    SettingsSegmentNavigationRow(
                        item =
                            SettingsCardItem(
                                title = stringResource(R.string.permissions_accessibility_lock_screen_title),
                                description =
                                    stringResource(R.string.settings_gesture_lock_screen_requires_accessibility),
                                icon = MaterialSymbols.Lock,
                                actionOnPress = ::requestAccessibility,
                            ),
                        index = index,
                        count = count,
                    )
                }
            }
        }

        SettingsRevealVisibility(visible = enabled && isAccessibilityEnabled) {
            Column(
                modifier = Modifier.padding(top = DesignTokens.SpacingLarge),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                Text(
                    text = stringResource(R.string.settings_floating_button_move_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
                )
                FloatingButtonAppearanceSliders(FloatingButtonKind.SEARCH)
            }
        }
    }
}

/** Shows a floating button over Quick Search as a live preview while this is on screen. */
@Composable
internal fun FloatingButtonPreviewEffect(
    kind: FloatingButtonKind,
    onResume: () -> Unit = {},
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnResume by rememberUpdatedState(onResume)
    DisposableEffect(lifecycleOwner, kind) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        currentOnResume()
                        LockScreenAccessibilityService.setFloatingButtonPreviewVisible(kind, true)
                    }
                    Lifecycle.Event.ON_PAUSE ->
                        LockScreenAccessibilityService.setFloatingButtonPreviewVisible(kind, false)
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            LockScreenAccessibilityService.setFloatingButtonPreviewVisible(kind, false)
        }
    }
}

/** The size and transparency of a floating button. */
@Composable
internal fun FloatingButtonAppearanceSliders(
    kind: FloatingButtonKind,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preferences = remember(context, kind) { FloatingButtonPreferences(context.applicationContext, kind) }
    var config by remember(preferences) { mutableStateOf(preferences.getConfig()) }
    SegmentedGroup(modifier = modifier) {
        SettingsSliderTile(
            title = stringResource(R.string.common_size),
            index = 0,
            count = 2,
            details =
                SettingsToggleSliderDetails(
                    value = config.sizeDp.toFloat(),
                    onValueChange = { value ->
                        val sizeDp = (value / SizeStepDp).roundToInt() * SizeStepDp
                        if (sizeDp != config.sizeDp) {
                            preferences.setSizeDp(sizeDp)
                            config = config.copy(sizeDp = sizeDp)
                        }
                    },
                    valueRange =
                        FloatingButtonConfig.MIN_SIZE_DP.toFloat()..FloatingButtonConfig.MAX_SIZE_DP.toFloat(),
                    steps =
                        (FloatingButtonConfig.MAX_SIZE_DP - FloatingButtonConfig.MIN_SIZE_DP) / SizeStepDp - 1,
                    valueLabel = "${config.sizeDp} dp",
                    valueLabelWidth = DesignTokens.SpacingXXLarge * 2,
                ),
        )
        SettingsSliderTile(
            title = stringResource(R.string.settings_wallpaper_transparency_label),
            index = 1,
            count = 2,
            details =
                SettingsToggleSliderDetails(
                    value = 1f - config.opacity,
                    onValueChange = { value ->
                        preferences.setOpacity(1f - value)
                        config = config.copy(opacity = 1f - value)
                    },
                    valueRange = (1f - FloatingButtonConfig.MAX_OPACITY)..(1f - FloatingButtonConfig.MIN_OPACITY),
                    valueLabel = "${((1f - config.opacity) * 100).roundToInt()}%",
                    valueLabelWidth = DesignTokens.SpacingXXLarge * 2,
                ),
        )
    }
}
