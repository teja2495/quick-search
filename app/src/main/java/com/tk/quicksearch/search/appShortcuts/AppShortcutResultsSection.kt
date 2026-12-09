package com.tk.quicksearch.search.appShortcuts

import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.search.appSettings.AppSettingsTarget
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonSegment
import com.tk.quicksearch.search.searchScreen.shared.segmentedRowsActive
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerPadding
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.AnimatedResultRows
import com.tk.quicksearch.search.searchScreen.shared.compactEdgeToEdge
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuDivider
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.ItemMenuLongPressOption
import com.tk.quicksearch.shared.ui.components.ItemMenuPopup
import com.tk.quicksearch.shared.ui.components.ItemMenuRow
import com.tk.quicksearch.shared.ui.components.ItemMenuTile
import com.tk.quicksearch.shared.ui.components.itemMenuRemoveOption
import com.tk.quicksearch.R
import com.tk.quicksearch.pinnedNotifications.PinnedNotifications
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.search.searchScreen.components.ExpandButton
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonDivider
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.isUserCreatedShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.ShortcutIcon
import com.tk.quicksearch.search.data.appShortcutRepository.rememberShortcutIcon
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutDisplayName
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.appSettings.LocalOpenAppSettingDestination
import com.tk.quicksearch.search.core.LocalItemCustomizationRemover
import com.tk.quicksearch.search.searchScreen.LocalOverlayDividerColor
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.PredictedSubmitTarget
import com.tk.quicksearch.search.searchScreen.SearchScreenConstants
import com.tk.quicksearch.search.searchScreen.components.ExpandableResultsCard
import com.tk.quicksearch.search.searchScreen.components.topPredictedRowContainer
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus

private const val ROW_MIN_HEIGHT = 52
private const val ICON_SIZE = 32
private const val OVERRIDE_ICON_SIZE = 26

