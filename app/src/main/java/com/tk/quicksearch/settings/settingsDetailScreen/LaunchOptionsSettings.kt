package com.tk.quicksearch.settings.settingsDetailScreen

import com.tk.quicksearch.notchGesture.NotchGestureSupport
import com.tk.quicksearch.settings.gestureSettings.NotchLaunchOptionRow
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.settings.shared.SettingsIconBadge
import com.tk.quicksearch.settings.shared.SettingsNestedCheckbox
import com.tk.quicksearch.shared.ui.components.SegmentedTileContentPadding
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.settings.shared.SettingsSegmentNavigationRow
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.settings.shared.SettingsCardItem
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import com.tk.quicksearch.shared.util.isDefaultHomeApp
import com.tk.quicksearch.shared.ui.components.AppTextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Launch Options settings screen with default assistant and quick settings tile settings.
 */
@Composable
fun LaunchOptionsSettings(
    isDefaultAssistant: Boolean,
    assistantLaunchVoiceModeEnabled: Boolean,
    onSetDefaultAssistant: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onToggleAssistantLaunchVoiceMode: (Boolean) -> Unit,
    onAddHomeScreenWidget: () -> Unit,
    onAddQuickSettingsTile: () -> Unit,
    onOpenEdgeGesture: () -> Unit,
    onOpenFloatingButton: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resumeRefreshKey = rememberResumeRefreshKey()
    var isDefaultLauncher by remember(context) { mutableStateOf(context.cachedDefaultHomeAppStatus()) }
    LaunchedEffect(context, resumeRefreshKey) {
        isDefaultLauncher = withContext(Dispatchers.Default) { context.isDefaultHomeApp() }
    }
    val notchGesturesSupported = remember(context) { NotchGestureSupport.isSupported(context) }
    var showWidgetConfirmDialog by remember { mutableStateOf(false) }

    if (showWidgetConfirmDialog) {
        AppAlertDialog(
            onDismissRequest = { showWidgetConfirmDialog = false },
            title = { Text(stringResource(R.string.settings_home_screen_widget_title)) },
            text = { Text(stringResource(R.string.settings_home_screen_widget_confirm_message)) },
            confirmButton = {
                AppTextButton(onClick = {
                    showWidgetConfirmDialog = false
                    onAddHomeScreenWidget()
                }) {
                    Text(stringResource(R.string.dialog_okay))
                }
            },
            dismissButton = {
                AppTextButton(onClick = { showWidgetConfirmDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            },
        )
    }

    val options = LaunchOption.entries.filter { option ->
        when (option) {
            LaunchOption.WIDGET -> !isDefaultLauncher
            LaunchOption.NOTCH -> notchGesturesSupported
            else -> true
        }
    }
    SegmentedGroup(modifier = modifier) {
        options.forEachIndexed { index, option ->
            when (option) {
                LaunchOption.ASSISTANT -> SegmentedTile(index = index, count = options.size) {
                    // Voice mode only applies while this app is the assistant, so it nests below.
                    val item = SettingsCardItem(
                        title = stringResource(R.string.settings_default_assistant_title),
                        description = stringResource(
                            if (isDefaultAssistant) R.string.settings_default_assistant_desc_change
                            else R.string.settings_default_assistant_desc,
                        ),
                        icon = MaterialSymbols.AutoAwesome,
                        actionOnPress = onSetDefaultAssistant,
                    )
                    Column {
                        SegmentedTileRow(
                            title = item.title,
                            description = item.description,
                            leading = { SettingsIconBadge(item) },
                            modifier = Modifier.clickable(role = Role.Button, onClick = onSetDefaultAssistant),
                        )
                        if (isDefaultAssistant) {
                            SettingsNestedCheckbox(
                                label = stringResource(R.string.settings_assistant_voice_mode_desc),
                                checked = assistantLaunchVoiceModeEnabled,
                                onCheckedChange = onToggleAssistantLaunchVoiceMode,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = DesignTokens.SpacingLarge,
                                            end = DesignTokens.SpacingLarge,
                                            bottom = SegmentedTileContentPadding,
                                        ),
                            )
                        }
                    }
                }
                LaunchOption.NOTCH -> SegmentedTile(index = index, count = options.size) {
                    NotchLaunchOptionRow()
                }
                else -> {
                    val item = when (option) {
                        LaunchOption.LAUNCHER -> SettingsCardItem(
                            title = stringResource(R.string.settings_default_launcher_title),
                            description = stringResource(R.string.settings_default_launcher_desc),
                            icon = MaterialSymbols.Home,
                            actionOnPress = onSetDefaultLauncher,
                        )
                        LaunchOption.WIDGET -> SettingsCardItem(
                            title = stringResource(R.string.settings_home_screen_widget_title),
                            description = stringResource(R.string.settings_home_screen_widget_desc),
                            icon = MaterialSymbols.Widgets,
                            actionOnPress = { showWidgetConfirmDialog = true },
                        )
                        LaunchOption.TILE -> SettingsCardItem(
                            title = stringResource(R.string.settings_quick_settings_tile_title),
                            description = stringResource(R.string.settings_quick_settings_tile_desc),
                            icon = MaterialSymbols.Tune,
                            actionOnPress = onAddQuickSettingsTile,
                        )
                        LaunchOption.EDGE -> SettingsCardItem(
                            title = stringResource(R.string.settings_edge_gesture_title),
                            description = stringResource(R.string.settings_edge_gesture_desc),
                            icon = MaterialSymbols.Swipe,
                            actionOnPress = onOpenEdgeGesture,
                        )
                        LaunchOption.FLOATING -> SettingsCardItem(
                            title = stringResource(R.string.settings_floating_button_title),
                            description = stringResource(R.string.settings_floating_button_desc),
                            icon = MaterialSymbols.Layers,
                            actionOnPress = onOpenFloatingButton,
                        )
                    }
                    SettingsSegmentNavigationRow(item = item, index = index, count = options.size)
                }
            }
        }
    }
}

private enum class LaunchOption { LAUNCHER, ASSISTANT, WIDGET, TILE, EDGE, FLOATING, NOTCH }
