package com.tk.quicksearch.search.voiceSearch

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.result.ActivityResult
import androidx.core.content.ContextCompat
import com.tk.quicksearch.R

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

    /** True when voice search can run in the search bar right now. */
    fun canUseInAppInput(context: Context): Boolean = isSupported(context) && hasPermission(context)

    /** Whether turning on the mic icon should ask for the microphone. */
    fun shouldRequestPermission(context: Context): Boolean = isSupported(context) && !hasPermission(context)

    fun fallbackIntent(context: Context): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.app_name))
        }

    fun fallbackResultText(result: ActivityResult): String? =
        result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.takeIf(String::isNotBlank)
}
