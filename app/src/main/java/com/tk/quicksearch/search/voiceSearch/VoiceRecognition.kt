package com.tk.quicksearch.search.voiceSearch

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.result.ActivityResult
import androidx.core.content.ContextCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.shared.util.AppLanguageManager
import java.util.Locale

/**
 * Chooses between Quick Search's own voice input ([VoiceRecognitionSession], drawn in the search
 * bar) and the fallback: the system voice screen opened with [RecognizerIntent.ACTION_RECOGNIZE_SPEECH].
 * The own input needs a speech recognition service on the device and the microphone permission.
 */
object VoiceRecognition {
    @Volatile
    private var cachedSupported: Boolean? = null

    /** Whether the device has a speech recognition service. Cached: it only changes on app installs. */
    fun isSupported(context: Context): Boolean =
        cachedSupported ?: runCatching { SpeechRecognizer.isRecognitionAvailable(context.applicationContext) }
            .getOrDefault(false)
            .also { cachedSupported = it }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Whether voice search can listen in the search bar once the microphone is granted: with the
     * device's speech recognition, or with AI voice typing, which records audio itself.
     */
    fun isInAppInputAvailable(context: Context): Boolean =
        isSupported(context) || VoiceSearchPreferences.isAiTranscriptionEnabled(context)

    /** True when voice search can run in the search bar right now. */
    fun canUseInAppInput(context: Context): Boolean = isInAppInputAvailable(context) && hasPermission(context)

    /** Whether turning on the mic icon should ask for the microphone. */
    fun shouldRequestPermission(context: Context): Boolean =
        isInAppInputAvailable(context) && !hasPermission(context)

    fun fallbackIntent(context: Context): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.app_name))
            putLanguage(context)
        }

    /**
     * Asks the recognizer to listen in the app language. English, or the user choosing English for
     * voice search in the language picker, sends nothing, so the recognizer keeps its default.
     */
    fun Intent.putLanguage(context: Context) {
        if (VoiceSearchPreferences.usesEnglish(context)) return
        val languageTag = speechLanguageTag(context) ?: return
        if (Locale.forLanguageTag(languageTag).language == Locale.ENGLISH.language) return
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
    }

    /**
     * The ISO-639-1 language for AI voice typing, or null to let the model detect it. Follows
     * [putLanguage]: English when the user keeps voice search in English, else the app language.
     */
    fun speechLanguageCode(context: Context): String? {
        if (VoiceSearchPreferences.usesEnglish(context)) return Locale.ENGLISH.language
        val tag = speechLanguageTag(context) ?: return null
        // Java still maps Indonesian to the old code "in"; the APIs expect "id".
        return Locale.forLanguageTag(tag).language.takeIf { it.length == 2 }?.let { if (it == "in") "id" else it }
    }

    /**
     * The app language, or the device language when the app follows the system. A bare language
     * ("es") takes the device's region when the device speaks the same language ("es-MX"), since
     * recognizers are tuned per region.
     */
    private fun speechLanguageTag(context: Context): String? {
        val systemLocale = Resources.getSystem().configuration.locales.get(0)
        val appTag = AppLanguageManager.getSelectedLanguageTag(context)?.takeIf(String::isNotBlank)
            ?: return systemLocale?.toLanguageTag()?.takeIf { it.isNotBlank() && it != "und" }
        val appLocale = Locale.forLanguageTag(appTag)
        if (appLocale.country.isNotEmpty() || systemLocale == null) return appTag
        return if (AppLanguageManager.isSameLanguage(appLocale.language, systemLocale.language) &&
            systemLocale.country.isNotEmpty()
        ) {
            Locale.Builder().setLanguage(appLocale.language).setRegion(systemLocale.country).build().toLanguageTag()
        } else {
            appTag
        }
    }

    fun fallbackResultText(result: ActivityResult): String? =
        result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.takeIf(String::isNotBlank)
}
