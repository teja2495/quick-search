package com.tk.quicksearch.search.voiceSearch

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition.putLanguage
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.tools.aiSearch.VoiceTranscriptionClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The one in-app voice input for the process. [SpeechRecognizer] allows a single session at a time,
 * and MainActivity and OverlayActivity can both be alive, so each session belongs to an owner (the
 * activity that started it), which cancels it when it stops. Main thread only.
 *
 * When AI voice typing is on (Settings › AI provider › Voice Typing), the session records the
 * speech itself and sends it to the chosen model instead of the device recognizer.
 */
object VoiceRecognitionSession {
    private val _isListening = MutableStateFlow(false)

    /** True from the moment listening starts until the final result, an error, or a cancel. */
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _level = MutableStateFlow(0f)

    /** The voice loudness, 0 (silence) to 1 (loud), for the listening animation. */
    val level: StateFlow<Float> = _level.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var owner: Any? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var aiJob: Job? = null
    private var aiStopRequested: AtomicBoolean? = null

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
        if (VoiceSearchPreferences.isAiTranscriptionEnabled(appContext)) {
            startAi(appContext, owner, onText, onUnavailable)
            return true
        }
        return startDevice(appContext, owner, onText, onUnavailable)
    }

    private fun startDevice(
        appContext: Context,
        owner: Any,
        onText: (String) -> Unit,
        onUnavailable: () -> Unit,
    ): Boolean {
        if (!VoiceRecognition.isSupported(appContext)) {
            onUnavailable()
            return false
        }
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

    /**
     * Records with the microphone until the user stops talking or taps stop, then sends the audio
     * to the chosen model. Listening stays on while the text is on its way, so a tap on the mic
     * can't start a second session meanwhile. Falls back to the device recognizer when the AI
     * setup is incomplete (for example, its API key was removed).
     */
    private fun startAi(
        appContext: Context,
        owner: Any,
        onText: (String) -> Unit,
        onUnavailable: () -> Unit,
    ) {
        val stopRequested = AtomicBoolean(false)
        this.owner = owner
        aiStopRequested = stopRequested
        _level.value = 0f
        _isListening.value = true
        val job =
            scope.launch {
                val config = withContext(Dispatchers.IO) { AiVoiceTranscriptionConfig.load(appContext) }
                if (config == null) {
                    release()
                    startDevice(appContext, owner, onText, onUnavailable)
                    return@launch
                }
                val recording = AiVoiceRecorder.record(stopRequested) { _level.value = it }
                val wav =
                    when (recording) {
                        is AiVoiceRecorder.Result.Audio -> recording.wav
                        AiVoiceRecorder.Result.NoSpeech -> {
                            release()
                            return@launch
                        }
                        AiVoiceRecorder.Result.Unavailable -> {
                            release()
                            onUnavailable()
                            return@launch
                        }
                    }
                val result =
                    VoiceTranscriptionClient.transcribe(
                        providerId = config.providerId,
                        modelId = config.modelId,
                        apiKey = config.apiKey,
                        wavAudio = wav,
                        languageCode = VoiceRecognition.speechLanguageCode(appContext),
                    )
                release()
                result
                    .onSuccess { text -> text.takeIf(String::isNotBlank)?.let(onText) }
                    .onFailure { AppMessages.show(appContext, R.string.voice_input_not_available) }
            }
        aiJob = job
    }

    /** Stops listening and keeps what was heard; the final text still arrives. */
    fun stop() {
        aiStopRequested?.let {
            it.set(true)
            return
        }
        val current = recognizer ?: return
        runCatching { current.stopListening() }.onFailure { release() }
    }

    /** Cancels listening; when [owner] is given, only if that owner started it. */
    fun cancel(owner: Any? = null) {
        if (owner != null && owner !== this.owner) return
        recognizer?.let { runCatching { it.cancel() } }
        release()
    }

    private fun release() {
        recognizer?.let { runCatching { it.destroy() } }
        recognizer = null
        // Cancels a running AI recording or upload; a no-op when called from inside that job's
        // own last step, since nothing suspends after it.
        aiJob?.cancel()
        aiJob = null
        aiStopRequested = null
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
