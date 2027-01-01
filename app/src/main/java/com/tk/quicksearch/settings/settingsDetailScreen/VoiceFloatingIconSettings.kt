package com.tk.quicksearch.settings.settingsDetailScreen

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tk.quicksearch.R
import com.tk.quicksearch.floatingButton.FloatingVoiceTyping
import com.tk.quicksearch.search.data.preferences.FloatingButtonKind
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.searchScreen.LockScreenAccessibilityService
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.settings.gestureSettings.FloatingButtonAppearanceSliders
import com.tk.quicksearch.settings.gestureSettings.FloatingButtonPreviewEffect
import com.tk.quicksearch.settings.shared.SettingsToggleRow
import com.tk.quicksearch.shared.permissions.LockScreenAccessibilityDisclosureDialog
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppSwitch
import com.tk.quicksearch.shared.ui.components.SegmentedTileContentPadding
import com.tk.quicksearch.shared.ui.components.SettingsRevealVisibility
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.components.TonalIconBadgeSize
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticToggleState

/**
 * Hosts the floating voice typing icon's dialogs for its switch, and the options drawer its Configure
 * button opens. Turning the icon on asks for the microphone when it's missing. Without accessibility
 * access, it first explains why that's needed and opens the system settings; the icon is turned off
 * again if the user comes back without giving it.
 */
@Composable
internal fun VoiceFloatingIconHost(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable (onCheckedChange: (Boolean) -> Unit, onOpenOptions: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var showOptions by remember { mutableStateOf(false) }
    var showAccessibilityDialog by remember { mutableStateOf(false) }
    // Saved, as the system settings can outlast this activity.
    var awaitingAccessibility by rememberSaveable { mutableStateOf(false) }

    fun requestMicrophone() {
        if (VoiceRecognition.hasPermission(context)) return
        VoiceSearchPreferences.markMicButtonPermissionAsked(context)
        runCatching { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }

    val onChange: (Boolean) -> Unit = { enabled ->
        if (enabled && !LockScreenAccessibilityService.isEnabled(context)) {
            showAccessibilityDialog = true
        } else {
            onCheckedChange(enabled)
            if (enabled) requestMicrophone()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!awaitingAccessibility) return@LifecycleEventEffect
        awaitingAccessibility = false
        if (LockScreenAccessibilityService.isEnabled(context)) {
            requestMicrophone()
        } else {
            onCheckedChange(false)
        }
    }

    if (showAccessibilityDialog) {
        LockScreenAccessibilityDisclosureDialog(
            onAgree = {
                showAccessibilityDialog = false
                awaitingAccessibility = true
                onCheckedChange(true)
                LockScreenAccessibilityService.openAccessibilitySettings(context)
            },
            onDismiss = { showAccessibilityDialog = false },
        )
    }

    content(onChange) {
        // The drawer's live preview needs the access too, which can be taken away later.
        if (LockScreenAccessibilityService.isEnabled(context)) showOptions = true else showAccessibilityDialog = true
    }

    if (showOptions) {
        AppPickerDrawer(
            title = stringResource(R.string.voice_floating_icon_title),
            onDismiss = { showOptions = false },
        ) {
            FloatingButtonPreviewEffect(FloatingButtonKind.VOICE_TYPING)
            FloatingButtonAppearanceSliders(
                kind = FloatingButtonKind.VOICE_TYPING,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        }
    }
}

/** Opens the floating voice typing icon's options drawer, below its switch while it's on. */
@Composable
internal fun VoiceFloatingIconConfigureButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TonalButton(
        text = stringResource(R.string.voice_floating_icon_configure),
        onClick = onClick,
        modifier = modifier,
        icon = MaterialSymbols.Tune,
    )
}

/** Show system-wide floating icon, in its own tile below the TinyASR one. */
@Composable
internal fun VoiceFloatingIconToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    VoiceFloatingIconHost(checked = checked, onCheckedChange = onCheckedChange) { onChange, onOpenOptions ->
        Column {
            SettingsToggleRow(
                title = stringResource(R.string.voice_floating_icon_toggle),
                subtitle = stringResource(R.string.voice_floating_icon_desc),
                checked = checked,
                onCheckedChange = onChange,
                leadingIcon = MaterialSymbols.Layers,
            )
            SettingsRevealVisibility(visible = checked) {
                VoiceFloatingIconConfigureButton(
                    onClick = onOpenOptions,
                    modifier =
                        Modifier.padding(
                            start = SegmentedTileContentPadding + TonalIconBadgeSize + DesignTokens.ItemRowSpacing,
                            end = SegmentedTileContentPadding,
                            bottom = SegmentedTileContentPadding,
                        ),
                )
            }
        }
    }
}

/** The same switch and button, nested in the TinyASR app-setting search result. */
@Composable
internal fun VoiceFloatingIconInlineToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!FloatingVoiceTyping.isSupported) return
    val view = LocalView.current
    VoiceFloatingIconHost(checked = checked, onCheckedChange = onCheckedChange) { onChange, onOpenOptions ->
        val onToggle: (Boolean) -> Unit = { enabled ->
            hapticToggleState(view, enabled)
            onChange(enabled)
        }
        Column(modifier = modifier) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = DesignTokens.MinTouchTarget)
                        .toggleable(value = checked, role = Role.Switch, onValueChange = onToggle),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.ItemRowSpacing),
            ) {
                Text(
                    text = stringResource(R.string.voice_floating_icon_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                AppSwitch(checked = checked, onCheckedChange = onToggle)
            }
            if (checked) VoiceFloatingIconConfigureButton(onClick = onOpenOptions)
        }
    }
}
