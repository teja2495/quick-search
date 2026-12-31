package com.tk.quicksearch.search.voiceAssistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SectionRenderParams
import com.tk.quicksearch.search.other.OtherSearchItemAction
import com.tk.quicksearch.search.other.OtherSearchItemActionHandler
import com.tk.quicksearch.search.other.OtherSearchItemRegistry
import com.tk.quicksearch.search.other.ScreenTimeResultCard
import com.tk.quicksearch.search.searchScreen.TopMatchItem
import com.tk.quicksearch.search.searchScreen.TopMatchRow
import com.tk.quicksearch.search.searchScreen.segmentStyle
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.search.searchScreen.stableKey
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.AppTonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerResult
import kotlinx.coroutines.delay

private val BlobMaxSize = 220.dp
private val BlobMinSize = 128.dp
private const val BlobHeightFraction = 0.27f

/** The tappable part of the blob's square, which also holds its halo. */
private const val BlobTouchFraction = 0.62f
private val ContentMaxWidth = 600.dp

/** Below this height the results sit beside the blob instead of above it. */
private val SideBySideMaxHeight = 480.dp
private const val SpokenQueryMaxLines = 4

/** Quieter than other secondary text, while keeping 4.5:1 contrast on the surface. */
private const val HintAlpha = 0.8f
private const val RowStaggerMillis = 45L
private val RowRise = 28.dp
private val BlobRise = 72.dp

/** What the voice assistant shows between the spoken text and the blob. */
internal sealed interface VoiceResults {
    data object None : VoiceResults

    class Matches(val items: List<TopMatchItem>, val params: SectionRenderParams) : VoiceResults

    class Answer(val answer: QuickAnswerState) : VoiceResults
}

internal fun voiceResults(matches: VoiceAssistantMatches, answer: QuickAnswerState): VoiceResults =
    when {
        matches.items.isNotEmpty() -> VoiceResults.Matches(matches.items, matches.params)
        answer.status != QuickAnswerStatus.Idle -> VoiceResults.Answer(answer)
        else -> VoiceResults.None
    }

internal fun VoiceResults.isThinking(needsAnswer: Boolean): Boolean =
    needsAnswer || (this is VoiceResults.Answer && answer.status == QuickAnswerStatus.Loading)

@Composable
internal fun VoiceAssistantScreen(
    transcript: String,
    isListening: Boolean,
    isThinking: Boolean,
    results: VoiceResults,
    state: SearchUiState,
    answerActions: VoiceAnswerActions,
    onScreenTimeAction: OtherSearchItemActionHandler,
    onBlobClick: () -> Unit,
    onShowMoreResults: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    contentProgress: () -> Float,
) {
    val resultsArea: @Composable (Modifier) -> Unit = { areaModifier ->
        Column(areaModifier, horizontalAlignment = Alignment.CenterHorizontally) {
            SpokenQuery(transcript, Modifier.fillMaxWidth())
            VoiceResultsArea(
                results = results,
                state = state,
                answerActions = answerActions,
                onScreenTimeAction = onScreenTimeAction,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = DesignTokens.SpacingLarge),
            )
            AnimatedVisibility(
                visible = transcript.isNotBlank() && results is VoiceResults.Matches,
                enter = fadeIn(tween(AppMotion.DurationStandard)) + slideInVertically(AppMotion.settle()) { it / 2 },
                exit = fadeOut(tween(AppMotion.DurationExit)),
            ) {
                AppTonalButton(
                    onClick = onShowMoreResults,
                    modifier = Modifier.padding(top = DesignTokens.SpacingSmall),
                ) {
                    Text(stringResource(R.string.voice_assistant_show_more_results))
                }
            }
        }
    }
    val assistant: @Composable (Modifier, Dp) -> Unit = { assistantModifier, blobSize ->
        AssistantBlob(
            isListening = isListening,
            isThinking = isThinking,
            blobSize = blobSize,
            onBlobClick = onBlobClick,
            onClose = onClose,
            contentProgress = contentProgress,
            modifier = assistantModifier,
        )
    }

    BoxWithConstraints(
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        val blobSize = (maxHeight * BlobHeightFraction).coerceIn(BlobMinSize, BlobMaxSize)
        if (maxHeight < SideBySideMaxHeight && maxWidth > maxHeight) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = DesignTokens.SpacingLarge),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                assistant(Modifier.weight(1f), BlobMinSize)
                resultsArea(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(top = DesignTokens.SpacingLarge, bottom = DesignTokens.SpacingMedium),
                )
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = ContentMaxWidth)
                        .fillMaxSize()
                        .padding(horizontal = DesignTokens.SpacingLarge),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                resultsArea(Modifier.weight(1f).fillMaxWidth().padding(top = DesignTokens.SpacingLarge))
                assistant(
                    Modifier.padding(top = DesignTokens.SpacingLarge, bottom = DesignTokens.SpacingMedium),
                    blobSize,
                )
            }
        }
    }
}

// Assistant -------------------------------------------------------------------------------

