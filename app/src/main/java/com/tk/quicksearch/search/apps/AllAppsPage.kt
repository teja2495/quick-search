package com.tk.quicksearch.search.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import com.tk.quicksearch.search.apps.speedBump.SpeedBump
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpLaunchWatcher
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpOverlay
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.dialogs.NicknameDialog
import com.tk.quicksearch.search.searchScreen.dialogs.TriggerDialog
import com.tk.quicksearch.settings.shared.SettingsScreenBackground
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppTopAppBar
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * All Apps as a full screen, for left and right swipes and Settings. Other ways of opening All Apps
 * use the drawer ([GestureAllAppsDrawer]). Launches go through the same App Lock and Speed Bump
 * checks as the search screen.
 *
 * @param onBackClick Shows a back arrow beside the title when set.
 * @param onLeaveForLaunch Called when an app or shortcut is opened from the page.
 */
@Composable
internal fun AllAppsPage(
    viewModel: SearchViewModel,
    uiState: SearchUiState,
    modifier: Modifier = Modifier,
    onBackClick: (() -> Unit)? = null,
    onLeaveForLaunch: () -> Unit = {},
) {
    SettingsScreenBackground(
        appTheme = uiState.appTheme,
        overlayThemeIntensity = uiState.overlayThemeIntensity,
        deviceThemeEnabled = uiState.deviceThemeEnabled,
        amoledThemeEnabled = uiState.amoledThemeEnabled,
        modifier = modifier,
    ) {
        // Not consumed, so the app list can still subtract the system bars from the keyboard's height.
        val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        Column(modifier = Modifier.fillMaxSize().padding(insets)) {
            // Outside the list, which waits for its preferences, so the page never slides in blank.
            AppTopAppBar(
                title = stringResource(R.string.settings_app_shortcuts_filter_all_apps),
                onBack = onBackClick,
            )
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    AllAppsPageContent(viewModel, uiState, onLeaveForLaunch)
                }
            }
        }
    }
}

