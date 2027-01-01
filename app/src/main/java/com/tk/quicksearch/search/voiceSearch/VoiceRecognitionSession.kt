package com.tk.quicksearch.search.voiceSearch

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition.putLanguage
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrReadyModels
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrSession
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The one in-app voice input for the process. [SpeechRecognizer] allows a single session at a time,
 * and MainActivity and OverlayActivity can both be alive, so each session belongs to an owner (the
 * activity that started it), which cancels it when it stops. Listens with TinyASR when it's chosen
 * in More Options and a language is ready, otherwise with the system recognizer. Main thread only.
 */
object VoiceRecognitionSession {
    private val _isListening = MutableStateFlow(false)

    /** True from the moment listening starts until the final result, an error, or a cancel. */
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _level = MutableStateFlow(0f)

    /** The voice loudness, 0 (silence) to 1 (loud), for the listening animation. */
    val level: StateFlow<Float> = _level.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var tinyAsr: TinyAsrSession? = null
    private var owner: Any? = null

    /**
     * Starts listening, sending the text heard so far to [onText] as the user speaks and once more
     * when they finish. [onUnavailable] runs instead when the recognizer can't start or fails before
     * it hears anything, so the caller can open the system voice screen. Returns false when it
     * couldn't start at all, after calling [onUnavailable].
     */
    fun start(
        context: Context,
        owner: Any,
        onText: (String) -> Unit,
        onUnavailable: () -> Unit,
    ): Boolean {
        cancel()
        val appContext = context.applicationContext
        val tinyAsrModels = TinyAsrStore.readyModels(appContext)
        if (tinyAsrModels != null) {
            startTinyAsr(appContext, tinyAsrModels, owner, onText, onUnavailable)
            return true
        }
        TinyAsrStore.downloadIfUnmetered(appContext)
        return startSystem(appContext, owner, onText, onUnavailable)
    }

    /**
     * Listens with TinyASR for text to type into another app: punctuation is kept, and pauses between
     * sentences can be a little longer. Never falls back to the system recognizer, which may send speech to a
     * server; [onUnavailable] runs instead.
     */
    internal fun startDictation(
        context: Context,
        models: TinyAsrReadyModels,
        owner: Any,
        onText: (String) -> Unit,
        onUnavailable: () -> Unit,
    ) {
        cancel()
        startTinyAsr(context.applicationContext, models, owner, onText, onUnavailable, isDictation = true)
    }

    private fun startTinyAsr(
        appContext: Context,
        models: TinyAsrReadyModels,
        owner: Any,
        onText: (String) -> Unit,
        onUnavailable: () -> Unit,
        isDictation: Boolean = false,
    ) {
        val session =
            TinyAsrSession(
                models = models,
                isDictation = isDictation,
                onText = onText,
                onLevel = { _level.value = it },
                onEnd = ::release,
                onError = { unreadable ->
                    release()
                    if (unreadable.isNotEmpty()) TinyAsrStore.discard(appContext, unreadable)
                    if (isDictation) onUnavailable() else startSystem(appContext, owner, onText, onUnavailable)
                },
            )
        tinyAsr = session
        this.owner = owner
        _level.value = 0f
        _isListening.value = true
        session.start()
    }

    private fun startSystem(
        appContext: Context,
        owner: Any,
        onText: (String) -> Unit,
        onUnavailable: () -> Unit,
    ): Boolean {
        val speechRecognizer =
            runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
                ?: run {
                    onUnavailable()
                    return false
                }
        recognizer = speechRecognizer
        this.owner = owner
        speechRecognizer.setRecognitionListener(Listener(speechRecognizer, onText, onUnavailable))
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putLanguage(appContext)
            }
        return runCatching { speechRecognizer.startListening(intent) }
            .onSuccess {
                _level.value = 0f
                _isListening.value = true
            }.onFailure {
                release()
                onUnavailable()
            }.isSuccess
    }

    /** Stops listening and keeps what was heard; the final text still arrives. */
    fun stop() {
        tinyAsr?.stop()
        val current = recognizer ?: return
        runCatching { current.stopListening() }.onFailure { release() }
    }

    /** Cancels listening; when [owner] is given, only if that owner started it. */
    fun cancel(owner: Any? = null) {
        if (owner != null && owner !== this.owner) return
        tinyAsr?.cancel()
        recognizer?.let { runCatching { it.cancel() } }
        release()
    }

    private fun release() {
        recognizer?.let { runCatching { it.destroy() } }
        recognizer = null
        tinyAsr = null
        owner = null
        _isListening.value = false
        _level.value = 0f
    }

    private class Listener(
        private val speechRecognizer: SpeechRecognizer,
        private val onText: (String) -> Unit,
        private val onUnavailable: () -> Unit,
    ) : RecognitionListener {
        private var isReady = false
        private var lastText: String? = null

        private val isCurrent: Boolean get() = recognizer === speechRecognizer

        override fun onReadyForSpeech(params: Bundle?) {
            isReady = true
        }

        override fun onBeginningOfSpeech() {
            isReady = true
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (!isCurrent) return
            // Recognizers report roughly -2 dB (silence) to 10 dB (loud speech).
            _level.value = ((rmsdB - MinRmsDb) / (MaxRmsDb - MinRmsDb)).coerceIn(0f, 1f)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (isCurrent) _level.value = 0f
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (isCurrent) deliver(partialResults)
        }

        override fun onResults(results: Bundle?) {
            if (!isCurrent) return
            deliver(results)
            release()
        }

        override fun onError(error: Int) {
            if (!isCurrent) return
            val heardNothing = lastText == null
            release()
            // No match or silence just ends the session; anything else before the recognizer was
            // ready means it can't run here, so the caller falls back to the system voice screen.
            val isQuietEnd =
                error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (!isReady && heardNothing && !isQuietEnd) onUnavailable()
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        private fun deliver(bundle: Bundle?) {
            val text =
                bundle
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.takeIf(String::isNotBlank)
                    ?: return
            if (text == lastText) return
            lastText = text
            onText(text)
        }
    }

    private const val MinRmsDb = -2f
    private const val MaxRmsDb = 10f
}