@Composable
private fun AssistantBlob(
    isListening: Boolean,
    isThinking: Boolean,
    blobSize: Dp,
    onBlobClick: () -> Unit,
    onClose: () -> Unit,
    contentProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val confirmHaptic = hapticConfirm(LocalView.current)
    val blobLabel =
        stringResource(if (isListening) R.string.desc_voice_search_stop else R.string.voice_assistant_tap_to_speak)
    val mode =
        when {
            isListening -> VoiceBlobMode.Listening
            isThinking -> VoiceBlobMode.Thinking
            else -> VoiceBlobMode.Resting
        }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier =
                Modifier
                    .size(blobSize)
                    .graphicsLayer {
                        val progress = contentProgress()
                        translationY = (1f - progress) * BlobRise.toPx()
                        scaleX = 0.6f + 0.4f * progress
                        scaleY = scaleX
                    },
            contentAlignment = Alignment.Center,
        ) {
            VoiceBlob(mode, Modifier.fillMaxSize())
            Box(
                modifier =
                    Modifier
                        .size(blobSize * BlobTouchFraction)
                        .clip(AppShapes.full)
                        .clickable(role = Role.Button) {
                            confirmHaptic()
                            onBlobClick()
                        }
                        .semantics { contentDescription = blobLabel },
                contentAlignment = Alignment.Center,
            ) {
                val micAlpha by animateFloatAsState(
                    targetValue = if (mode == VoiceBlobMode.Resting) 1f else 0f,
                    animationSpec = tween(AppMotion.DurationStandard),
                    label = "voiceBlobMic",
                )
                Icon(
                    imageVector = MaterialSymbols.Mic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier.size(DesignTokens.LargeIconSize).graphicsLayer {
                            alpha = micAlpha
                            scaleX = 0.7f + 0.3f * micAlpha
                            scaleY = scaleX
                        },
                )
            }
        }
        VoiceHint(mode)
        AppIconButton(
            onClick = onClose,
            tooltip = stringResource(R.string.common_close),
            style = AppIconButtonStyle.Tonal,
            anchorModifier = Modifier.padding(top = DesignTokens.SpacingLarge),
        ) {
            Icon(
                imageVector = MaterialSymbols.Close,
                contentDescription = stringResource(R.string.common_close),
            )
        }
    }
}

@Composable
private fun VoiceHint(mode: VoiceBlobMode) {
    AnimatedContent(
        targetState = mode,
        transitionSpec = {
            fadeIn(tween(AppMotion.DurationShort, delayMillis = AppMotion.DurationQuick)) togetherWith
                fadeOut(tween(AppMotion.DurationQuick))
        },
        contentAlignment = Alignment.Center,
        label = "voiceHint",
    ) { shown ->
        Text(
            text =
                when (shown) {
                    VoiceBlobMode.Listening -> stringResource(R.string.voice_search_listening)
                    VoiceBlobMode.Resting -> stringResource(R.string.voice_assistant_tap_to_speak)
                    // The answer card already says that it is loading; keep the line's height.
                    VoiceBlobMode.Thinking -> ""
                },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = HintAlpha),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The words as they are heard, set as the heading of what they find. New ones fade in, and a long
 * phrase scrolls to its end.
 */
@Composable
private fun SpokenQuery(transcript: String, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = transcript.isNotBlank(),
        modifier = modifier,
        enter = fadeIn(tween(AppMotion.DurationStandard)) + slideInVertically(AppMotion.settle(IntOffset(1, 1))) { it / 3 },
        exit = fadeOut(tween(AppMotion.DurationExit)),
    ) {
        SpokenWords(transcript)
    }
}

@Composable
private fun SpokenWords(transcript: String) {
    // Keeps the words while they fade out after the transcript is cleared.
    var shown by remember { mutableStateOf(transcript) }
    var settledLength by remember { mutableIntStateOf(transcript.length) }
    val newWords = remember { Animatable(1f) }
    LaunchedEffect(transcript) {
        if (transcript.isBlank()) return@LaunchedEffect
        settledLength = shown.commonPrefixWith(transcript).length
        shown = transcript
        newWords.snapTo(0f)
        newWords.animateTo(1f, tween(AppMotion.DurationShort))
    }
    val style = MaterialTheme.typography.headlineSmall
    val color = MaterialTheme.colorScheme.onSurface
    val maxTextHeight = with(LocalDensity.current) { style.lineHeight.toDp() * SpokenQueryMaxLines }
    val scrollState = rememberScrollState()
    LaunchedEffect(scrollState.maxValue) { scrollState.animateScrollTo(scrollState.maxValue) }
    Text(
        text =
            buildAnnotatedString {
                val split = settledLength.coerceAtMost(shown.length)
                append(shown.substring(0, split))
                withStyle(SpanStyle(color = color.copy(alpha = newWords.value))) { append(shown.substring(split)) }
            },
        style = style,
        color = color,
        modifier =
            Modifier
                .fillMaxWidth()
                .animateContentSize(AppMotion.settle(IntSize(1, 1)))
                // Lines up with the text inside the cards below.
                .padding(horizontal = DesignTokens.SpacingLarge)
                .heightIn(max = maxTextHeight)
                .verticalScroll(scrollState)
                .semantics { heading() },
    )
}

// Results ---------------------------------------------------------------------------------

@Composable
private fun VoiceResultsArea(
    results: VoiceResults,
    state: SearchUiState,
    answerActions: VoiceAnswerActions,
    onScreenTimeAction: OtherSearchItemActionHandler,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = results,
        modifier = modifier,
        contentKey = { it::class },
        contentAlignment = Alignment.TopCenter,
        transitionSpec = {
            // Match rows bring themselves in one by one, so only the answer card moves as a whole.
            val enter =
                if (targetState is VoiceResults.Answer) {
                    fadeIn(tween(AppMotion.DurationStandard)) +
                        slideInVertically(AppMotion.settle(IntOffset(1, 1))) { it / 10 }
                } else {
                    fadeIn(tween(AppMotion.DurationQuick))
                }
            enter togetherWith fadeOut(tween(AppMotion.DurationExit))
        },
        label = "voiceResults",
    ) { shown ->
        when (shown) {
            VoiceResults.None -> Box(Modifier.fillMaxSize())
            is VoiceResults.Matches -> VoiceMatchList(shown, state, onScreenTimeAction)
            is VoiceResults.Answer ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        QuickAnswerResult(
                            quickAnswerState = shown.answer,
                            quickAnswerLlmProviderId = state.quickAnswerLlmProviderId,
                            showWallpaperBackground = false,
                            onGeminiModelInfoClick = answerActions.onOpenConfigure,
                            onOpenQuickAnswerConfigure = answerActions.onOpenConfigure,
                            hasApiKey = state.hasApiKey,
                            onSearchOnGoogle = answerActions.onSearchOnGoogle,
                            onSearchWithAiProvider = answerActions.onSearchWithAiProvider,
                            onPhoneNumberClick = answerActions.onPhoneNumberClick,
                            onEmailClick = answerActions.onEmailClick,
                        )
                    }
                }
        }
    }
}

