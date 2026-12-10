package com.tk.quicksearch.settings.settingsDetailScreen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.settings.shared.SettingsCardItem
import com.tk.quicksearch.settings.shared.SettingsSegmentNavigationRow
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.PreserveHostKeyboardStateEffect
import com.tk.quicksearch.shared.ui.components.ReportOpenPopupEffect
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** One row that reloads every search data source; progress shows in [RefreshDataDialog]. */
@Composable
internal fun RefreshDataRow(
    onRefreshAllData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        SettingsSegmentNavigationRow(
            item =
                SettingsCardItem(
                    title = stringResource(R.string.settings_refresh_data_title),
                    description = stringResource(R.string.settings_refresh_data_desc),
                    icon = MaterialSymbols.Refresh,
                    actionOnPress = onRefreshAllData,
                ),
            index = 0,
            count = 1,
        )
    }
}

/**
 * Shows [RefreshDataDialog] while Refresh Data runs, whether it started from Settings or from a
 * search result. Reads the ViewModel's state, so after the app comes back from the background the
 * dialog shows live progress, or is gone if the refresh finished meanwhile.
 */
@Composable
fun RefreshDataDialogHost(viewModel: SearchViewModel) {
    val progress by viewModel.dataRefreshProgress.collectAsStateWithLifecycle()
    if (progress != null) RefreshDataDialog()
}

/**
 * Full-screen blocking overlay for Refresh Data: a dim scrim over the whole window with a loading
 * animation and "Refreshing Data" in the center. A full-window dialog, so it sits above every
 * screen, sheet and popup and swallows touches and back until the refresh, which the ViewModel
 * owns, finishes or is cancelled.
 */
@Composable
private fun RefreshDataDialog() {
    PreserveHostKeyboardStateEffect()
    ReportOpenPopupEffect()
    Dialog(
        onDismissRequest = {},
        properties =
            DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        // The scrim below does the dimming, so it can fade in with the content.
        SideEffect { window?.setDimAmount(0f) }

        val enter = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            enter.animateTo(
                targetValue = 1f,
                animationSpec = tween(AppMotion.DurationMedium, easing = AppMotion.EmphasizedDecelerateEasing),
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = enter.value }
                    .background(AppColors.BlockingScrim)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier =
                    Modifier
                        .padding(horizontal = DesignTokens.SpacingXXLarge)
                        .graphicsLayer {
                            val scale = ContentEnterStartScale + (1f - ContentEnterStartScale) * enter.value
                            scaleX = scale
                            scaleY = scale
                        },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(IndicatorContainerSize)
                            .background(MaterialTheme.colorScheme.primaryContainer, AppShapes.full),
                    contentAlignment = Alignment.Center,
                ) {
                    AppLoadingIndicator(
                        modifier = Modifier.size(IndicatorSize),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_refresh_data_progress_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.OnBlockingScrim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = DesignTokens.SpacingXXLarge),
                )
            }
        }
    }
}

private val IndicatorContainerSize = 96.dp
private val IndicatorSize = 72.dp
private const val ContentEnterStartScale = 0.9f
