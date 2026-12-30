package com.tk.quicksearch.settings.settingsDetailScreen

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrState
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** What turns speech into text, in its own card. Hidden in builds and on devices without TinyASR. */
@Composable
internal fun SpeechToTextModelCard(
    usesTinyAsr: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!TinyAsrStore.isSupported) return
    val setting = BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting
    SegmentedGroup(modifier = modifier) {
        SegmentedTile(index = 0, count = 1) {
            Column {
                SegmentedTileRow(
                    title = stringResource(setting.titleRes),
                    description = setting.descriptionRes?.let { stringResource(it) },
                    leading = { TonalIconBadge(MaterialSymbols.Mic) },
                )
                SpeechToTextModelChoice(
                    usesTinyAsr = usesTinyAsr,
                    onSelect = onSelect,
                    modifier =
                        Modifier.padding(
                            start = DesignTokens.SpacingLarge,
                            end = DesignTokens.SpacingLarge,
                            bottom = DesignTokens.SpacingLarge,
                        ),
                )
            }
        }
    }
}

/**
 * System or TinyASR, with TinyASR's languages and the state of their models below, in Settings and in its app-setting
 * search result. Choosing TinyASR also asks for the microphone, which it can't work without.
 */
@Composable
internal fun SpeechToTextModelChoice(
    usesTinyAsr: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
    ) {
        ConnectedChoiceGroup(
            options =
                listOf(
                    ChoiceOption(false, stringResource(R.string.app_usage_source_system)),
                    ChoiceOption(true, stringResource(R.string.speech_to_text_tinyasr)),
                ),
            selected = usesTinyAsr,
            onSelect = { tinyAsr ->
                if (tinyAsr != usesTinyAsr) onSelect(tinyAsr)
                if (tinyAsr && !VoiceRecognition.hasPermission(context)) {
                    VoiceSearchPreferences.markMicButtonPermissionAsked(context)
                    runCatching { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                }
            },
        )
        if (usesTinyAsr) {
            val state by TinyAsrStore.state.collectAsStateWithLifecycle()
            // The language, and so the model it needs, can change while this page is in the background.
            val resumeKey = rememberResumeRefreshKey()
            LaunchedEffect(resumeKey) { TinyAsrStore.refresh(context) }
            state?.let { TinyAsrStatus(state = it, onDownload = { TinyAsrStore.download(context) }) }
            TinyAsrLanguages(resumeKey = resumeKey)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TinyAsrStatus(
    state: TinyAsrState,
    onDownload: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
        if (state is TinyAsrState.Downloading) {
            LinearWavyProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
        Text(
            text =
                when (state) {
                    is TinyAsrState.Downloading -> stringResource(R.string.speech_to_text_downloading, state.percent)
                    TinyAsrState.Ready -> stringResource(R.string.speech_to_text_ready)
                    is TinyAsrState.NotDownloaded ->
                        stringResource(
                            if (state.isUsable) R.string.speech_to_text_some_needed else R.string.speech_to_text_needed,
                        )
                    is TinyAsrState.Failed ->
                        stringResource(
                            if (state.isUsable) {
                                R.string.speech_to_text_some_failed
                            } else {
                                R.string.speech_to_text_download_failed
                            },
                        )
                    TinyAsrState.UnsupportedLanguage -> stringResource(R.string.speech_to_text_unsupported)
                },
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (state is TinyAsrState.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
        when (state) {
            is TinyAsrState.NotDownloaded ->
                TonalButton(
                    text = stringResource(R.string.speed_test_download),
                    onClick = onDownload,
                    icon = MaterialSymbols.Download,
                )
            is TinyAsrState.Failed ->
                TonalButton(
                    text = stringResource(R.string.action_retry),
                    onClick = onDownload,
                    icon = MaterialSymbols.Refresh,
                )
            else -> Unit
        }
    }
}
