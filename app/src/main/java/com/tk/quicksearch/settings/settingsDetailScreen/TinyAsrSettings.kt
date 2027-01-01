package com.tk.quicksearch.settings.settingsDetailScreen

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.R
import com.tk.quicksearch.floatingButton.FloatingVoiceTyping
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrState
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import com.tk.quicksearch.settings.shared.SettingsNavigationToggleRow
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTileContentPadding
import com.tk.quicksearch.shared.ui.components.SettingsRevealVisibility
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.components.TonalIconBadgeSize
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** The switch for typing by voice with TinyASR and, while it's on, its floating icon, in their own card. Hidden in builds and on devices without TinyASR. */
@Composable
internal fun TinyAsrCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    floatingIcon: Boolean,
    onFloatingIconChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!TinyAsrStore.isSupported) return
    val setting = BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting
    SegmentedGroup(modifier = modifier) {
        AnimatedSegmentedTiles {
            tile {
                TinyAsrSettingHost(checked = checked, onCheckedChange = onCheckedChange) { row ->
                    Column {
                        SettingsNavigationToggleRow(
                            title = stringResource(setting.titleRes),
                            subtitle = row.languageNames ?: setting.descriptionRes?.let { stringResource(it) },
                            leadingIcon = MaterialSymbols.Mic,
                            checked = checked,
                            onCheckedChange = row.onCheckedChange,
                            onRowClick = row.onRowClick,
                        )
                        TinyAsrStatus(
                            checked = checked,
                            modifier =
                                Modifier.padding(
                                    start = SegmentedTileContentPadding + TonalIconBadgeSize + DesignTokens.ItemRowSpacing,
                                    end = SegmentedTileContentPadding,
                                    bottom = SegmentedTileContentPadding,
                                ),
                        )
                    }
                }
            }
            tile(visible = checked && FloatingVoiceTyping.isSupported) {
                VoiceFloatingIconToggle(checked = floatingIcon, onCheckedChange = onFloatingIconChange)
            }
        }
    }
}

/** What a TinyASR row shows and does, in Settings and in its app-setting search result. */
internal class TinyAsrRowState(
    /** The chosen languages, shown instead of the description while TinyASR is on. */
    val languageNames: String?,
    val onCheckedChange: (Boolean) -> Unit,
    /** Changes the languages. Null while TinyASR is off: then the whole row is the switch. */
    val onRowClick: (() -> Unit)?,
)

/**
 * Hosts the language picker for a TinyASR row. Turning TinyASR on opens it, and the switch turns on
 * only once the languages are confirmed. Confirming also asks for the microphone, which TinyASR
 * can't work without.
 */
@Composable
internal fun TinyAsrSettingHost(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable (TinyAsrRowState) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // The language, and so the model it needs, can change while this page is in the background.
    val resumeKey = rememberResumeRefreshKey()
    LaunchedEffect(resumeKey, checked) { if (checked) TinyAsrStore.refresh(context) }
    // The languages chosen before, or the current one the first time.
    var languages by remember(context, resumeKey) { mutableStateOf(TinyAsrStore.languages(context)) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    val languageNames =
        remember(languages, locale) {
            languages.takeIf { it.isNotEmpty() }?.joinToString(", ") { tinyAsrLanguageName(it, locale) }
        }

    content(
        TinyAsrRowState(
            languageNames = languageNames.takeIf { checked },
            onCheckedChange = { enabled -> if (enabled) showLanguagePicker = true else onCheckedChange(false) },
            onRowClick = { showLanguagePicker = true }.takeIf { checked },
        ),
    )

    if (showLanguagePicker) {
        TinyAsrLanguagePicker(
            selected = languages,
            onConfirm = { chosen ->
                showLanguagePicker = false
                languages = chosen
                TinyAsrStore.setLanguages(context, chosen)
                if (!checked) onCheckedChange(true)
                if (!VoiceRecognition.hasPermission(context)) {
                    VoiceSearchPreferences.markMicButtonPermissionAsked(context)
                    runCatching { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                }
            },
            onDismiss = { showLanguagePicker = false },
        )
    }
}

/** Download progress, or what's missing, below a TinyASR row. Shows nothing once the models are ready. */
@Composable
internal fun ColumnScope.TinyAsrStatus(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by TinyAsrStore.state.collectAsStateWithLifecycle()
    val current = state.takeIf { checked && it != TinyAsrState.Ready }
    // While shrinking out, it keeps what it last showed.
    val shown = remember { arrayOfNulls<TinyAsrState>(1) }
    if (current != null) shown[0] = current
    SettingsRevealVisibility(visible = current != null) {
        shown[0]?.let { status ->
            Box(modifier = modifier) {
                TinyAsrStatusContent(state = status, onDownload = { TinyAsrStore.download(context) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TinyAsrStatusContent(
    state: TinyAsrState,
    onDownload: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().animateContentSize(animationSpec = AppMotion.defaultSpatial()),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        if (state is TinyAsrState.Downloading) {
            LinearWavyProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
        Text(
            text =
                when (state) {
                    is TinyAsrState.Downloading -> stringResource(R.string.speech_to_text_downloading, state.percent)
                    TinyAsrState.Ready -> "" // Never shown, see TinyAsrStatus.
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
            style = MaterialTheme.typography.bodySmall,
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