@Composable
private fun VoiceMatchList(
    matches: VoiceResults.Matches,
    state: SearchUiState,
    onScreenTimeAction: OtherSearchItemActionHandler,
) {
    // Rows already on screen don't rise again when they scroll back in.
    val arrivedKeys = remember { HashSet<String>() }
    val keys = matches.items.map { it.stableKey() }
    LaunchedEffect(keys) { arrivedKeys.retainAll(keys.toSet()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SegmentedListGap, Alignment.Top),
    ) {
        itemsIndexed(matches.items, key = { _, item -> item.stableKey() }) { index, item ->
            Box(
                Modifier
                    .animateItem(
                        fadeInSpec = null,
                        placementSpec = AppMotion.placement(IntOffset(1, 1)),
                        fadeOutSpec = tween(AppMotion.DurationExit),
                    ).riseFromBlob(
                        key = item.stableKey(),
                        order = index,
                        arrivedKeys = arrivedKeys,
                    ),
            ) {
                VoiceMatchRow(item, index, matches, state, onScreenTimeAction)
            }
        }
    }
}

@Composable
private fun Modifier.riseFromBlob(key: String, order: Int, arrivedKeys: MutableSet<String>): Modifier {
    val arrival = remember(key) { Animatable(if (key in arrivedKeys) 1f else 0f) }
    LaunchedEffect(arrival) {
        if (arrival.value == 1f) return@LaunchedEffect
        delay(order * RowStaggerMillis)
        arrivedKeys += key
        arrival.animateTo(1f, AppMotion.settle(0.001f))
    }
    return graphicsLayer {
        val progress = arrival.value
        alpha = progress
        translationY = (1f - progress) * RowRise.toPx()
        scaleX = 0.94f + 0.06f * progress
        scaleY = scaleX
        transformOrigin = TransformOrigin(0.5f, 1f)
    }
}

@Composable
private fun VoiceMatchRow(
    item: TopMatchItem,
    index: Int,
    matches: VoiceResults.Matches,
    state: SearchUiState,
    onScreenTimeAction: OtherSearchItemActionHandler,
) {
    if (item is TopMatchItem.Other) {
        ScreenTimeResultCard(
            state = state.screenTimeState,
            isPinned = OtherSearchItemRegistry.isPinned(item.itemId, state.pinnedNonAppItemOrder),
            showWallpaperBackground = false,
            iconPackPackage = state.selectedIconPackPackage,
            onTogglePin = { onScreenTimeAction(item.itemId, OtherSearchItemAction.TOGGLE_PIN) },
            onHide = { onScreenTimeAction(item.itemId, OtherSearchItemAction.HIDE) },
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    SearchResultCard(
        modifier = Modifier.fillMaxWidth(),
        showWallpaperBackground = false,
        styleOverrides = segmentStyle(index to matches.items.size),
    ) {
        Column(
            Modifier.padding(horizontal = DesignTokens.SpacingLarge, vertical = DesignTokens.SpacingXSmall),
        ) {
            TopMatchRow(item = item, params = matches.params, isPredicted = false)
        }
    }
}
