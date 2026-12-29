package com.tk.quicksearch.search.searchScreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tk.quicksearch.search.core.SearchEnginesVisibility
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.searchEngines.engineStrip.SearchEngineIconsSection
import com.tk.quicksearch.searchEngines.engineStrip.rememberInsetCardStyle

@Composable
internal fun AnimatedSearchEngineStrip(
    state: SearchUiState,
    bottomBarSwipeModifier: Modifier,
    enabledTargets: List<SearchTarget>,
    onSearchTargetClick: (String, SearchTarget) -> Unit,
    onSearchEngineLongPress: () -> Unit,
    searchEngineScrollState: androidx.compose.foundation.lazy.LazyListState,
    onClearDetectedShortcut: () -> Unit,
    predictedTargetForIndicator: PredictedSubmitTarget?,
    activeToolCardConfig: ToolCardConfig?,
    showOnlyToolActionInCompactSection: Boolean,
    toolActionFloats: Boolean,
    geometry: SearchBarGeometry,
    searchEnginesModifier: Modifier,
) {
    val insetCardStyle = rememberInsetCardStyle(state.searchBarStyle, state.showWallpaperBackground)
    val engineStrip: @Composable (Modifier, SearchTarget?, Boolean) -> Unit = { modifier, shortcutTarget, showOnlyToolAction ->
        SearchEngineIconsSection(
            modifier = modifier,
            query = state.query,
            enabledEngines = enabledTargets,
            onSearchEngineClick = onSearchTargetClick,
            onSearchEngineLongPress = onSearchEngineLongPress,
            externalScrollState = searchEngineScrollState,
            detectedShortcutTarget = shortcutTarget,
            onClearDetectedShortcut = onClearDetectedShortcut,
            showWallpaperBackground = state.showWallpaperBackground,
            compactRowCount = state.searchEngineCompactRowCount,
            predictedTarget = predictedTargetForIndicator,
            appIconShape = state.appIconShape,
            iconPackPackage = state.selectedIconPackPackage,
            toolActionLabel = activeToolCardConfig?.label,
            toolActionIcon = activeToolCardConfig?.icon,
            toolActionAppIconPackage = activeToolCardConfig?.appIconPackage,
            onToolActionClick = activeToolCardConfig?.onClick,
            showOnlyToolAction = showOnlyToolAction,
            toolActionFloats = toolActionFloats,
            useInsetContainer = geometry.useInsetEngineStrip,
            insetOverlap = geometry.insetEngineStripOverlap,
            insetFullBleedFraction = geometry.insetEngineStripFullBleedFraction,
            insetCardStyle = insetCardStyle,
        )
    }
    AnimatedContent(
        targetState = state.searchEnginesState,
        modifier = Modifier.fillMaxWidth().then(bottomBarSwipeModifier),
        contentKey = { it::class },
        transitionSpec = { (EnterTransition.None togetherWith ExitTransition.None).using(null) },
        label = "oneHandedCompactSearchEnginesReflow",
    ) { animatedEnginesState ->
        SearchEnginesVisibility(
            enginesState = animatedEnginesState,
            compactContent = {
                engineStrip(Modifier, state.detectedShortcutTarget, showOnlyToolActionInCompactSection)
            },
            // The detected engine's card replaces the row, so the row and tool arguments don't apply.
            shortcutContent = { target -> engineStrip(Modifier, target, false) },
            hiddenContent = {
                if (activeToolCardConfig != null) {
                    engineStrip(searchEnginesModifier, state.detectedShortcutTarget, true)
                } else {
                    // Add padding when search engines are hidden to prevent keyboard from
                    // covering content
                    Spacer(modifier = searchEnginesModifier)
                }
            },
        )
    }
}