@Composable
private fun AllAppsPageContent(
    viewModel: SearchViewModel,
    uiState: SearchUiState,
    onLeaveForLaunch: () -> Unit,
) {
    val context = LocalContext.current
    var nicknameApp by remember { mutableStateOf<AppInfo?>(null) }
    var triggerApp by remember { mutableStateOf<AppInfo?>(null) }
    var speedBumpApp by remember { mutableStateOf<AppInfo?>(null) }
    val pageApps =
        remember(uiState.allApps, uiState.allAppsExcludedApps, uiState.includeNonLaunchableAppsInSearch) {
            uiState.allApps.withoutAllAppsHidden(uiState.allAppsExcludedApps, uiState.includeNonLaunchableAppsInSearch)
        }
    val pinnedPackageNames =
        remember(uiState.pinnedApps) { uiState.pinnedApps.map { it.launchCountKey() }.toSet() }
    val runAfterUnlock: (String, String?, () -> Unit) -> Unit = { packageName, appName, action ->
        AppLockGate.runAfterUnlock(context, packageName, appName, action = action)
    }

    AppFolderAwareAllAppsDrawer(
        apps = pageApps,
        allApps = uiState.allApps,
        appShortcuts = uiState.allAppShortcuts,
        disabledAppShortcutIds = uiState.disabledAppShortcutIds,
        appFolders = uiState.appFolders,
        pinnedAppGridOrder = uiState.pinnedAppGridOrder,
        pinnedPackageNames = pinnedPackageNames,
        onUnpinFromFolder = viewModel::unpinFromAppFolder,
        onPinFolder = viewModel::pinAllAppsFolder,
        asPage = true,
        onDismiss = onLeaveForLaunch,
        onAppClick = { app ->
            if (SpeedBump.shouldShow(context, app.packageName)) {
                speedBumpApp = app
            } else {
                runAfterUnlock(app.packageName, app.appName) {
                    viewModel.launchApp(app, context)
                    onLeaveForLaunch()
                }
            }
        },
        onAppShortcutClick = { shortcut ->
            runAfterUnlock(shortcut.packageName, shortcut.appLabel) {
                viewModel.launchAppShortcut(shortcut)
                onLeaveForLaunch()
            }
        },
        onAppInfoClick = { app -> runAfterUnlock(app.packageName, app.appName) { viewModel.openAppInfo(app) } },
        onUninstallClick = { app ->
            runAfterUnlock(app.packageName, app.appName) { viewModel.requestUninstall(app) }
        },
        onHideApp = viewModel::hideAppFromAllApps,
        onDisableAppShortcut = { shortcut -> viewModel.setAppShortcutEnabled(shortcut, false) },
        onPinApp = viewModel::pinApp,
        onUnpinApp = viewModel::unpinApp,
        onNicknameClick = { app -> nicknameApp = app },
        onTriggerClick = { app -> triggerApp = app },
        onOpenInSplitScreen = { app ->
            runAfterUnlock(app.packageName, app.appName) {
                viewModel.launchAppInSplitScreen(app, context)
                onLeaveForLaunch()
            }
        },
        getAppNickname = viewModel::getAppNickname,
        getAppTrigger = viewModel::getAppTrigger,
        appIconSizeStep = uiState.appIconSizeStep,
        iconPackPackage = uiState.selectedIconPackPackage,
        appIconShape = uiState.appIconShape,
        notificationDotsEnabled = uiState.notificationDotsEnabled,
        notificationCountsEnabled = uiState.notificationCountsEnabled,
        hasUsagePermission = uiState.hasUsagePermission,
    )

    nicknameApp?.let { app ->
        NicknameDialog(
            currentNickname = viewModel.getAppNickname(app.launchCountKey()),
            itemName = app.appName,
            onSave = { nickname ->
                viewModel.setAppNickname(app, nickname)
                nicknameApp = null
            },
            onDismiss = { nicknameApp = null },
        )
    }
    triggerApp?.let { app ->
        TriggerDialog(
            currentTrigger = viewModel.getAppTrigger(app.launchCountKey()),
            itemName = app.appName,
            existingTriggerWords =
                viewModel.getAllTriggerWordsById().filterKeys { it != "app:${app.packageName}" }.values,
            existingAliasWords = viewModel.getAllAliasWordsById().values,
            onSave = { trigger ->
                viewModel.setAppTrigger(app, trigger)
                triggerApp = null
            },
            onDismiss = { triggerApp = null },
        )
    }
    speedBumpApp?.let { app ->
        SpeedBumpOverlay(
            appInfo = app,
            iconPackPackage = uiState.selectedIconPackPackage,
            appIconShape = uiState.appIconShape,
            onOpen = {
                speedBumpApp = null
                runAfterUnlock(app.packageName, app.appName) {
                    SpeedBumpLaunchWatcher.allowLaunchFromQuickSearch(app.packageName)
                    viewModel.launchApp(app, context)
                    onLeaveForLaunch()
                }
            },
            onCancel = { speedBumpApp = null },
        )
    }
}

/** Whether All Apps is shown as [AllAppsPage], over a gradient instead of the drawer's solid sheet. */
internal val LocalAllAppsAsPage = staticCompositionLocalOf { false }

/** Holds the All Apps list: a full-height column when [asPage], where the page draws the title, or the drawer. */
@Composable
internal fun AllAppsContainer(
    asPage: Boolean,
    title: String,
    onDismiss: () -> Unit,
    header: @Composable ColumnScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    if (asPage) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = DesignTokens.ContentHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            header()
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                CompositionLocalProvider(LocalAllAppsAsPage provides true) { content() }
            }
        }
    } else {
        AppPickerDrawer(
            title = title,
            onDismiss = onDismiss,
            // Opening the drawer closes the Home keyboard; following its inset would grow the
            // sheet and relayout the grid on every frame of that animation.
            avoidKeyboard = false,
            header = header,
        ) { content() }
    }
}

/**
 * Fades the bottom [height] of this content out while [visible], for a page whose background is a
 * gradient and has no single color to fade to.
 */
internal fun Modifier.fadeOutBottom(visible: Boolean, height: Dp): Modifier =
    if (!visible) {
        this
    } else {
        graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            0f to Color.Black,
                            0.45f to Color.Black.copy(alpha = 0.1f),
                            1f to Color.Transparent,
                            startY = size.height - height.toPx(),
                            endY = size.height,
                        ),
                    blendMode = BlendMode.DstIn,
                )
            }
    }
