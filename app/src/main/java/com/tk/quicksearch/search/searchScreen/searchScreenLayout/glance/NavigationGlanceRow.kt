package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.glance.NavigationEta
import com.tk.quicksearch.search.glance.ProgressNotification
import com.tk.quicksearch.search.glance.asEtaText
import com.tk.quicksearch.search.glance.parseNavigationEta
import com.tk.quicksearch.search.glance.parseNavigationInstruction
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** The tonal tile holding the next turn's arrow, with the navigation app's icon as a corner badge. */
internal val NavigationManeuverTileSize = 48.dp
private val NavigationManeuverIconSize = 28.dp
private val NavigationAppBadgeSize = 18.dp

/**
 * Turn-by-turn navigation: the next turn's arrow beside the distance to it as the headline, the
 * instruction with its "toward …" part on a quieter line, and the arrival time with the time left
 * in a block on the right. Without a distance the turn shows as a tonal tile (or the app icon)
 * before the text, and an arrival line that has no clock time stays under the instruction.
 */
@Composable
internal fun NavigationProgressRow(
    notification: ProgressNotification,
    appLabel: String,
) {
    val context = LocalContext.current
    val instruction = remember(notification.title) { notification.title?.let(::parseNavigationInstruction) }
    val maneuver = instruction?.icon
    val headline = notification.shortCriticalText
    val arrivalText = notification.subText ?: notification.text
    val eta = arrivalText?.let(::parseNavigationEta)
    val subtitle =
        listOfNotNull(instruction?.toward, arrivalText?.takeIf { eta == null }?.asEtaText())
            .joinToString(" · ")
            .ifEmpty { null }
            ?: appLabel.takeIf { notification.title != null }
    val openNavigation = {
        openNotificationTarget(context, notification.packageName, notification.contentIntent)
    }
    GlanceStatusRow(
        icon =
            if (headline != null) {
                null
            } else {
                {
                    if (maneuver != null) {
                        NavigationManeuverTile(maneuver, notification.packageName)
                    } else {
                        NotificationAppIcon(notification.packageName)
                    }
                }
            },
        iconSize = if (maneuver != null) NavigationManeuverTileSize else DesignTokens.IconSize,
        headline = headline,
        headlineLeading = { NavigationHeadlineIcon(maneuver, notification.packageName) },
        title = instruction?.action ?: appLabel,
        subtitle = subtitle,
        onClick = openNavigation,
        endContent = eta?.let { { NavigationEtaBlock(it, onClick = openNavigation) } },
    )
}

/** The turn arrow beside the distance, or the navigation app's icon when no turn parsed. */
@Composable
private fun NavigationHeadlineIcon(
    maneuver: ImageVector?,
    packageName: String,
) {
    Box(modifier = Modifier.size(DesignTokens.IconSize), contentAlignment = Alignment.Center) {
        if (maneuver != null) {
            Icon(
                imageVector = maneuver,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            NotificationAppIcon(packageName)
        }
    }
}

/**
 * "ETA" over the arrival time and the time left, set off from the instruction by a divider. A tap
 * opens the navigation like the rest of the row; a long press copies the arrival time.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavigationEtaBlock(
    eta: NavigationEta,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val copyLabel = stringResource(R.string.calculator_copy_result)
    Row(
        modifier =
            Modifier
                .height(IntrinsicSize.Min)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onClick,
                    onLongClickLabel = copyLabel,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (copySensitiveText(context, copyLabel, eta.arrival, sensitive = false) &&
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                        ) {
                            // Android 13+ confirms copies itself.
                            Toast.makeText(context, R.string.home_copied, Toast.LENGTH_SHORT).show()
                        }
                    },
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VerticalDivider(
            modifier = Modifier.fillMaxHeight(),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Column(
            modifier = Modifier.padding(start = DesignTokens.SpacingLarge),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = stringResource(R.string.glance_navigation_eta),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = eta.arrival,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = eta.timeLeft,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NavigationManeuverTile(
    maneuver: ImageVector,
    packageName: String,
) {
    Box(modifier = Modifier.size(NavigationManeuverTileSize)) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(AppShapes.large)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = maneuver,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(NavigationManeuverIconSize),
            )
        }
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(NavigationAppBadgeSize),
        ) {
            NotificationAppIcon(packageName)
        }
    }
}
