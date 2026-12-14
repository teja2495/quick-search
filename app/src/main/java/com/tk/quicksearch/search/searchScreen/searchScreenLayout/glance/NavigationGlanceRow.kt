package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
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
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** The tonal tile holding the next turn's arrow. */
internal val NavigationManeuverTileSize = 48.dp
private val NavigationManeuverIconSize = 28.dp

/**
 * Turn-by-turn navigation: the next turn's arrow beside the distance to it as the headline, the
 * instruction with its "toward …" part on a quieter line, and the arrival time with the time left
 * in a block on the right. Without a distance the turn shows as a tonal tile before the text;
 * without a turn, as when going straight, the row has no icon. An arrival line that has no
 * clock time stays under the instruction.
 */
@Composable
internal fun NavigationProgressRow(
    notification: ProgressNotification,
    appLabel: String,
) {
    val context = LocalContext.current
    val headline = notification.shortCriticalText
    val instruction = remember(notification.title) { notification.title?.let(::parseNavigationInstruction) }
    val maneuver = instruction?.icon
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
            maneuver?.takeIf { headline == null }?.let {
                { NavigationManeuverTile(it) }
            },
        iconSize = NavigationManeuverTileSize,
        headline = headline,
        headlineLeading = maneuver?.let { { NavigationHeadlineIcon(it) } },
        title = instruction?.action ?: appLabel,
        subtitle = subtitle,
        onClick = openNavigation,
        endContent = eta?.let { { NavigationEtaBlock(it, onClick = openNavigation) } },
    )
}

/** The turn arrow beside the distance. */
@Composable
private fun NavigationHeadlineIcon(maneuver: ImageVector) {
    Icon(
        imageVector = maneuver,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(DesignTokens.IconSize),
    )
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
                            AppMessages.show(context, R.string.home_copied)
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
private fun NavigationManeuverTile(maneuver: ImageVector) {
    Box(
        modifier =
            Modifier
                .size(NavigationManeuverTileSize)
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
}