@Composable
fun AppShortcutResultsSection(
        shortcuts: List<StaticShortcut>,
        isExpanded: Boolean,
        pinnedShortcutIds: Set<String>,
        excludedShortcutIds: Set<String>,
        onShortcutClick: (StaticShortcut) -> Unit,
        onTogglePin: (StaticShortcut) -> Unit,
        onMovePinned: (StaticShortcut, Boolean) -> Unit = { _, _ -> },
        onDisable: (StaticShortcut) -> Unit,
        onDisableAllForApp: (StaticShortcut) -> Unit,
        onAppInfoClick: (StaticShortcut) -> Unit,
        onNicknameClick: (StaticShortcut) -> Unit,
        onTriggerClick: (StaticShortcut) -> Unit,
        onEditCustomShortcut: (StaticShortcut) -> Unit = {},
        onEditShortcutIcon: (StaticShortcut) -> Unit = {},
        getShortcutNickname: (String) -> String?,
        getShortcutTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
        showAllResults: Boolean,
        showExpandControls: Boolean,
        onExpandClick: () -> Unit,
        expandedCardMaxHeight: Dp = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
        iconPackPackage: String?,
        showWallpaperBackground: Boolean,
        predictedTarget: PredictedSubmitTarget? = null,
        fillExpandedHeight: Boolean = false,
        showPinnedItemMenu: Boolean = false,
) {
        val overlayCardColor = LocalOverlayResultCardColor.current
        val overlayDividerColor = LocalOverlayDividerColor.current
        if (shortcuts.isEmpty()) return

        val predictedShortcutId = (predictedTarget as? PredictedSubmitTarget.AppShortcut)?.id
        val hasPredictedShortcut =
                predictedShortcutId != null &&
                        shortcuts.any { shortcut -> shortcutKey(shortcut) == predictedShortcutId }
        val displayAsExpanded = isExpanded || showAllResults
        val useCardLevelPrediction =
                hasPredictedShortcut && (!displayAsExpanded || shortcuts.size == 1)

        val scrollState = rememberScrollState()

        Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        ) {
                ExpandableResultsCard(
                        resultCount = shortcuts.size,
                        isExpanded = isExpanded,
                        showAllResults = showAllResults,
                        isTopPredicted = useCardLevelPrediction,
                        showExpandControls = showExpandControls,
                        expandedCardMaxHeight = expandedCardMaxHeight,
                        hasScrollableContent = scrollState.maxValue > 0,
                        fillExpandedHeight = fillExpandedHeight,
                        showWallpaperBackground = showWallpaperBackground,
                        overlayCardColor = overlayCardColor,
                    segmented = true,
                ) { contentModifier, cardState ->
                        val displayShortcuts =
                                if (cardState.displayAsExpanded) {
                                        shortcuts
                                } else {
                                        shortcuts.take(SearchScreenConstants.INITIAL_RESULT_COUNT)
                                }
                        Column(
                                modifier =
                                        contentModifier.then(
                                                if (isExpanded) {
                                                        Modifier.verticalScroll(scrollState)
                                                } else {
                                                        Modifier
                                                },
                                        ),
                        ) {
                                AppShortcutsCardContent(
                                        displayShortcuts = displayShortcuts,
                                        isStillListed = { key -> shortcuts.any { shortcutKey(it) == key } },
                                        overlayDividerColor = overlayDividerColor,
                                        showWallpaperBackground = showWallpaperBackground,
                                        pinnedShortcutIds = pinnedShortcutIds,
                                        excludedShortcutIds = excludedShortcutIds,
                                        onShortcutClick = onShortcutClick,
                                        onTogglePin = onTogglePin,
                                        onMovePinned = onMovePinned,
                                        onDisable = onDisable,
                                        onDisableAllForApp = onDisableAllForApp,
                                        onAppInfoClick = onAppInfoClick,
                                        onNicknameClick = onNicknameClick,
                                        onTriggerClick = onTriggerClick,
                                        onEditCustomShortcut = onEditCustomShortcut,
                                        onEditShortcutIcon = onEditShortcutIcon,
                                        getShortcutNickname = getShortcutNickname,
                                        getShortcutTrigger = getShortcutTrigger,
                                        iconPackPackage = iconPackPackage,
                                        shouldShowExpandButton = cardState.shouldShowExpandButton,
                                        onExpandClick = onExpandClick,
                                        predictedShortcutId = predictedShortcutId,
                                        useCardLevelPrediction = useCardLevelPrediction,
                                        bottomContentPadding =
                                                if (cardState.shouldFillExpandedHeight) {
                                                        DesignTokens.SpacingSmall
                                                } else {
                                                        0.dp
                                                },
                                        showPinnedItemMenu = showPinnedItemMenu,
                                )
                        }
                }
        }
}

