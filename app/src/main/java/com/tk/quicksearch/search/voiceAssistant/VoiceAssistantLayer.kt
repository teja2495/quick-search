package com.tk.quicksearch.search.voiceAssistant

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.search.core.ResultCardStyle
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.other.OtherSearchItemActionHandler
import com.tk.quicksearch.search.searchScreen.LocalOverlayDividerColor
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.SectionParams
import com.tk.quicksearch.search.searchScreen.rememberSearchSurfaceColors
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.search.searchScreen.shared.LocalResultCardStyle
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.LocalAmoledPopupsActive
import com.tk.quicksearch.shared.ui.theme.LocalAmoledThemeActive
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.ui.theme.LocalHomeTextColorOverride
import com.tk.quicksearch.shared.ui.theme.LocalImageBackgroundIsDark
import com.tk.quicksearch.shared.util.setSystemBarsDark
import com.tk.quicksearch.tools.quickAnswer.LocalAnswerAurora
import com.tk.quicksearch.tools.quickAnswer.rememberAnswerAuroraState
import kotlinx.coroutines.delay

/** Wait for a new query to reach every search before deciding that it found nothing. */
private const val NoMatchConfirmMillis = 350L

/** How much of the aurora tints the backdrop behind the blob. */
private const val BackdropTint = 0.12f

/** How far the voice assistant has covered the search surface. Read while drawing. */
@Stable
internal class VoiceAssistantCover {
    val progress = Animatable(0f)

    /** True from opening until the exit animation has finished. */
    var isShown by mutableStateOf(false)
        internal set
}

@Composable
internal fun rememberVoiceAssistantCover(controller: VoiceAssistantController?): VoiceAssistantCover {
    val cover = remember { VoiceAssistantCover() }
    val isOpen = controller?.isOpen == true
    LaunchedEffect(cover, isOpen) {
        when {
            isOpen -> {
                cover.isShown = true
                cover.progress.animateTo(
                    1f,
                    tween(AppMotion.DurationLarge, easing = AppMotion.EmphasizedDecelerateEasing),
                )
            }
            controller?.closesInstantly == true -> cover.progress.snapTo(0f)
            cover.isShown ->
                cover.progress.animateTo(0f, tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedEasing))
        }
        if (!isOpen) cover.isShown = false
    }
    return cover
}

/** Skips drawing the search surface while the voice assistant fully covers it, and hides it from TalkBack. */
internal fun Modifier.coveredByVoiceAssistant(cover: VoiceAssistantCover, isOpen: Boolean): Modifier =
    drawWithContent { if (cover.progress.value < 1f) drawContent() }
        .then(if (isOpen) Modifier.clearAndSetSemantics {} else Modifier)

/**
 * The last value seen before [isHeld]. The search surface keeps it while the voice assistant is open, so it
 * doesn't lay out results nobody can see, or open one of them by itself.
 */
@Composable
internal fun <T : Any> rememberHeldWhile(isHeld: Boolean, value: T): T {
    val holder = remember { HeldValue(value) }
    if (!isHeld) holder.value = value
    return holder.value
}

private class HeldValue<T : Any>(var value: T)

/** What the voice screen does with a Quick Answer card. */
internal class VoiceAnswerActions(
    val onSearchOnGoogle: (String) -> Unit,
    val onSearchWithAiProvider: (String) -> Unit,
    val onOpenConfigure: () -> Unit,
    val onPhoneNumberClick: (String) -> Unit,
    val onEmailClick: (String) -> Unit,
)

/**
 * The voice assistant, drawn over the search surface. It stays in the same tree instead of a new page, so the
 * search underneath is ready the moment Show more results uncovers it.
 */
