package com.tk.quicksearch.settings.settingsDetailScreen

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.tk.quicksearch.R
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrModels
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRow
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRowSpacing
import com.tk.quicksearch.shared.util.AppLanguageManager
import java.text.Collator
import java.util.Locale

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
internal fun TinyAsrLanguagePicker(
    selected: List<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var checked by remember { mutableStateOf(selected) }
    var downloadBytes by remember { mutableLongStateOf(0L) }
    // The languages checked when the drawer opens come first; checking more doesn't move the rows.
    val options = remember(locale) { languageOptions(context, locale, first = selected) }
    LaunchedEffect(checked) { downloadBytes = TinyAsrStore.downloadBytes(context, checked) }

    AppPickerDrawer(
        title = stringResource(R.string.speech_to_text_choose_languages),
        onDismiss = onDismiss,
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
        LazyColumn(verticalArrangement = Arrangement.spacedBy(AppPickerDrawerRowSpacing)) {
            items(options, key = { it.code }) { option ->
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

/**
 * The languages Quick Search is translated into, by name, after [first] and the ones the device is
 * set to. [first] is always listed, so a checked language can be unchecked even if the app isn't in it.
 */
private fun languageOptions(context: Context, locale: Locale, first: List<String>): List<LanguageOption> {
    val deviceLocales = context.resources.configuration.locales
    val deviceLanguages =
        (0 until deviceLocales.size()).mapNotNull { TinyAsrModels.languageFor(deviceLocales[it].toLanguageTag()) }
    val likely = (first + deviceLanguages).distinct()
    val collator = Collator.getInstance(locale)
    val appLanguages = AppLanguageManager.supportedLanguageTags.mapNotNull(TinyAsrModels::languageFor)
    return (first + appLanguages)
        .distinct()
        .map { code -> LanguageOption(code, tinyAsrLanguageName(code, locale), tinyAsrLanguageName(code, Locale.forLanguageTag(code))) }
        .sortedWith(
            compareBy<LanguageOption> { likely.indexOf(it.code).takeIf { index -> index >= 0 } ?: likely.size }
                .thenComparing({ it.name }, collator),
        )
}

internal fun tinyAsrLanguageName(code: String, locale: Locale): String =
    Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
