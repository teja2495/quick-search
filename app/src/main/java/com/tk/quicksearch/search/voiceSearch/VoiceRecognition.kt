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
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import com.tk.quicksearch.shared.util.AppLanguageManager
import java.util.Locale

/**
 * Chooses between Quick Search's own voice input ([VoiceRecognitionSession], drawn in the search
 * bar) and the fallback: the system voice screen opened with [RecognizerIntent.ACTION_RECOGNIZE_SPEECH].
 * The own input needs the microphone permission, and a speech recognition service on the device or
 * a downloaded TinyASR model.
 */
object VoiceRecognition {
    @Volatile
    private var cachedSystemSupported: Boolean? = null

    /** Whether something on the device can turn speech into text for the search bar. */
    fun isSupported(context: Context): Boolean =
        isSystemSupported(context) || TinyAsrStore.readyModels(context) != null

    /** Whether the device has a speech recognition service. Cached: it only changes on app installs. */
    private fun isSystemSupported(context: Context): Boolean =
        cachedSystemSupported ?: runCatching { SpeechRecognizer.isRecognitionAvailable(context.applicationContext) }
            .getOrDefault(false)
            .also { cachedSystemSupported = it }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** True when voice search can run in the search bar right now. */
    fun canUseInAppInput(context: Context): Boolean = isSupported(context) && hasPermission(context)

    /** Whether turning on the mic icon should ask for the microphone. */
    fun shouldRequestPermission(context: Context): Boolean = isSupported(context) && !hasPermission(context)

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

    /** The language voice search listens in, for a recognizer without a default of its own. */
    internal fun voiceLanguageTag(context: Context): String =
        if (VoiceSearchPreferences.usesEnglish(context)) {
            Locale.ENGLISH.language
        } else {
            speechLanguageTag(context) ?: Locale.ENGLISH.language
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