@Composable
private fun AppShortcutsCardContent(
        displayShortcuts: List<StaticShortcut>,
        isStillListed: (String) -> Boolean = { false },
        overlayDividerColor: Color?,
        showWallpaperBackground: Boolean = false,
        pinnedShortcutIds: Set<String>,
        excludedShortcutIds: Set<String>,
        onShortcutClick: (StaticShortcut) -> Unit,
        onTogglePin: (StaticShortcut) -> Unit,
        onMovePinned: (StaticShortcut, Boolean) -> Unit,
        onDisable: (StaticShortcut) -> Unit,
        onDisableAllForApp: (StaticShortcut) -> Unit,
        onAppInfoClick: (StaticShortcut) -> Unit,
        onNicknameClick: (StaticShortcut) -> Unit,
        onTriggerClick: (StaticShortcut) -> Unit,
        onEditCustomShortcut: (StaticShortcut) -> Unit,
        onEditShortcutIcon: (StaticShortcut) -> Unit,
        getShortcutNickname: (String) -> String?,
        getShortcutTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
        iconPackPackage: String?,
        shouldShowExpandButton: Boolean,
        onExpandClick: () -> Unit,
        predictedShortcutId: String?,
        useCardLevelPrediction: Boolean,
        bottomContentPadding: Dp,
        showPinnedItemMenu: Boolean,
) {
        val segmentCount = displayShortcuts.size + if (shouldShowExpandButton) 1 else 0
        val segmented = segmentedRowsActive()
        Column(
                modifier =
                        Modifier.padding(
                                horizontal = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                                vertical = resultRowsContainerVerticalPadding(4.dp),
                        )
                                .padding(bottom = bottomContentPadding),
        ) {
                val trailingSegments = segmentCount - displayShortcuts.size
                AnimatedResultRows(
                        items = displayShortcuts,
                        keyOf = { shortcutKey(it) },
                        isStillListed = isStillListed,
                ) { shortcut, slot ->
                        run {
                                val shortcutId = shortcutKey(shortcut)
                                val isPredictedShortcut =
                                        predictedShortcutId != null && shortcutId == predictedShortcutId
                                val showPredictedOnRow =
                                        isPredictedShortcut && !useCardLevelPrediction
                                ResultSegment(
                                        index = slot.index,
                                        count = slot.count + trailingSegments,
                                        cornerIndex = slot.cornerIndex,
                                        cornerCount = slot.cornerCount?.plus(trailingSegments),
                                ) {
                                AppShortcutRow(
                                        shortcut = shortcut,
                                        isPinned = pinnedShortcutIds.contains(shortcutId),
                                        hasNickname = !getShortcutNickname(shortcutId).isNullOrBlank(),
                                        hasTrigger = getShortcutTrigger(shortcutId)?.word?.isNotBlank() == true,
                                        onShortcutClick = onShortcutClick,
                                        onTogglePin = onTogglePin,
                                        onMovePinned = onMovePinned,
                                        onDisable = onDisable,
                                        onDisableAllForApp = onDisableAllForApp,
                                        onAppInfoClick = onAppInfoClick,
                                        onNicknameClick = onNicknameClick,
                                        onTriggerClick = onTriggerClick,
                                        onEditCustomShortcut = onEditCustomShortcut,
                                        onEditShortcutIcon = onEditShortcutIcon,
                                        iconPackPackage = iconPackPackage,
                                        isPredicted = showPredictedOnRow,
                                        showPinnedItemMenu = showPinnedItemMenu,
                                )
                                }
                                if (slot.dividerBelow && !showPredictedOnRow) {
                                        ResultRowDivider(showWallpaperBackground, color = overlayDividerColor)
                                }
                        }
                }

                if (shouldShowExpandButton && segmented) {
                        ExpandButtonSegment(index = segmentCount - 1, count = segmentCount, onClick = onExpandClick, textResId = R.string.action_expand_more_shortcuts)
                } else if (shouldShowExpandButton) {
                        ExpandButtonDivider(showWallpaperBackground)
                        ExpandButton(
                                onClick = onExpandClick,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                                textResId = R.string.action_expand_more_shortcuts,
                        )
                }
        }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppShortcutRow(
        shortcut: StaticShortcut,
        isPinned: Boolean,
        hasNickname: Boolean,
        hasTrigger: Boolean = false,
        onShortcutClick: (StaticShortcut) -> Unit,
        onTogglePin: (StaticShortcut) -> Unit,
        onMovePinned: (StaticShortcut, Boolean) -> Unit = { _, _ -> },
        onDisable: (StaticShortcut) -> Unit,
        onDisableAllForApp: (StaticShortcut) -> Unit,
        onAppInfoClick: (StaticShortcut) -> Unit,
        onNicknameClick: (StaticShortcut) -> Unit,
        onTriggerClick: (StaticShortcut) -> Unit = {},
        onEditCustomShortcut: (StaticShortcut) -> Unit,
        onEditShortcutIcon: (StaticShortcut) -> Unit,
        iconPackPackage: String?,
        showAppLabel: Boolean = true,
        subtitleText: String? = null,
        enableLongPress: Boolean = true,
        onLongPressOverride: (() -> Unit)? = null,
        icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
        iconTint: Color = MaterialTheme.colorScheme.secondary,
        isPredicted: Boolean = false,
        showPinnedItemMenu: Boolean = false,
) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val customizationRemover = LocalItemCustomizationRemover.current
        var showOptions by remember { mutableStateOf(false) }
        val view = LocalView.current
        val displayName = shortcutDisplayName(shortcut)
        val iconSizePx = with(LocalDensity.current) { ICON_SIZE.dp.roundToPx() }
        val iconBitmap =
                if (icon == null) {
                        rememberShortcutIcon(shortcut = shortcut, iconSizePx = iconSizePx)
                } else {
                        null
                }
        val displayIcon =
                iconBitmap
                        ?: if (icon == null) {
                                rememberAppIcon(
                                        packageName = shortcut.packageName,
                                        iconPackPackage = iconPackPackage,
                                ).bitmap
                        } else {
                                null
                        }
        val hasEmbeddedOrOverrideIcon = !shortcut.iconBase64.isNullOrBlank()
        // Icons load off the main thread. Keep the row at full height while they do and leave only
        // the icon slot empty; skipping the row collapsed its card to a sliver for a frame or two.
        val iconPending = displayIcon == null && icon == null && !hasEmbeddedOrOverrideIcon

        Row(
                modifier =
                        Modifier.fillMaxWidth()
                                .heightIn(min = ROW_MIN_HEIGHT.dp)
                                .topPredictedRowContainer(isTopPredicted = isPredicted)
                                .combinedClickable(
                                        role = Role.Button,
                                        onClick = {
                                                hapticConfirm(view)()
                                                onShortcutClick(shortcut)
                                        },
                                        onLongClickLabel = stringResource(R.string.desc_show_options),
                                        onLongClick = onLongPressOverride
                                                        ?: if (enableLongPress) {
                                                                { showOptions = true }
                                                        } else {
                                                                null
                                                        },
                                )
                                .padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                verticalAlignment = Alignment.CenterVertically,
        ) {
                val leadingIconStartPadding =
                        if (icon != null) DesignTokens.SpacingSmall else DesignTokens.SpacingXSmall
                Box(modifier = Modifier.padding(start = leadingIconStartPadding)) {
                        if (icon != null) {
                                Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(OVERRIDE_ICON_SIZE.dp),
                                )
                        } else if (iconPending) {
                                Box(modifier = Modifier.size(ICON_SIZE.dp))
                        } else {
                                ShortcutIcon(
                                        icon = displayIcon,
                                        displayName = displayName,
                                        size = ICON_SIZE.dp,
                                )
                        }
                }

                Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
                ) {
                        val secondaryText =
                                if (showAppLabel) {
                                        subtitleText?.takeIf { it.isNotBlank() } ?: shortcut.appLabel
                                } else {
                                        null
                                }
                        Text(
                                text = rememberQueryHighlightedText(displayName),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                        )
                        if (!secondaryText.isNullOrBlank()) {
                                Text(
                                        text = rememberQueryHighlightedText(secondaryText),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                )
                        }
                }

                if (enableLongPress && onLongPressOverride == null) {
                        AppShortcutDropdownMenu(
                                shortcut = shortcut,
                                expanded = showOptions,
                                onDismissRequest = { showOptions = false },
                                isPinned = isPinned,
                                hasNickname = hasNickname,
                                hasTrigger = hasTrigger,
                                onTogglePin = { onTogglePin(shortcut) },
                                onMoveUp = { onMovePinned(shortcut, true) },
                                onMoveDown = { onMovePinned(shortcut, false) },
                                onDisable = { onDisable(shortcut) },
                                onDisableAllForApp = { onDisableAllForApp(shortcut) },
                                onAppInfoClick = { onAppInfoClick(shortcut) },
                                onNicknameClick = { onNicknameClick(shortcut) },
                                onTriggerClick = { onTriggerClick(shortcut) },
                                onRemoveNickname = customizationRemover?.let { remover -> { remover.removeAppShortcutNickname(shortcut) } },
                                onRemoveTrigger = customizationRemover?.let { remover -> { remover.removeAppShortcutTrigger(shortcut) } },
                                onEditCustomShortcut = onEditCustomShortcut,
                                onEditShortcutIcon = onEditShortcutIcon,
                                onAddToHome = {
                                        com.tk.quicksearch.search.common.AddToHomeHandler(context)
                                                .addAppShortcutToHome(shortcut)
                                },
                                iconPackPackage = iconPackPackage,
                                showPinnedItemMenu = showPinnedItemMenu,
                        )
                }
        }
}

