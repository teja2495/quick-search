package com.tk.quicksearch.settings.settingsScreen

import com.tk.quicksearch.shared.ui.theme.AppColors
import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.settings.shared.SettingsNestedCheckbox
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRowShape
import com.tk.quicksearch.shared.ui.components.appPickerDrawerItemBackground
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.AppLanguageOption
import java.util.Locale

/**
 * Language picker with adaptive radio tiles, System default first. Voice search listens in the
 * picked language; when that isn't English and the microphone is granted, the selected tile
 * carries a checkbox to keep voice search in English instead.
 */
@Composable
internal fun AppLanguagePickerDialog(
    selectedLanguageTag: String?,
    languageOptions: List<AppLanguageOption>,
    onDismiss: () -> Unit,
    onLanguageSelected: (String?) -> Unit,
) {
    val tiles =
        remember(languageOptions) {
            val deviceLanguage = deviceLanguageLabel()
            languageOptions.map { option ->
                if (option.languageTag == null) option.copy(supportingLabel = deviceLanguage) else option
            }
        }

    val context = LocalContext.current
    // Read once when the drawer opens; the main preferences file is already loaded by then.
    var voiceUsesEnglish by remember(context) { mutableStateOf(VoiceSearchPreferences.usesEnglish(context)) }
    // Voice search only matters once the microphone is granted.
    val canUseVoiceSearch = remember(context) { VoiceRecognition.hasPermission(context) }

    AppPickerDrawer(
        title = stringResource(R.string.settings_app_language_picker_title),
        onDismiss = onDismiss,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = DesignTokens.Spacing48 * 4),
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(LanguageTileSpacing),
            verticalArrangement = Arrangement.spacedBy(LanguageTileSpacing),
        ) {
            items(tiles, key = { it.languageTag.orEmpty() }) { option ->
                LanguageTile(
                    option = option,
                    selected = option.languageTag == selectedLanguageTag,
                    onClick = { onLanguageSelected(option.languageTag) },
                    showVoiceOption = canUseVoiceSearch && !option.isEnglish(),
                    voiceUsesEnglish = voiceUsesEnglish,
                    onVoiceUsesEnglishChange = { checked ->
                        voiceUsesEnglish = checked
                        VoiceSearchPreferences.setUsesEnglish(context, checked)
                    },
                )
            }
        }
    }
}

@Composable
private fun LanguageTile(
    option: AppLanguageOption,
    selected: Boolean,
    onClick: () -> Unit,
    showVoiceOption: Boolean,
    voiceUsesEnglish: Boolean,
    onVoiceUsesEnglishChange: (Boolean) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(AppPickerDrawerRowShape)
                .background(
                    appPickerDrawerItemBackground(
                        selected = selected,
                        unselected = MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.TintFaintAlpha),
                    ),
                ),
    ) {
        LanguageTileHeader(option = option, selected = selected, onClick = onClick)
        // Beside the radio row, not inside it, so the checkbox keeps its own touch target.
        if (selected && showVoiceOption) {
            SettingsNestedCheckbox(
                label = stringResource(R.string.settings_app_language_voice_search_english),
                checked = voiceUsesEnglish,
                onCheckedChange = onVoiceUsesEnglishChange,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = DesignTokens.SpacingMedium,
                            end = DesignTokens.SpacingMedium,
                            bottom = DesignTokens.SpacingMedium,
                        ),
            )
        }
    }
}

@Composable
private fun LanguageTileHeader(
    option: AppLanguageOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = languageTileHeight())
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(DesignTokens.SpacingMedium),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        ) {
            Text(
                text = option.label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            option.supportingLabel?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RadioButton(selected = selected, onClick = null)
    }
}

/**
 * One height for every tile, so a one-line tile (English) or a tall script (Arabic, Hindi, Japanese)
 * doesn't make its tile differ from the rest. Built from the text line heights so it follows the
 * font scale.
 */
@Composable
private fun languageTileHeight(): Dp {
    val typography = MaterialTheme.typography
    val textHeight =
        with(LocalDensity.current) {
            (typography.titleMedium.lineHeight.value + typography.bodyMedium.lineHeight.value + TALL_SCRIPT_HEADROOM_SP)
                .sp
                .toDp()
        }
    return textHeight + DesignTokens.SpacingXSmall + DesignTokens.SpacingMedium * 2
}

/** English, or System default on an English device: voice search is already in English there. */
private fun AppLanguageOption.isEnglish(): Boolean {
    val language =
        languageTag?.let { Locale.forLanguageTag(it).language }
            ?: Resources.getSystem().configuration.locales.get(0)?.language
    return language == Locale.ENGLISH.language
}

private fun deviceLanguageLabel(): String? {
    val locale = Resources.getSystem().configuration.locales.get(0) ?: return null
    return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }.ifBlank { null }
}

private val LanguageTileSpacing = DesignTokens.SpacingSmall
private const val TALL_SCRIPT_HEADROOM_SP = 14f