@Composable
internal fun VoiceAssistantLayer(
    controller: VoiceAssistantController,
    cover: VoiceAssistantCover,
    state: SearchUiState,
    renderingState: SectionRenderingState,
    sections: SectionParams,
    answerActions: VoiceAnswerActions,
    onScreenTimeAction: OtherSearchItemActionHandler,
) {
    if (!controller.isOpen && !cover.isShown) return
    val isListening by VoiceRecognitionSession.isListening.collectAsStateWithLifecycle()
    val surfaceColors = rememberSearchSurfaceColors(state)
    BackHandler(enabled = controller.isOpen) { controller.close() }
    VoiceAssistantSystemBars()

    // The backdrop is the app's own opaque surface, so nothing here adapts to the wallpaper.
    CompositionLocalProvider(
        LocalImageBackgroundIsDark provides null,
        LocalHomeTextColorOverride provides null,
        LocalCompactLayoutEnabled provides false,
        LocalOverlayResultCardColor provides null,
        LocalOverlayDividerColor provides null,
        LocalResultCardStyle provides ResultCardStyle(cornerRadiusDp = state.resultCardStyle.cornerRadiusDp),
        LocalAmoledThemeActive provides surfaceColors.amoledSurfacesActive,
        LocalAmoledPopupsActive provides surfaceColors.amoledPopupsActive,
        LocalAnswerAurora provides rememberAnswerAuroraState(state.QuickAnswerState),
    ) {
        val live = rememberVoiceAssistantMatches(state, renderingState, sections)
        val needsAnswer =
            controller.isOpen &&
                needsVoiceAssistantAnswer(
                    transcript = controller.transcript,
                    query = state.query,
                    isListening = isListening,
                    isSettled = live.isSettled,
                    hasMatches = live.items.isNotEmpty(),
                    answerStatus = state.QuickAnswerState.status,
                )
        LaunchedEffect(needsAnswer, controller.transcript) {
            if (!needsAnswer) return@LaunchedEffect
            delay(NoMatchConfirmMillis)
            controller.requestAnswer(
                controller.transcript,
                voiceAssistantAnswerSource(state.quickAnswerSource, state.hasApiKey),
            )
        }
        // Closing clears the query. Hold the last results, so they fade out instead of vanishing.
        val results = rememberHeldWhile(!controller.isOpen, voiceResults(live, state.QuickAnswerState))
        VoiceAssistantScreen(
            transcript = controller.transcript,
            isListening = isListening && controller.isOpen,
            isThinking = controller.isOpen && results.isThinking(needsAnswer),
            results = results,
            state = state,
            answerActions = answerActions,
            onScreenTimeAction = onScreenTimeAction,
            onBlobClick = controller::toggleListening,
            onShowMoreResults = controller::showMoreResults,
            onClose = { controller.close() },
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = cover.progress.value }
                    .voiceAssistantBackdrop(isBlack = surfaceColors.amoledSurfacesActive)
                    // Keeps swipes from reaching Home's page and gesture handling underneath.
                    .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } },
            contentProgress = { cover.progress.value },
        )
    }
}

@Composable
private fun Modifier.voiceAssistantBackdrop(isBlack: Boolean): Modifier {
    val base = if (isBlack) Color.Black else MaterialTheme.colorScheme.surface
    val aurora = if (LocalAppIsDarkTheme.current) AppColors.AiAuroraOnDark else AppColors.AiAuroraOnLight
    val tint = aurora[1]
    return drawWithCache {
        val glow =
            Brush.radialGradient(
                0f to tint.copy(alpha = BackdropTint),
                1f to tint.copy(alpha = 0f),
                center = Offset(size.width / 2f, size.height * 0.88f),
                radius = maxOf(size.width, size.height * 0.5f),
            )
        onDrawBehind {
            drawRect(base)
            drawRect(glow)
        }
    }
}

/** Matches the status and navigation bar icons to the voice backdrop, then puts them back. */
@Composable
private fun VoiceAssistantSystemBars() {
    val activity = LocalContext.current as? Activity ?: return
    val isDark = LocalAppIsDarkTheme.current
    DisposableEffect(activity, isDark) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val hadLightStatusBar = bars.isAppearanceLightStatusBars
        val hadLightNavigationBar = bars.isAppearanceLightNavigationBars
        activity.setSystemBarsDark(isDark)
        onDispose {
            bars.isAppearanceLightStatusBars = hadLightStatusBar
            bars.isAppearanceLightNavigationBars = hadLightNavigationBar
        }
    }
}
