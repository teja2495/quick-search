package com.tk.quicksearch.shared.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.BootstrapPreferences
import java.util.Locale

data class AppLanguageOption(
    val languageTag: String?,
    val label: String,
    val supportingLabel: String? = null,
)

object AppLanguageManager {
    // Ordered by total speakers worldwide, so the language picker lists the most widely spoken first.
    internal val supportedLanguageTags =
        listOf(
            "en",
            "zh-CN",
            "hi",
            "es",
            "ar",
            "fr",
            "bn",
            "pt-BR",
            "ur",
            "ru",
            "id",
            "de",
            "ja",
            "te",
            "tr",
            "ta",
            "vi",
            "ko",
            "it",
            "th",
            "pl",
            "uk",
            "nl",
            "el",
        )

    fun applySavedAppLanguage(context: Context) {
        val savedLanguageTag = BootstrapPreferences.getAppLanguageTag(context)
        val targetLocales = savedLanguageTag.toLocaleListCompat()
        if (AppCompatDelegate.getApplicationLocales() == targetLocales) return

        val activeResourceLanguage =
            context.resources.configuration.locales.get(0)?.language.orEmpty()
        val savedLanguage = savedLanguageTag?.let(Locale::forLanguageTag)?.language.orEmpty()
        if (savedLanguage.isNotEmpty() && isSameLanguage(activeResourceLanguage, savedLanguage)) return

        AppCompatDelegate.setApplicationLocales(targetLocales)
    }

    fun wrapContext(context: Context): Context {
        val languageTag = BootstrapPreferences.getAppLanguageTag(context)
        if (languageTag.isNullOrBlank()) return context

        val locale = Locale.forLanguageTag(languageTag)
        Locale.setDefault(locale)

        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            configuration.setLocales(LocaleList(locale))
        }
        return context.createConfigurationContext(configuration)
    }

    fun setAppLanguage(
        context: Context,
        languageTag: String?,
    ) {
        val normalizedTag = normalizeLanguageTag(languageTag)
        BootstrapPreferences.setAppLanguageTag(context, normalizedTag)
        // Backup files store the language in the main user preferences.
        com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences(context).setAppLanguageTag(normalizedTag)
        AppCompatDelegate.setApplicationLocales(normalizedTag.toLocaleListCompat())
        context.findActivity()?.recreate()
    }

    fun getSelectedLanguageTag(context: Context): String? {
        val appLocales = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val rawTag = when {
            appLocales.isBlank() -> BootstrapPreferences.getAppLanguageTag(context)
            else -> appLocales.substringBefore(',').ifBlank { null }
        }
        return normalizeLanguageTag(rawTag)
    }

    fun getAvailableLanguages(context: Context): List<AppLanguageOption> {
        val systemDefaultLabel = context.getString(R.string.settings_app_language_system_default)
        return buildList {
            add(
                AppLanguageOption(
                    languageTag = null,
                    label = systemDefaultLabel,
                ),
            )
            supportedLanguageTags.forEach { languageTag ->
                val locale = Locale.forLanguageTag(languageTag)
                val nativeLabel = locale.toLanguageOptionLabel()
                val englishLabel = locale.getDisplayName(Locale.ENGLISH).toTitleCase(locale = Locale.ENGLISH)
                add(
                    AppLanguageOption(
                        languageTag = languageTag,
                        label = nativeLabel,
                        supportingLabel = englishLabel.takeIf { it != nativeLabel },
                    ),
                )
            }
        }
    }

    private val supportedLanguageTagSet = supportedLanguageTags.toSet()

    fun getSelectedLanguageLabel(context: Context): String {
        val selectedLanguageTag = getSelectedLanguageTag(context)
        if (selectedLanguageTag == null || selectedLanguageTag !in supportedLanguageTagSet) {
            return context.getString(R.string.settings_app_language_system_default)
        }
        return Locale.forLanguageTag(selectedLanguageTag).toLanguageOptionLabel()
    }

    private fun String?.toLocaleListCompat(): LocaleListCompat =
        if (this.isNullOrBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(this)
        }

    private fun Locale.toLanguageOptionLabel(): String = getDisplayName(this).toTitleCase(this)

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }

    private fun String.toTitleCase(locale: Locale): String =
        replaceFirstChar { char ->
            if (char.isLowerCase()) {
                char.titlecase(locale)
            } else {
                char.toString()
            }
        }

    internal fun normalizeLanguageTag(tag: String?): String? =
        when (tag) {
            "in" -> "id"
            else -> tag
        }

    internal fun isSameLanguage(lang1: String, lang2: String): Boolean =
        lang1 == lang2 || (lang1 in idLanguageTags && lang2 in idLanguageTags)

    private val idLanguageTags = setOf("id", "in")
}
