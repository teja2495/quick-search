package com.tk.quicksearch.search.other

import com.tk.quicksearch.shared.ui.theme.AppColors
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.search.core.ScreenTimeAppUsage
import com.tk.quicksearch.search.core.ScreenTimeState
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuDivider
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.permissions.PermissionHelper
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

@Composable
fun OtherSearchResults(
    query: String,
    pinnedItemOrder: List<String>,
    state: ScreenTimeState,
    showWallpaperBackground: Boolean,
    iconPackPackage: String?,
    onAction: OtherSearchItemActionHandler,
) {
    OtherSearchItemRegistry.definitions.forEach { definition ->
        when (definition.id) {
            OtherSearchItemId.SCREEN_TIME ->
                if (
                    OtherSearchItemRegistry.shouldRenderScreenTime(
                        query = query,
                        pinnedItemOrder = pinnedItemOrder,
                        state = state,
                    )
                ) {
                    ScreenTimeResultCard(
                        state = state,
                        isPinned = OtherSearchItemRegistry.isPinned(definition.id, pinnedItemOrder),
                        showWallpaperBackground = showWallpaperBackground,
                        iconPackPackage = iconPackPackage,
                        onTogglePin = { onAction(definition.id, OtherSearchItemAction.TOGGLE_PIN) },
                        onHide = { onAction(definition.id, OtherSearchItemAction.HIDE) },
                    )
                }
        }
    }
}

@Composable
internal fun ScreenTimeResultCard(
    state: ScreenTimeState,
    isPinned: Boolean,
    showWallpaperBackground: Boolean,
    iconPackPackage: String?,
    onTogglePin: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPinMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val needsPermission = state == ScreenTimeState.PermissionRequired

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = if (needsPermission) stringResource(R.string.settings_shortcut_usage_access) else null,
                    onClick = { if (needsPermission) PermissionHelper.launchUsageAccessRequest(context) },
                    onLongClickLabel = stringResource(R.string.desc_show_options),
                    onLongClick = { showPinMenu = true },
                ),
    ) {
        SearchResultCard(
            modifier = Modifier.fillMaxWidth(),
            showWallpaperBackground = showWallpaperBackground,
        ) {
            if (needsPermission) {
                ScreenTimePermissionContent()
            } else {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = DesignTokens.SpacingLarge,
                                vertical = DesignTokens.SpacingMedium,
                            ),
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
                    ) {
                        Text(
                            text =
                                rememberQueryHighlightedText(
                                    stringResource(R.string.other_screen_time_today_title),
                                ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.ContentHighAlpha),
                            maxLines = 2,
                        )
                        when (state) {
                            is ScreenTimeState.Available ->
                                Text(
                                    text = formatScreenTime(state.durationMillis),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            ScreenTimeState.Hidden,
                            ScreenTimeState.Loading,
                            ScreenTimeState.PermissionRequired,
                            -> Unit
                        }
                    }

                    if (state is ScreenTimeState.Available && state.topApps.isNotEmpty()) {
                        VerticalDivider(
                            modifier = Modifier.height(100.dp),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.TintLightAlpha),
                        )
                        Column(
                            modifier = Modifier.weight(1.15f),
                            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                        ) {
                            state.topApps.forEach { app ->
                                ScreenTimeAppUsageRow(
                                    app = app,
                                    iconPackPackage = iconPackPackage,
                                )
                            }
                        }
                    }
                }
            }
        }

        AppDropdownMenu(
            expanded = showPinMenu,
            onDismissRequest = { showPinMenu = false },
        ) {
            AppDropdownMenuItem(
                text = stringResource(if (isPinned) R.string.action_unpin_app else R.string.action_pin_app),
                leadingIcon = {
                    Icon(
                        painter =
                            painterResource(
                                if (isPinned) R.drawable.ic_unpin else R.drawable.ic_pin,
                            ),
                        contentDescription = null,
                    )
                },
                onClick = {
                    showPinMenu = false
                    onTogglePin()
                },
            )
            AppDropdownMenuDivider()
            AppDropdownMenuItem(
                text = stringResource(R.string.action_exclude_generic),
                icon = MaterialSymbols.VisibilityOff,
                onClick = {
                    showPinMenu = false
                    onHide()
                },
            )
        }
    }
}

/** Card body while Usage Access is missing: the whole card opens its settings page. */
@Composable
private fun ScreenTimePermissionContent() {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = DesignTokens.SpacingLarge,
                    vertical = DesignTokens.SpacingMedium,
                ),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(DesignTokens.MinTouchTarget)
                    .clip(AppShapes.full)
                    .background(AppColors.AccentTintTonal),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MaterialSymbols.Lock,
                contentDescription = null,
                tint = AppColors.Accent,
                modifier = Modifier.size(DesignTokens.IconSize),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = rememberQueryHighlightedText(stringResource(R.string.other_screen_time_today_title)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.ContentHighAlpha),
                maxLines = 2,
            )
            Text(
                text = stringResource(R.string.other_screen_time_permission_needed),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.other_screen_time_permission_action),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = MaterialSymbols.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(DesignTokens.IconSize),
        )
    }
}

@Composable
private fun ScreenTimeAppUsageRow(
    app: ScreenTimeAppUsage,
    iconPackPackage: String?,
) {
    val icon =
        rememberAppIcon(
            packageName = app.packageName,
            iconPackPackage = iconPackPackage,
        ).bitmap

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(28.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            } else {
                Icon(
                    imageVector = MaterialSymbols.Apps,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = app.appName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatScreenTime(app.durationMillis, minimumOneMinute = true),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = AppColors.ContentSecondaryAlpha),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun formatScreenTime(
    durationMillis: Long,
    minimumOneMinute: Boolean = false,
): String {
    val rawMinutes = (durationMillis / 60_000L).toInt().coerceAtLeast(0)
    val totalMinutes =
        if (minimumOneMinute && durationMillis > 0L) {
            rawMinutes.coerceAtLeast(1)
        } else {
            rawMinutes
        }
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 ->
            stringResource(R.string.other_screen_time_hours_minutes, hours, minutes)
        hours > 0 -> pluralStringResource(R.plurals.app_menu_usage_hours, hours, hours)
        else -> pluralStringResource(R.plurals.app_menu_usage_minutes, minutes, minutes)
    }
}