/** The regular long-press options of an app shortcut result, for tiles outside the shortcuts list. */
@Composable
internal fun AppShortcutResultMenu(
        shortcut: StaticShortcut,
        expanded: Boolean,
        onDismissRequest: () -> Unit,
        isPinned: Boolean,
        hasNickname: Boolean,
        hasTrigger: Boolean,
        onTogglePin: (StaticShortcut) -> Unit,
        onDisable: (StaticShortcut) -> Unit,
        onDisableAllForApp: (StaticShortcut) -> Unit,
        onAppInfoClick: (StaticShortcut) -> Unit,
        onNicknameClick: (StaticShortcut) -> Unit,
        onTriggerClick: (StaticShortcut) -> Unit,
        onEditCustomShortcut: (StaticShortcut) -> Unit,
        onEditShortcutIcon: (StaticShortcut) -> Unit,
        iconPackPackage: String?,
) {
        val context = LocalContext.current
        val customizationRemover = LocalItemCustomizationRemover.current
        val addToHomeHandler =
                remember(context) { com.tk.quicksearch.search.common.AddToHomeHandler(context) }
        AppShortcutDropdownMenu(
                shortcut = shortcut,
                expanded = expanded,
                onDismissRequest = onDismissRequest,
                isPinned = isPinned,
                hasNickname = hasNickname,
                hasTrigger = hasTrigger,
                onTogglePin = { onTogglePin(shortcut) },
                onDisable = { onDisable(shortcut) },
                onDisableAllForApp = { onDisableAllForApp(shortcut) },
                onAppInfoClick = { onAppInfoClick(shortcut) },
                onNicknameClick = { onNicknameClick(shortcut) },
                onTriggerClick = { onTriggerClick(shortcut) },
                onRemoveNickname = customizationRemover?.let { remover -> { remover.removeAppShortcutNickname(shortcut) } },
                onRemoveTrigger = customizationRemover?.let { remover -> { remover.removeAppShortcutTrigger(shortcut) } },
                onEditCustomShortcut = onEditCustomShortcut,
                onEditShortcutIcon = onEditShortcutIcon,
                onAddToHome = { addToHomeHandler.addAppShortcutToHome(shortcut) },
                iconPackPackage = iconPackPackage,
        )
}

