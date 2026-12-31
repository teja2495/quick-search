package com.tk.quicksearch.search.voiceAssistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.contacts.components.ContactAvatar
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.shared.ui.components.AppTonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.aiTools.CurrencyConverterResult
import com.tk.quicksearch.tools.aiTools.DictionaryResult
import com.tk.quicksearch.tools.aiTools.WeatherResult
import com.tk.quicksearch.tools.aiTools.WorldClockResult
import com.tk.quicksearch.tools.extensions.ExtensionResultContent
import com.tk.quicksearch.tools.placeFinder.PlaceFinderResult
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerResult
import com.tk.quicksearch.tools.speedTest.SpeedTestResult

private val CallRingSize = 120.dp
private val CallAvatarSize = 88.dp

/**
 * Who is about to be called, inside a ring that runs out as the time to cancel does. The router keeps the time; the ring
 * only shows it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VoiceCallCountdown(
    call: VoiceCall,
    delayMillis: Long,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = call.contact?.displayName ?: call.detail
    val remaining = remember(call) { Animatable(1f) }
    LaunchedEffect(remaining) { remaining.animateTo(0f, tween(delayMillis.toInt(), easing = LinearEasing)) }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The text below says the same.
        Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            CircularWavyProgressIndicator(
                progress = { remaining.value },
                modifier = Modifier.size(CallRingSize),
                color = AppColors.Accent,
            )
            if (call.contact != null) {
                ContactAvatar(
                    photoUri = call.contact.photoUri,
                    displayName = name,
                    modifier = Modifier.size(CallAvatarSize),
                    textStyle = MaterialTheme.typography.headlineMedium,
                )
            } else {
                Icon(
                    imageVector = MaterialSymbols.Call,
                    contentDescription = null,
                    tint = AppColors.Accent,
                    modifier = Modifier.size(DesignTokens.IconSizeXLarge),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.voice_assistant_calling, name),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
            if (call.contact != null) {
                Text(
                    text = call.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AppTonalButton(onClick = onCancel) { Text(stringResource(R.string.dialog_cancel)) }
    }
}

/** The card for anything but matches and a call: the same cards the search screen shows, or what was just done. */
@Composable
internal fun VoiceResultCard(result: VoiceResults, state: SearchUiState, answerActions: VoiceAnswerActions) {
    when (result) {
        is VoiceResults.Inline -> result.result.toolType.renderResult(result.result, false)
        is VoiceResults.Tool -> VoiceToolCard(result, answerActions)
        is VoiceResults.Extension ->
            ExtensionResultContent(
                state = result.state.extensionState,
                showWallpaperBackground = false,
                onSearchOnGoogle = answerActions.onSearchOnGoogle,
            )
        is VoiceResults.Done -> VoiceConfirmationCard(result.confirmation)
        is VoiceResults.Answer ->
            QuickAnswerResult(
                quickAnswerState = result.answer,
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
        VoiceResults.None, is VoiceResults.Matches, is VoiceResults.Calling -> Unit
    }
}

@Composable
private fun VoiceToolCard(result: VoiceResults.Tool, answerActions: VoiceAnswerActions) {
    val state = result.state
    when (result.tool) {
        VoiceTool.WEATHER ->
            WeatherResult(
                weatherState = state.weatherState,
                showWallpaperBackground = false,
                onSearchOnGoogle = answerActions.onSearchOnGoogle,
            )
        VoiceTool.WORLD_CLOCK ->
            WorldClockResult(worldClockState = state.worldClockState, showWallpaperBackground = false)
        VoiceTool.CURRENCY ->
            CurrencyConverterResult(
                currencyConverterState = state.currencyConverterState,
                showWallpaperBackground = false,
                onCheckRatesOnGoogle = answerActions.onSearchOnGoogle,
            )
        VoiceTool.DICTIONARY ->
            DictionaryResult(
                dictionaryState = state.dictionaryState,
                showWallpaperBackground = false,
                onSearchOnGoogle = answerActions.onSearchOnGoogle,
            )
        VoiceTool.SPEED_TEST ->
            SpeedTestResult(speedTestState = state.speedTestState, showWallpaperBackground = false)
        VoiceTool.PLACE_FINDER ->
            PlaceFinderResult(
                state = state.placeFinderState,
                showWallpaperBackground = false,
                onGeminiModelInfoClick = answerActions.onOpenConfigure,
                onOpenQuickAnswerConfigure = answerActions.onOpenConfigure,
                onSearchOnGoogle = answerActions.onSearchOnGoogle,
            )
        // These have their own results.
        VoiceTool.INLINE, VoiceTool.NOTIFICATION_SUMMARY -> Unit
    }
}

@Composable
private fun VoiceConfirmationCard(confirmation: VoiceConfirmation) {
    SearchResultCard(modifier = Modifier.fillMaxWidth(), showWallpaperBackground = false) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(DesignTokens.SpacingLarge)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector =
                    when (confirmation.kind) {
                        VoiceConfirmation.Kind.TIMER -> MaterialSymbols.Timer
                        VoiceConfirmation.Kind.ALARM -> MaterialSymbols.Alarm
                        VoiceConfirmation.Kind.REMINDER -> MaterialSymbols.Notifications
                        VoiceConfirmation.Kind.NOTE -> MaterialSymbols.Description
                        VoiceConfirmation.Kind.UNAVAILABLE -> MaterialSymbols.Info
                    },
                contentDescription = null,
                tint =
                    if (confirmation.kind == VoiceConfirmation.Kind.UNAVAILABLE) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        AppColors.Accent
                    },
                modifier = Modifier.size(DesignTokens.LargeIconSize),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = confirmation.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                confirmation.detail?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
