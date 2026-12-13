package com.tk.quicksearch.settings.appearanceSettings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.search.data.preferences.SwipeDirection
import com.tk.quicksearch.search.data.preferences.actionKey
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import com.tk.quicksearch.settings.shared.SettingsNestedCheckbox
import com.tk.quicksearch.shared.ui.components.SettingsRevealVisibility
import com.tk.quicksearch.shared.ui.components.SegmentedTileToggleHorizontalPadding
import com.tk.quicksearch.shared.ui.components.SegmentedTileContentPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.core.IconPackInfo
import com.tk.quicksearch.app.LauncherAppIcon
import com.tk.quicksearch.search.core.ResultCardStyle
import com.tk.quicksearch.search.core.SearchBarStyle
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.AccentColorMode
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.preferences.BasePreferences
import com.tk.quicksearch.search.data.preferences.SwipeGestureAction
import com.tk.quicksearch.settings.settingsDetailScreen.PriorityReorderDialog
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.ExpandableCardStack
import com.tk.quicksearch.shared.ui.components.ExpandableSegmentedGroup
import com.tk.quicksearch.settings.shared.SettingsToggleRow
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.settings.searchEngineSettings.SearchEngineStyleTileContent

/** Complete appearance settings section with all appearance-related components and dialogs. */
@Composable
fun AppearanceSettingsSection(
        oneHandedMode: Boolean,
        onToggleOneHandedMode: (Boolean) -> Unit,
        bottomSearchBarEnabled: Boolean,
        overlayModeEnabled: Boolean,
        onToggleBottomSearchBar: (Boolean) -> Unit,
        compactLayoutEnabled: Boolean,
        onToggleCompactLayout: (Boolean) -> Unit,
        showSectionTitles: Boolean,
        onToggleShowSectionTitles: (Boolean) -> Unit,
        unifiedPinnedItemsEnabled: Boolean,
        onToggleUnifiedPinnedItems: (Boolean) -> Unit,
        homePinnedSectionOrder: List<SearchSection>,
        onHomePinnedSectionOrderChange: (List<SearchSection>) -> Unit,
        pinnedAppShortcutsInAppGrid: Boolean,
        onTogglePinnedAppShortcutsInAppGrid: (Boolean) -> Unit,
        compactPinnedContacts: Boolean,
        onToggleCompactPinnedContacts: (Boolean) -> Unit,
        compactPinnedContactLabels: Boolean,
        onToggleCompactPinnedContactLabels: (Boolean) -> Unit,
        showStatusBar: Boolean,
        onToggleShowStatusBar: (Boolean) -> Unit,
        searchChromeBlurEnabled: Boolean,
        onToggleSearchChromeBlur: (Boolean) -> Unit,
        settingsIconEnabled: Boolean,
        onToggleSettingsIcon: (Boolean) -> Unit,
        wallpaperBackgroundAlpha: Float,
        wallpaperBlurRadius: Float,
        onWallpaperBackgroundAlphaChange: (Float) -> Unit,
        onWallpaperBlurRadiusChange: (Float) -> Unit,
        appTheme: AppTheme,
        overlayThemeIntensity: Float,
        overlayTransparency: Float,
        onOverlayTransparencyChange: (Float) -> Unit,
        fontScaleMultiplier: Float,
        useSystemFont: Boolean,
        homeTextColorOverride: com.tk.quicksearch.search.core.HomeTextColor?,
        onSetAppTheme: (AppTheme) -> Unit,
        onOverlayThemeIntensityChange: (Float) -> Unit,
        appThemeMode: com.tk.quicksearch.search.core.AppThemeMode,
        onSetAppThemeMode: (com.tk.quicksearch.search.core.AppThemeMode) -> Unit,
        onFontScaleMultiplierChange: (Float) -> Unit,
        onUseSystemFontChange: (Boolean) -> Unit,
        onHomeTextColorChange: (com.tk.quicksearch.search.core.HomeTextColor) -> Unit,
        backgroundSource: BackgroundSource,
        customImageUri: String?,
        onSetBackgroundSource: (BackgroundSource) -> Unit,
        onPickCustomImage: () -> Unit,
        onRemoveCustomImage: () -> Unit,
        onRequestWallpaperPermission: () -> Unit,
        isSearchEngineCompactMode: Boolean,
        searchEngineCompactRowCount: Int,
        onToggleSearchEngineCompactMode: (Boolean) -> Unit,
        onSetSearchEngineCompactRowCount: (Int) -> Unit,
        enabledSearchEngines: List<SearchTarget>,
        selectedIconPackPackage: String?,
        availableIconPacks: List<IconPackInfo>,
        maskUnsupportedIconPackIcons: Boolean,
        showAppLabels: Boolean,
        onToggleAppLabels: (Boolean) -> Unit,
        showFullAppNames: Boolean = false,
        onToggleFullAppNames: (Boolean) -> Unit = {},
        phoneAppGridColumns: Int = com.tk.quicksearch.search.data.preferences.UiPreferences.DEFAULT_PHONE_APP_GRID_COLUMNS,
        onSetPhoneAppGridColumns: (Int) -> Unit = {},
        appIconSizeStep: Int = com.tk.quicksearch.search.data.preferences.UiPreferences.DEFAULT_APP_ICON_SIZE_STEP,
        onSetAppIconSizeStep: (Int) -> Unit = {},
        onSelectIconPack: (String?) -> Unit,
        onResetAllIcons: () -> Unit,
        onSetMaskUnsupportedIconPackIcons: (Boolean) -> Unit,
        onRefreshIconPacks: () -> Unit,
        onSearchIconPacks: () -> Unit,
        appIconShape: AppIconShape,
        onSetAppIconShape: (AppIconShape) -> Unit,
        onSetAppIconCornerPercent: (Int) -> Unit = {},
        launcherAppIcon: LauncherAppIcon,
        onSetLauncherAppIcon: (LauncherAppIcon) -> Unit,
        searchBarStyle: SearchBarStyle,
        onSetSearchBarStyle: (SearchBarStyle) -> Unit,
        resultCardStyle: ResultCardStyle,
        onSetResultCardStyle: (ResultCardStyle) -> Unit,
        themedIconsEnabled: Boolean,
        onThemedIconsToggle: (Boolean) -> Unit,
        deviceThemeEnabled: Boolean,
        onDeviceThemeToggle: (Boolean) -> Unit,
        amoledThemeEnabled: Boolean,
        onAmoledThemeToggle: (Boolean) -> Unit,
        accentColorMode: com.tk.quicksearch.search.core.AccentColorMode,
        customAccentColorArgb: Int,
        onAccentColorModeChange: (com.tk.quicksearch.search.core.AccentColorMode) -> Unit,
        onCustomAccentColorChange: (Int) -> Unit,
        hasWallpaperPermission: Boolean = true,
        wallpaperAvailable: Boolean = false,
        modifier: Modifier = Modifier,
) {
    val appearanceContext = androidx.compose.ui.platform.LocalContext.current
    val gesturePreferences =
        remember(appearanceContext) { UserAppPreferences(appearanceContext.applicationContext) }
    var settingsIconRequired by remember {
        mutableStateOf(gesturePreferences.actionFor(SwipeDirection.LEFT) != SwipeGestureAction.SETTINGS)
    }
    DisposableEffect(gesturePreferences) {
        val preferences =
            appearanceContext.applicationContext.getSharedPreferences(
                BasePreferences.PREFS_NAME,
                Context.MODE_PRIVATE,
            )
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SwipeDirection.LEFT.actionKey) {
                settingsIconRequired =
                    gesturePreferences.actionFor(SwipeDirection.LEFT) != SwipeGestureAction.SETTINGS
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var fontCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_FONT)) }
    var themeCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_THEME)) }
    var backgroundCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_BACKGROUND)) }
    var searchBarCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_SEARCH_BAR)) }
    var resultCardsCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_RESULT_CARDS)) }
    var layoutCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_LAYOUT)) }
    var pinnedCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_PINNED)) }
    var appIconsCardExpanded by remember { mutableStateOf(gesturePreferences.isAppearanceCardExpanded(CARD_APP_ICONS)) }
    var showIconPackDialog by remember { mutableStateOf(false) }
    var showPinnedSectionOrderDialog by rememberSaveable { mutableStateOf(false) }
    val hasIconPacks = availableIconPacks.isNotEmpty()
    val systemIconPackLabel = stringResource(R.string.settings_icon_pack_option_system)
    val selectedIconPackLabel =
            remember(selectedIconPackPackage, availableIconPacks, systemIconPackLabel) {
                availableIconPacks.firstOrNull { it.packageName == selectedIconPackPackage }?.label
                        ?: systemIconPackLabel
            }

    ExpandableCardStack(modifier = modifier) {
        card(expanded = fontCardExpanded) {
            FontSizeCard(
                    fontScaleMultiplier = fontScaleMultiplier,
                    onFontScaleMultiplierChange = onFontScaleMultiplierChange,
                    useSystemFont = useSystemFont,
                    onUseSystemFontChange = onUseSystemFontChange,
                    homeTextColorOverride = homeTextColorOverride,
                    onHomeTextColorChange = onHomeTextColorChange,
                    backgroundSource = backgroundSource,
                    customImageUri = customImageUri,
                    compactLayoutEnabled = compactLayoutEnabled,
                    expanded = fontCardExpanded,
                    onExpandedChange = { expanded ->
                        fontCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_FONT, expanded)
                    },
            )
        }
        card(expanded = themeCardExpanded) {
            AppThemeCard(
                    selectedTheme = appTheme,
                    overlayThemeIntensity = overlayThemeIntensity,
                    onThemeSelected = { theme ->
                        // Over a wallpaper or custom image, a new theme takes over the accent color.
                        val switchAccentToTheme =
                                theme != appTheme &&
                                        (accentColorMode == AccentColorMode.FROM_WALLPAPER ||
                                                (backgroundSource != BackgroundSource.THEME &&
                                                        accentColorMode != AccentColorMode.NONE))
                        onSetAppTheme(theme)
                        if (switchAccentToTheme) onAccentColorModeChange(AccentColorMode.NONE)
                    },
                    onOverlayThemeIntensityChange = onOverlayThemeIntensityChange,
                    overlayModeEnabled = overlayModeEnabled,
                    overlayTransparency = overlayTransparency,
                    onOverlayTransparencyChange = onOverlayTransparencyChange,
                    backgroundSource = backgroundSource,
                    onSetBackgroundSource = onSetBackgroundSource,
                    appThemeMode = appThemeMode,
                    onSetAppThemeMode = onSetAppThemeMode,
                    hasWallpaperPermission = hasWallpaperPermission,
                    deviceThemeEnabled = deviceThemeEnabled,
                    onDeviceThemeToggle = onDeviceThemeToggle,
                    amoledThemeEnabled = amoledThemeEnabled,
                    onAmoledThemeToggle = onAmoledThemeToggle,
                    accentColorMode = accentColorMode,
                    customAccentColorArgb = customAccentColorArgb,
                    wallpaperAccentAvailable =
                            hasWallpaperColorSource(backgroundSource, hasWallpaperPermission, wallpaperAvailable),
                    onAccentColorModeChange = onAccentColorModeChange,
                    onCustomAccentColorChange = onCustomAccentColorChange,
                    // Alternate launcher icons are adaptive icons (mipmap-anydpi-v26 only).
                    showLauncherIcon = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
                    launcherAppIcon = launcherAppIcon,
                    onSetLauncherAppIcon = onSetLauncherAppIcon,
                    expanded = themeCardExpanded,
                    onExpandedChange = { expanded ->
                        themeCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_THEME, expanded)
                    },
            )
        }
        card(expanded = backgroundCardExpanded && !overlayModeEnabled) {
            WallpaperCard(
                    wallpaperBackgroundAlpha = wallpaperBackgroundAlpha,
                    wallpaperBlurRadius = wallpaperBlurRadius,
                    onWallpaperBackgroundAlphaChange = onWallpaperBackgroundAlphaChange,
                    onWallpaperBlurRadiusChange = onWallpaperBlurRadiusChange,
                    backgroundSource = backgroundSource,
                    customImageUri = customImageUri,
                    onSetBackgroundSource = onSetBackgroundSource,
                    onPickCustomImage = onPickCustomImage,
                    onRemoveCustomImage = onRemoveCustomImage,
                    hasWallpaperPermission = hasWallpaperPermission,
                    wallpaperAvailable = wallpaperAvailable,
                    onRequestWallpaperPermission = onRequestWallpaperPermission,
                    appTheme = appTheme,
                    overlayThemeIntensity = overlayThemeIntensity,
                    amoledThemeEnabled = amoledThemeEnabled,
                    deviceThemeEnabled = deviceThemeEnabled,
                    expanded = backgroundCardExpanded,
                    onExpandedChange = { expanded ->
                        backgroundCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_BACKGROUND, expanded)
                    },
                    overlayModeEnabled = overlayModeEnabled,
            )
        }
        card(expanded = searchBarCardExpanded) {
            SearchBarStyleCard(
                    searchBarStyle = searchBarStyle,
                    onSetSearchBarStyle = onSetSearchBarStyle,
                    showWallpaperBackground = backgroundSource != BackgroundSource.THEME,
                    settingsIconEnabled = settingsIconEnabled,
                    settingsIconRequired = settingsIconRequired,
                    onToggleSettingsIcon = onToggleSettingsIcon,
                    searchChromeBlurEnabled = searchChromeBlurEnabled,
                    onToggleSearchChromeBlur = onToggleSearchChromeBlur,
                    fixedShape = SearchBarStyle.hasFixedShape(bottomSearchBarEnabled, isSearchEngineCompactMode),
                    enabledSearchEngines = enabledSearchEngines,
                    searchEngineCompactRowCount = searchEngineCompactRowCount,
                    appIconShape = appIconShape,
                    iconPackPackage = selectedIconPackPackage,
                    overlayModeEnabled = overlayModeEnabled,
                    expanded = searchBarCardExpanded,
                    onExpandedChange = { expanded ->
                        searchBarCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_SEARCH_BAR, expanded)
                    },
            )
        }
        card(expanded = resultCardsCardExpanded) {
            ResultCardStyleCard(
                    resultCardStyle = resultCardStyle,
                    onSetResultCardStyle = onSetResultCardStyle,
                    overlayModeEnabled = overlayModeEnabled,
                    expanded = resultCardsCardExpanded,
                    onExpandedChange = { expanded ->
                        resultCardsCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_RESULT_CARDS, expanded)
                    },
            )
        }
        card(expanded = layoutCardExpanded) {
            val layoutToggles =
                    listOf(
                            Triple(R.string.settings_layout_option_bottom_title, R.string.settings_layout_option_bottom_desc, oneHandedMode to onToggleOneHandedMode),
                            Triple(R.string.settings_bottom_searchbar_title, R.string.settings_bottom_searchbar_desc, bottomSearchBarEnabled to onToggleBottomSearchBar),
                            Triple(R.string.settings_compact_layout_title, R.string.settings_compact_layout_desc, compactLayoutEnabled to onToggleCompactLayout),
                            Triple(R.string.settings_show_status_bar_title, R.string.settings_show_status_bar_desc, showStatusBar to onToggleShowStatusBar),
                    )
            ExpandableSegmentedGroup(
                    title = stringResource(R.string.settings_layout_card_title),
                    icon = MaterialSymbols.HorizontalSplit,
                    description = stringResource(R.string.settings_layout_card_desc),
                    expanded = layoutCardExpanded,
                    onExpandedChange = { expanded ->
                        layoutCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_LAYOUT, expanded)
                    },
                    tileCount = 1 + layoutToggles.size,
                    firstTileContent = null,
            ) {
                AnimatedSegmentedTiles(firstIndex = 1) {
                    tile(key = "search_engine_style") {
                        SearchEngineStyleTileContent(
                                isSearchEngineCompactMode = isSearchEngineCompactMode,
                                onToggleSearchEngineCompactMode = onToggleSearchEngineCompactMode,
                                compactRowCount = searchEngineCompactRowCount,
                                onSetCompactRowCount = onSetSearchEngineCompactRowCount,
                        )
                    }
                    layoutToggles.forEach { (titleRes, descRes, toggle) ->
                        tile(key = titleRes) {
                            Column {
                                SettingsToggleRow(
                                        title = stringResource(titleRes),
                                        subtitle = stringResource(descRes),
                                        checked = toggle.first,
                                        onCheckedChange = toggle.second,
                                )
                                if (titleRes == R.string.settings_compact_layout_title) {
                                    SettingsRevealVisibility(visible = compactLayoutEnabled) {
                                        SettingsNestedCheckbox(
                                                label = stringResource(R.string.settings_show_section_titles),
                                                checked = showSectionTitles,
                                                onCheckedChange = onToggleShowSectionTitles,
                                                modifier =
                                                        Modifier.padding(
                                                                start = SegmentedTileToggleHorizontalPadding,
                                                                end = SegmentedTileToggleHorizontalPadding,
                                                                bottom = SegmentedTileContentPadding,
                                                        ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        card(expanded = pinnedCardExpanded) {
            ExpandableSegmentedGroup(
                    title = stringResource(R.string.settings_pinned_items_card_title),
                    icon = MaterialSymbols.PushPin,
                    description = stringResource(R.string.settings_pinned_items_card_desc),
                    expanded = pinnedCardExpanded,
                    onExpandedChange = { expanded ->
                        pinnedCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_PINNED, expanded)
                    },
                    tileCount = if (unifiedPinnedItemsEnabled) 4 else 5,
                    firstTileContent = null,
            ) {
                AnimatedSegmentedTiles(firstIndex = 1) {
                    tile(key = "unified_pinned") {
                        SettingsToggleRow(
                                title = stringResource(R.string.settings_unified_pinned_items_title),
                                subtitle = stringResource(R.string.settings_unified_pinned_items_desc),
                                checked = unifiedPinnedItemsEnabled,
                                onCheckedChange = onToggleUnifiedPinnedItems,
                        )
                    }
                    tile(
                            visible = !unifiedPinnedItemsEnabled,
                            key = "pinned_order",
                            onClick = { showPinnedSectionOrderDialog = true },
                    ) {
                        SegmentedTileRow(
                            title = stringResource(R.string.settings_pinned_sections_order_title),
                            description = stringResource(R.string.settings_pinned_sections_order_desc),
                            trailing = {
                                Icon(
                                    imageVector = MaterialSymbols.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                    tile(key = "compact_pinned_contacts") {
                        // Compact Pinned Contacts, with the labels option nested below while it's on.
                        Column {
                            SettingsToggleRow(
                                    title = stringResource(R.string.settings_compact_pinned_contacts_title),
                                    subtitle = stringResource(R.string.settings_compact_pinned_contacts_desc),
                                    checked = compactPinnedContacts,
                                    onCheckedChange = onToggleCompactPinnedContacts,
                            )
                            SettingsRevealVisibility(visible = compactPinnedContacts) {
                                SettingsNestedCheckbox(
                                        label = stringResource(R.string.settings_compact_pinned_contact_labels_checkbox_label),
                                        checked = compactPinnedContactLabels,
                                        onCheckedChange = onToggleCompactPinnedContactLabels,
                                        modifier =
                                                Modifier.padding(
                                                        start = SegmentedTileToggleHorizontalPadding,
                                                        end = SegmentedTileToggleHorizontalPadding,
                                                        bottom = SegmentedTileContentPadding,
                                                ),
                                )
                            }
                        }
                    }
                    tile(key = "pinned_shortcuts_in_grid") {
                        SettingsToggleRow(
                                title = stringResource(R.string.settings_pinned_app_shortcuts_in_app_grid_title),
                                subtitle = stringResource(R.string.settings_pinned_app_shortcuts_in_app_grid_desc),
                                checked = pinnedAppShortcutsInAppGrid,
                                onCheckedChange = onTogglePinnedAppShortcutsInAppGrid,
                        )
                    }
                }
            }
        }
        card(expanded = appIconsCardExpanded) {
            AppIconCard(
                    showAppLabels = showAppLabels,
                    onToggleAppLabels = onToggleAppLabels,
                    showFullAppNames = showFullAppNames,
                    onToggleFullAppNames = onToggleFullAppNames,
                    phoneAppGridColumns = phoneAppGridColumns,
                    onSetPhoneAppGridColumns = onSetPhoneAppGridColumns,
                    appIconSizeStep = appIconSizeStep,
                    onSetAppIconSizeStep = onSetAppIconSizeStep,
                    iconPackTitle =
                            androidx.compose.ui.res.stringResource(R.string.settings_icon_pack_title),
                    iconPackDescription =
                            if (hasIconPacks) {
                                androidx.compose.ui.res.stringResource(
                                        R.string.settings_app_language_desc,
                                        selectedIconPackLabel,
                                )
                            } else {
                                androidx.compose.ui.res.stringResource(
                                        R.string.settings_icon_pack_description_no_packs,
                                )
                            },
                    onIconPackClick = {
                        onRefreshIconPacks()
                        showIconPackDialog = true
                    },
                    appIconShape = appIconShape,
                    onSetAppIconShape = onSetAppIconShape,
                    onSetAppIconCornerPercent = onSetAppIconCornerPercent,
                    showThemedIconsToggle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                    themedIconsEnabled = themedIconsEnabled,
                    onThemedIconsToggle = onThemedIconsToggle,
                    expanded = appIconsCardExpanded,
                    onExpandedChange = { expanded ->
                        appIconsCardExpanded = expanded
                        gesturePreferences.setAppearanceCardExpanded(CARD_APP_ICONS, expanded)
                    },
            )
        }
    }

    if (showPinnedSectionOrderDialog) {
        PinnedSectionsOrderDrawer(
                homePinnedSectionOrder = homePinnedSectionOrder,
                pinnedAppShortcutsInAppGrid = pinnedAppShortcutsInAppGrid,
                onOrderChange = onHomePinnedSectionOrderChange,
                onDismiss = { showPinnedSectionOrderDialog = false },
        )
    }

    if (showIconPackDialog) {
        IconPackPickerDialog(
                availableIconPacks = availableIconPacks,
                selectedPackage = selectedIconPackPackage,
                maskUnsupportedIcons = maskUnsupportedIconPackIcons,
                onSelect = { packageName: String? -> onSelectIconPack(packageName) },
                onMaskUnsupportedIconsChange = onSetMaskUnsupportedIconPackIcons,
                onDownloadIconPacks = onSearchIconPacks,
                onResetAllIcons = onResetAllIcons,
                onDismiss = { showIconPackDialog = false },
        )
    }
}

private const val CARD_FONT = "font"
private const val CARD_THEME = "theme"
private const val CARD_BACKGROUND = "background"
private const val CARD_SEARCH_BAR = "search_bar"
private const val CARD_RESULT_CARDS = "result_cards"
private const val CARD_LAYOUT = "layout"
private const val CARD_PINNED = "pinned_items"
private const val CARD_APP_ICONS = "app_icons"

@Composable
internal fun PinnedSectionsOrderDrawer(
    homePinnedSectionOrder: List<SearchSection>,
    pinnedAppShortcutsInAppGrid: Boolean,
    onOrderChange: (List<SearchSection>) -> Unit,
    onDismiss: () -> Unit,
) {
    val visibleOrder =
        remember(homePinnedSectionOrder, pinnedAppShortcutsInAppGrid) {
            homePinnedSectionOrder.filter { section ->
                    section != SearchSection.NOTED &&
                    !(pinnedAppShortcutsInAppGrid && section == SearchSection.APP_SHORTCUTS)
            }
        }
    PriorityReorderDialog(
        items = visibleOrder,
        onItemsChange = { order ->
            onOrderChange(withHiddenPinnedSectionsRestored(order, homePinnedSectionOrder))
        },
        onDismiss = onDismiss,
        titleRes = R.string.settings_pinned_sections_order_title,
        infoRes = R.string.settings_pinned_sections_order_dialog_info,
    )
}

/** Keeps sections hidden from the reorder dialog at their saved positions. */
internal fun withHiddenPinnedSectionsRestored(
        visibleOrder: List<SearchSection>,
        fullOrder: List<SearchSection>,
): List<SearchSection> {
    val result = visibleOrder.toMutableList()
    fullOrder.forEachIndexed { index, section ->
        if (section !in visibleOrder) result.add(index.coerceAtMost(result.size), section)
    }
    return result
}