private data class AppShortcutMenuItem(
        val textResId: Int,
        val icon: @Composable () -> Unit,
        val onClick: () -> Unit,
        val group: ItemMenuGroup = ItemMenuGroup.ACTIONS,
        val textArg: String? = null,
        val longPressOption: ItemMenuLongPressOption? = null,
)

/** Where an item appears in the long-press [ItemMenuPopup]. */
private enum class ItemMenuGroup {
        ACTIONS,
        APPEARANCE,
        BEHAVIOR,
        SYSTEM,
}

@Composable
private fun AppShortcutDropdownMenu(
        shortcut: StaticShortcut,
        expanded: Boolean,
        onDismissRequest: () -> Unit,
        isPinned: Boolean,
        hasNickname: Boolean,
        hasTrigger: Boolean,
        onTogglePin: () -> Unit,
        onMoveUp: () -> Unit = {},
        onMoveDown: () -> Unit = {},
        onDisable: () -> Unit,
        onDisableAllForApp: () -> Unit,
        onAppInfoClick: () -> Unit,
        onNicknameClick: () -> Unit,
        onTriggerClick: () -> Unit,
        /** Clears the nickname or trigger from a long press on its tile; null hides that option. */
        onRemoveNickname: (() -> Unit)? = null,
        onRemoveTrigger: (() -> Unit)? = null,
        onEditCustomShortcut: (StaticShortcut) -> Unit,
        onEditShortcutIcon: (StaticShortcut) -> Unit,
        onAddToHome: () -> Unit,
        iconPackPackage: String?,
        showPinnedItemMenu: Boolean = false,
) {
        // Every result row composes its menu while closed; skip menu state, preferences,
        // icons, and menu item list allocation until the menu has actually been opened.
        var hasOpened by remember { mutableStateOf(expanded) }
        LaunchedEffect(expanded) { if (expanded) hasOpened = true }
        val isActive = expanded || hasOpened
        if (!isActive) return

        val context = LocalContext.current
        val isDefaultLauncher = context.cachedDefaultHomeAppStatus()
        val displayName = shortcutDisplayName(shortcut)
        val density = LocalDensity.current
        val iconSizePx = remember(density) { with(density) { 40.dp.roundToPx().coerceAtLeast(1) } }
        val iconBitmap = rememberShortcutIcon(shortcut = shortcut, iconSizePx = iconSizePx)
        val headerIcon =
                iconBitmap
                        ?: rememberAppIcon(
                                packageName = shortcut.packageName,
                                iconPackPackage = iconPackPackage,
                        ).bitmap
        val isUserCreated = isUserCreatedShortcut(shortcut)
        val notificationAction = CustomWidgetButtonAction.AppShortcut(
                packageName = shortcut.packageName,
                appLabel = shortcut.appLabel,
                id = shortcut.id,
                shortLabel = shortcut.shortLabel,
                longLabel = shortcut.longLabel,
                iconResId = shortcut.iconResId,
                iconBase64 = shortcut.iconBase64,
                enabled = shortcut.enabled,
                intents = shortcut.intents,
        )
        val isPinnedToNotifications = remember(shortcut, expanded) {
                isActive && PinnedNotifications.isPinned(context, notificationAction)
        }
        val openAppSettingDestination = LocalOpenAppSettingDestination.current
        val hasIconOverride = remember(shortcut, expanded) {
                isActive &&
                        UserAppPreferences(context).getAllAppShortcutIconOverrides()[shortcutKey(shortcut)]
                                .isNullOrBlank().not()
        }

        // Removing keeps the menu open, so the menu tracks it until it's next opened.
        var triggerRemoved by remember(expanded) { mutableStateOf(false) }
        var nicknameRemoved by remember(expanded) { mutableStateOf(false) }
        val triggerSet = hasTrigger && !triggerRemoved
        val nicknameSet = hasNickname && !nicknameRemoved
        val removeTriggerOption = itemMenuRemoveOption(
                onRemoveTrigger?.takeIf { triggerSet }?.let { remove -> { triggerRemoved = true; remove() } },
        )
        val removeNicknameOption = itemMenuRemoveOption(
                onRemoveNickname?.takeIf { nicknameSet }?.let { remove -> { nicknameRemoved = true; remove() } },
        )
        val menuItems = buildList {
                if (showPinnedItemMenu && isPinned) {
                        add(AppShortcutMenuItem(
                                textResId = R.string.action_unpin_app,
                                icon = { Icon(painter = painterResource(R.drawable.ic_unpin), contentDescription = null, tint = AppColors.ItemMenuActiveIconTint) },
                                onClick = { onDismissRequest(); onTogglePin() },
                        ))
                        add(AppShortcutMenuItem(
                                textResId = R.string.action_move_up,
                                icon = { Icon(imageVector = MaterialSymbols.ArrowUpward, contentDescription = null) },
                                onClick = { onDismissRequest(); onMoveUp() },
                        ))
                        add(AppShortcutMenuItem(
                                textResId = R.string.action_move_down,
                                icon = { Icon(imageVector = MaterialSymbols.ArrowDownward, contentDescription = null) },
                                onClick = { onDismissRequest(); onMoveDown() },
                        ))
                        return@buildList
                }
                add(AppShortcutMenuItem(
                        textResId = if (isPinned) R.string.action_unpin_app else R.string.action_pin_app,
                        icon = {
                                Icon(
                                        painter = painterResource(if (isPinned) R.drawable.ic_unpin else R.drawable.ic_pin),
                                        contentDescription = null,
                                        tint = if (isPinned) AppColors.ItemMenuActiveIconTint else LocalContentColor.current,
                                )
                        },
                        onClick = { onDismissRequest(); onTogglePin() },
                ))
                add(AppShortcutMenuItem(
                        textResId = R.string.action_add_trigger,
                        icon = { Icon(imageVector = MaterialSymbols.Bolt, contentDescription = null, tint = if (triggerSet) AppColors.ItemMenuActiveIconTint else LocalContentColor.current) },
                        onClick = { onDismissRequest(); onTriggerClick() },
                        longPressOption = removeTriggerOption,
                ))
                add(AppShortcutMenuItem(
                        textResId = R.string.common_nickname,
                        icon = { Icon(imageVector = MaterialSymbols.Edit, contentDescription = null, tint = if (nicknameSet) AppColors.ItemMenuActiveIconTint else LocalContentColor.current) },
                        onClick = { onDismissRequest(); onNicknameClick() },
                        longPressOption = removeNicknameOption,
                ))
                add(AppShortcutMenuItem(
                        textResId = R.string.action_disable_app_shortcut,
                        icon = { Icon(imageVector = MaterialSymbols.Block, contentDescription = null) },
                        onClick = { onDismissRequest(); onDisable() },
                ))

                if (isUserCreated) {
                        add(AppShortcutMenuItem(
                                textResId = R.string.settings_edit_label,
                                icon = { Icon(imageVector = MaterialSymbols.Edit, contentDescription = null) },
                                onClick = { onDismissRequest(); onEditCustomShortcut(shortcut) },
                                group = ItemMenuGroup.APPEARANCE,
                        ))
                } else {
                        add(AppShortcutMenuItem(
                                textResId = R.string.action_edit_icon,
                                icon = { Icon(imageVector = MaterialSymbols.Image, contentDescription = null, tint = if (hasIconOverride) AppColors.ItemMenuActiveIconTint else LocalContentColor.current) },
                                onClick = { onDismissRequest(); onEditShortcutIcon(shortcut) },
                                group = ItemMenuGroup.APPEARANCE,
                        ))
                }
                add(AppShortcutMenuItem(
                        textResId = if (isPinnedToNotifications) R.string.action_unpin_from_notifications else R.string.action_pin_to_notifications,
                        icon = {
                            if (isPinnedToNotifications) {
                                Icon(painter = painterResource(R.drawable.ic_unpin), contentDescription = null, tint = AppColors.ItemMenuActiveIconTint)
                            } else {
                                Icon(imageVector = MaterialSymbols.PinEnd, contentDescription = null)
                            }
                        },
                        onClick = { onDismissRequest(); PinnedNotifications.toggle(context, notificationAction) },
                        group = ItemMenuGroup.APPEARANCE,
                ))

                if (!isDefaultLauncher) {
                        add(AppShortcutMenuItem(
                                textResId = R.string.action_add_to_home,
                                icon = { Icon(imageVector = MaterialSymbols.Home, contentDescription = null) },
                                onClick = { onDismissRequest(); onAddToHome() },
                                group = ItemMenuGroup.BEHAVIOR,
                        ))
                }
                add(AppShortcutMenuItem(
                        textResId = R.string.action_app_info,
                        icon = { Icon(imageVector = MaterialSymbols.Info, contentDescription = null) },
                        onClick = { onDismissRequest(); onAppInfoClick() },
                        group = ItemMenuGroup.BEHAVIOR,
                ))
                openAppSettingDestination?.let { openDestination ->
                        add(AppShortcutMenuItem(
                                textResId = R.string.action_app_shortcuts_settings,
                                icon = { Icon(imageVector = MaterialSymbols.Settings, contentDescription = null) },
                                onClick = { onDismissRequest(); openDestination(AppSettingsTarget.Page(SettingsDetailType.APP_SHORTCUTS)) },
                                group = ItemMenuGroup.BEHAVIOR,
                        ))
                }
                add(AppShortcutMenuItem(
                        textResId = R.string.action_disable_all_app_shortcuts_named,
                        textArg = shortcut.appLabel,
                        icon = { Icon(imageVector = MaterialSymbols.Block, contentDescription = null) },
                        onClick = { onDismissRequest(); onDisableAllForApp() },
                        group = ItemMenuGroup.SYSTEM,
                ))
                if (!isUserCreated && shortcut.packageName != context.packageName) {
                        val appLabel = shortcut.appLabel.takeIf { it.isNotBlank() }
                        add(AppShortcutMenuItem(
                                textResId = if (appLabel != null) R.string.action_uninstall_named else R.string.action_uninstall_app,
                                textArg = appLabel,
                                icon = { Icon(imageVector = MaterialSymbols.DeleteOutline, contentDescription = null) },
                                onClick = {
                                        onDismissRequest()
                                        AppLockGate.runAfterUnlock(context, shortcut.packageName, shortcut.appLabel) {
                                                try {
                                                        val intent = Intent(Intent.ACTION_DELETE).apply {
                                                                data = Uri.parse("package:${shortcut.packageName}")
                                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                        context.startActivity(intent)
                                                } catch (_: Exception) {}
                                        }
                                },
                                group = ItemMenuGroup.SYSTEM,
                        ))
                }
        }

        if (showPinnedItemMenu && isPinned) {
                AppDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = onDismissRequest,
                ) {
                        menuItems.forEachIndexed { index, item ->
                                if (index > 0) {
                                        AppDropdownMenuDivider()
                                }
                                AppDropdownMenuItem(
                                    text = stringResource(item.textResId),
                                    leadingIcon = item.icon,
                                    onClick = item.onClick,
                                )
                        }
                }
                return
        }

        if (expanded) {
                val rowsByGroup = menuItems.groupBy { it.group }.mapValues { (_, items) ->
                        items.map { item ->
                                ItemMenuRow(
                                        label = item.textArg?.let { stringResource(item.textResId, it) }
                                                ?: stringResource(item.textResId),
                                        icon = item.icon,
                                        onClick = item.onClick,
                                        destructive = item.textResId == R.string.action_uninstall_app ||
                                                item.textResId == R.string.action_uninstall_named,                                )
                        }
                }
                ItemMenuPopup(
                        onDismiss = onDismissRequest,
                        leadingContent = {
                                headerIcon?.let { bitmap ->
                                        Image(
                                                bitmap = bitmap,
                                                contentDescription = displayName,
                                                modifier = Modifier.size(40.dp).clip(AppShapes.iconTile),
                                                contentScale = ContentScale.Fit,
                                        )
                                }
                        },
                        title = {
                                Column {
                                        Text(
                                                text = displayName,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                                text = shortcut.appLabel,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                }
                        },
                        shortcutsTitle = stringResource(R.string.app_menu_section_shortcuts),
                        actionsTitle = stringResource(R.string.app_menu_section_actions),
                        actions = menuItems.filter { it.group == ItemMenuGroup.ACTIONS }.map { item ->
                                ItemMenuTile(
                                        label = stringResource(item.textResId),
                                        icon = item.icon,
                                        onClick = item.onClick,
                                        longPressOption = item.longPressOption,
                                )
                        },
                        rows = listOf(ItemMenuGroup.APPEARANCE, ItemMenuGroup.BEHAVIOR, ItemMenuGroup.SYSTEM).flatMap { rowsByGroup[it].orEmpty() },
                )
        }
}
