package com.tk.quicksearch.search.apps

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.notificationDots.AppNotificationBadge
import com.tk.quicksearch.search.apps.notificationDots.NotificationBadges
import com.tk.quicksearch.search.apps.swipeGestures.appSwipeGestures
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.folders.AppFolderMember
import com.tk.quicksearch.search.folders.FolderPreviewIcon
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm

/** Reports holding and dragging a drawer app to group it with another app or a folder. */
internal class AllAppsTileDrag(
        val onStart: () -> Unit,
        val onDrag: (Float, Float) -> Unit,
        val onEnd: (completed: Boolean) -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AllAppsDialogGridItem(
        app: AppInfo,
        appIconSizeStep: Int,
        iconPackPackage: String?,
        appIconShape: AppIconShape,
        notificationBadges: NotificationBadges,
        onClick: () -> Unit,
        shortcuts: List<StaticShortcut> = emptyList(),
        // Null for apps without an options menu or swipe gestures (Private Space).
        appActions: AppActions? = null,
        appState: AppState? = null,
        selectedForUninstall: Boolean? = null,
        uninstallSelectionEnabled: Boolean = false,
        modifier: Modifier = Modifier,
        // Null when the app can't be dragged into a folder.
        drag: AllAppsTileDrag? = null,
        // Hidden in place while its copy follows the finger.
        isDragged: Boolean = false,
        isMergeTarget: Boolean = false,
) {
    val view = LocalView.current
    val context = LocalContext.current
    var showOptions by remember { mutableStateOf(false) }
    val sizeScale = remember(appIconSizeStep) { UiPreferences.appIconSizeScale(appIconSizeStep) }
    val iconSize = remember(sizeScale) { RegularAppIconSize * sizeScale }
    val iconSurfaceSize = remember(sizeScale) { AllAppsDialogIconSurfaceSize * sizeScale }
    val isSelecting = selectedForUninstall != null
    val isSelected = selectedForUninstall == true
    val colors = MaterialTheme.colorScheme
    val tileColor by animateColorAsState(
        targetValue = if (isSelected) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f),
        animationSpec = AppMotion.fastSpatial(),
        label = "uninstallTileColor",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) SelectedAppIconScale else 1f,
        animationSpec = AppMotion.fastSpatial(),
        label = "uninstallIconScale",
    )
    val handleClick = {
        hapticConfirm(view)()
        onClick()
    }
    val hasOptions = !app.isArchived && appActions != null && appState != null
    val isDraggable = drag != null && hasOptions && !isSelecting
    var isHeld by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (isHeld && !isDragged) AppGridPressedScale else 1f,
        animationSpec = AppMotion.fastSpatial(),
        label = "allAppsPressScale",
    )
    val interactionSource = remember { MutableInteractionSource() }
    // Keeps the dragged tile, which owns the gesture, composed while the grid scrolls past it.
    val pinnableContainer = LocalPinnableContainer.current
    var pinnedHandle by remember { mutableStateOf<PinnableContainer.PinnedHandle?>(null) }
    val dragModifier =
        rememberPinnedGridDragModifier(
            key = app.launchCountKey(),
            onClick = onClick,
            onShowOptions = { showOptions = true },
            onLocalDraggingChange = { dragging ->
                pinnedHandle?.release()
                pinnedHandle = if (dragging) pinnableContainer?.pin() else null
            },
            onPinnedDragStart = drag?.onStart?.takeIf { isDraggable },
            onPinnedDrag = drag?.onDrag,
            onPinnedDragEnd = drag?.onEnd,
            onHoldChange = { isHeld = it },
            // A tap that stops a fling shouldn't open the app under it.
            ignoreConsumedDown = true,
        )
    val interactionModifier =
        if (isDraggable) {
            Modifier
                .clip(AppShapes.large)
                .indication(interactionSource, ripple())
                .then(dragModifier)
                .onKeyEvent { event ->
                    val isActivation = event.key == Key.Enter || event.key == Key.DirectionCenter
                    if (isActivation && event.type == KeyEventType.KeyUp) handleClick()
                    isActivation
                }
                .focusable(interactionSource = interactionSource)
        } else if (selectedForUninstall != null) {
            Modifier
                .heightIn(min = DesignTokens.MinTouchTarget)
                .clip(AppShapes.large)
                .background(tileColor)
                // Apps that can't be uninstalled (system apps) fade out of the selection.
                .alpha(if (uninstallSelectionEnabled) 1f else AppColors.DisabledContentAlpha)
                .toggleable(
                    value = selectedForUninstall,
                    enabled = uninstallSelectionEnabled,
                    role = Role.Checkbox,
                    onValueChange = { handleClick() },
                )
        } else {
            Modifier.combinedClickable(
                role = Role.Button,
                onClick = handleClick,
                onLongClickLabel = stringResource(R.string.desc_show_options),
                onLongClick =
                    if (hasOptions) ({ showOptions = true }) else null,
            )
        }
    val iconResult =
            rememberAppIcon(
                    packageName = app.packageName,
                    iconPackPackage = iconPackPackage,
                    userHandleId = app.userHandleId,
                    forceCircularMask = appIconShape == AppIconShape.CIRCLE,
            )
    Box(
            modifier =
                    modifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                            .graphicsLayer { alpha = if (isDragged) 0f else 1f },
            contentAlignment = Alignment.TopCenter,
    ) {
        Column(
                modifier =
                        Modifier
                                .fillMaxWidth()
                                // Outside the drag, so moving a held app drags it instead of
                                // running its swipe action.
                                .then(if (isDraggable) Modifier.appSwipeGestures(app) else Modifier)
                                .then(interactionModifier)
                                .padding(
                                        horizontal = DesignTokens.SpacingXSmall,
                                        vertical = DesignTokens.SpacingXSmall,
                                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        ) {
            Box(
                    modifier =
                            Modifier.size(iconSurfaceSize).then(
                                    if (appActions != null && !isSelecting && !isDraggable) Modifier.appSwipeGestures(app) else Modifier,
                            ),
                    contentAlignment = Alignment.Center,
            ) {
                val icon = iconResult.bitmap
                if (isMergeTarget) {
                    FolderPreviewIcon(
                            members = listOf(AppFolderMember.App(app)),
                            iconSize = iconSize,
                            iconPackPackage = iconPackPackage,
                            appIconShape = appIconShape,
                            showWallpaperBackground = false,
                    )
                } else if (icon != null) {
                    Image(
                            bitmap = icon,
                            contentDescription = null,
                            modifier = Modifier.size(iconSize).scale(iconScale * pressScale),
                    )
                } else {
                    Icon(
                            imageVector = MaterialSymbols.Android,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(iconSize).scale(iconScale * pressScale),
                    )
                }
                if (!isSelecting) {
                    AppNotificationBadge(count = notificationBadges.countFor(app), showCount = notificationBadges.showCount)
                } else if (uninstallSelectionEnabled) {
                    UninstallSelectionBadge(selected = isSelected, tileColor = tileColor)
                }
            }
            Text(
                    text = app.appName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
            )
        }

        if (isSelecting || appActions == null || appState == null) return@Box
        AppItemDropdownMenu(
                expanded = showOptions,
                onDismiss = { showOptions = false },
                isPinned = appState.isPinned,
                showUninstall = appState.showUninstall,
                hasNickname = appState.hasNickname,
                hasTrigger = appState.hasTrigger,
                shortcuts = shortcuts,
                appInfo = app,
                iconPackPackage = iconPackPackage,
                appIconShape = appIconShape,
                onShortcutClick = appActions.onShortcutClick,
                onAppInfoClick = appActions.onAppInfoClick,
                onHideApp = appActions.onHideApp,
                onDisableShortcut = appActions.onDisableAppShortcut,
                onPinApp = appActions.onPinApp,
                onUnpinApp = appActions.onUnpinApp,
                onUninstallClick = appActions.onUninstallClick,
                onNicknameClick = appActions.onNicknameClick,
                onTriggerClick = appActions.onTriggerClick,
                onAddToHome = appActions.onAddToHome,
                onOpenInSplitScreen = appActions.onOpenInSplitScreen,
        )
    }
}
