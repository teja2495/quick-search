package com.tk.quicksearch.settings.settingsDetailScreen

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.tk.quicksearch.R
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrModels
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerMessage
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRow
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRowSpacing
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerSearch
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.text.Collator
import java.util.Locale

/** The languages TinyASR listens in, and the button to change them. [resumeKey] rereads them. */
@Composable
internal fun TinyAsrLanguages(resumeKey: Any?) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var languages by remember(context, resumeKey) { mutableStateOf(TinyAsrStore.languages(context)) }
    var showPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
        if (languages.isNotEmpty()) {
            Text(
                text = remember(languages, locale) { languages.joinToString(", ") { languageName(it, locale) } },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        TonalButton(
            text = stringResource(R.string.speech_to_text_choose_languages),
            onClick = { showPicker = true },
            icon = MaterialSymbols.Language,
        )
    }

    if (showPicker) {
        TinyAsrLanguagePicker(
            selected = languages,
            onConfirm = { chosen ->
                TinyAsrStore.setLanguages(context, chosen)
                languages = chosen
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}

private data class LanguageOption(
    val code: String,
    val name: String,
    /** What its speakers call it. */
    val nativeName: String,
)

/**
 * Bottom drawer for checking the languages to download. Follows the Material 3 multi-select list
 * pattern: each row is a checkbox, and the footer's filled button says how much will be downloaded.
 */
@Composable
private fun TinyAsrLanguagePicker(
    selected: List<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var query by remember { mutableStateOf(TextFieldValue("")) }
    var checked by remember { mutableStateOf(selected) }
    var downloadBytes by remember { mutableLongStateOf(0L) }
    // The languages checked when the drawer opens come first; checking more doesn't move the rows.
    val options = remember(locale) { languageOptions(context, locale, first = selected) }
    val matches =
        remember(options, query.text) {
            val text = query.text.trim()
            options.filter { it.name.contains(text, ignoreCase = true) || it.nativeName.contains(text, ignoreCase = true) }
        }
    LaunchedEffect(checked) { downloadBytes = TinyAsrStore.downloadBytes(context, checked) }

    AppPickerDrawer(
        title = stringResource(R.string.speech_to_text_choose_languages),
        onDismiss = onDismiss,
        search = AppPickerDrawerSearch(query = query, onQueryChange = { query = it }),
        header = {
            Text(
                text = stringResource(R.string.speech_to_text_languages_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        footer = {
            AppButton(
                onClick = { onConfirm(checked) },
                enabled = checked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text =
                        if (downloadBytes > 0) {
                            stringResource(
                                R.string.common_dot_separated,
                                stringResource(R.string.speed_test_download),
                                Formatter.formatShortFileSize(context, downloadBytes),
                            )
                        } else {
                            stringResource(R.string.dialog_save)
                        },
                )
            }
        },
    ) {
        if (matches.isEmpty()) {
            AppPickerDrawerMessage(text = stringResource(R.string.widget_custom_buttons_no_results))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(AppPickerDrawerRowSpacing)) {
                items(matches, key = { it.code }) { option ->
                    AppPickerDrawerRow(
                        title = option.name,
                        subtitle = option.nativeName.takeIf { it != option.name },
                        checked = option.code in checked,
                        onClick = {
                            checked = if (option.code in checked) checked - option.code else checked + option.code
                        },
                    )
                }
            }
        }
    }
}

/** Every language by name, after [first] and the ones the device is set to. */
private fun languageOptions(context: Context, locale: Locale, first: List<String>): List<LanguageOption> {
    val deviceLocales = context.resources.configuration.locales
    val deviceLanguages =
        (0 until deviceLocales.size()).mapNotNull { TinyAsrModels.languageFor(deviceLocales[it].toLanguageTag()) }
    val likely = (first + deviceLanguages).distinct()
    val collator = Collator.getInstance(locale)
    return TinyAsrModels.LANGUAGES
        .map { code -> LanguageOption(code, languageName(code, locale), languageName(code, Locale.forLanguageTag(code))) }
        .sortedWith(
            compareBy<LanguageOption> { likely.indexOf(it.code).takeIf { index -> index >= 0 } ?: likely.size }
                .thenComparing({ it.name }, collator),
        )
}

private fun languageName(code: String, locale: Locale): String =
    Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
