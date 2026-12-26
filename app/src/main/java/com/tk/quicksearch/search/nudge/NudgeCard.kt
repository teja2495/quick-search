package com.tk.quicksearch.search.nudge

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.search.appSettings.LocalOpenAppSettingDestination
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AtAGlanceCardShell
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.GlanceActionChip
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.GlanceStatusRow
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.glanceNeutralPillColors
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.shared.ui.theme.DesignTokens

private const val QUICK_SEARCH_PACKAGE_NAME = "com.tk.quicksearch"

/** The one card design every [Nudge] uses: an At a Glance row, so the two always match. */
@Composable
internal fun NudgeCard(
    nudge: Nudge,
    showWallpaperBackground: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    onShown: () -> Unit,
) {
    // Home can stay open for days, so each return to it counts as showing the card again.
    val resumeKey = rememberResumeRefreshKey()
    LaunchedEffect(nudge, resumeKey) { onShown() }
    // A nudge isn't an At a Glance item, so its long press doesn't offer those settings.
    CompositionLocalProvider(LocalOpenAppSettingDestination provides null) {
        AtAGlanceCardShell(showWallpaperBackground = showWallpaperBackground, segmented = true) {
            ResultSegment(index = 0, count = 1, roomyCompactInset = true) {
                GlanceStatusRow(
                    icon = { NudgeIcon() },
                    title = stringResource(nudge.titleRes),
                    subtitle = nudge.descriptionRes?.let { stringResource(it) },
                    // Updates start only from their button.
                    onClick = if (nudge.isInvitation) onClick else null,
                    onDismiss = onDismiss,
                    dismissAtTop = true,
                    footer = {
                        Box(
                            modifier =
                                Modifier.fillMaxWidth().padding(
                                    top = DesignTokens.SpacingSmall,
                                    // The footer starts after the icon; matching that here centers the button on the card.
                                    end = DesignTokens.IconSize + DesignTokens.SpacingMedium,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlanceActionChip(
                                label = stringResource(nudge.actionRes),
                                onClick = onClick,
                                colors = glanceNeutralPillColors(),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun NudgeIcon() {
    rememberAppIcon(packageName = QUICK_SEARCH_PACKAGE_NAME, iconPackPackage = null).bitmap?.let {
        Image(bitmap = it, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}
