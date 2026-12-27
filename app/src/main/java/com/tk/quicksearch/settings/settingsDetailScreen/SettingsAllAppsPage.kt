package com.tk.quicksearch.settings.settingsDetailScreen

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tk.quicksearch.app.navigation.SettingsPageBackHandler
import com.tk.quicksearch.app.navigation.settingsSwipeBack
import com.tk.quicksearch.search.apps.AllAppsPage
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.shared.ui.components.predictiveBackPreview
import com.tk.quicksearch.shared.ui.components.rememberPredictiveBackPreviewState

/** [AllAppsPage] as a Settings page, so managing apps doesn't leave Settings. */
@Composable
internal fun SettingsAllAppsPage(
    viewModel: SearchViewModel,
    uiState: SearchUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backPreview = rememberPredictiveBackPreviewState()
    SettingsPageBackHandler(backPreview, onBack = onBack)
    AllAppsPage(
        viewModel = viewModel,
        uiState = uiState,
        modifier = modifier.predictiveBackPreview(backPreview).settingsSwipeBack(onBack = onBack),
        onBackClick = onBack,
    )
}
