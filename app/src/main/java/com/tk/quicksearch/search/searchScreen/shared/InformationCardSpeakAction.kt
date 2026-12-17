package com.tk.quicksearch.search.searchScreen.shared

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Read-aloud action for [InformationCardFooter] using the device's built-in text-to-speech engine.
 * The engine is created on the first tap, so cards that are never spoken cost nothing. Speech stops
 * when [text] changes, the surface stops, or the card leaves composition.
 */
@Composable
fun InformationCardSpeakAction(text: String) {
    val context = LocalContext.current
    val controller = remember { CardSpeechController(context.applicationContext) }
    val speaking by controller.speaking.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(controller) { onDispose { controller.shutdown() } }
    DisposableEffect(lifecycleOwner, controller) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) controller.stop()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(text) { controller.stop() }

    InformationCardFooterAction(
        icon = if (speaking) MaterialSymbols.Stop else MaterialSymbols.VolumeUp,
        label =
            stringResource(
                if (speaking) R.string.information_card_stop_reading else R.string.information_card_read_aloud,
            ),
        onClick = { if (speaking) controller.stop() else controller.speak(text) },
    )
}

/** Owns one lazily created [TextToSpeech]; all public calls happen on the main thread. */
private class CardSpeechController(
    private val appContext: Context,
) {
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private var engine: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null

    @Volatile private var lastUtteranceId: String? = null
    private var utteranceCounter = 0

    fun speak(text: String) {
        val speakable = text.toSpeakableText()
        if (speakable.isBlank()) return
        _speaking.value = true
        val current = engine
        if (current != null && ready) {
            speakNow(current, speakable)
            return
        }
        pendingText = speakable
        if (current == null) {
            engine = TextToSpeech(appContext) { status -> onInit(status) }
        }
    }

    fun stop() {
        pendingText = null
        lastUtteranceId = null
        engine?.takeIf { ready }?.stop()
        _speaking.value = false
    }

    fun shutdown() {
        stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private fun onInit(status: Int) {
        val current = engine ?: return
        if (status != TextToSpeech.SUCCESS) {
            pendingText = null
            _speaking.value = false
            current.shutdown()
            engine = null
            AppMessages.show(appContext, R.string.information_card_tts_unavailable)
            return
        }
        ready = true
        current.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    if (utteranceId == lastUtteranceId) _speaking.value = false
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _speaking.value = false
                }

                override fun onError(
                    utteranceId: String?,
                    errorCode: Int,
                ) {
                    _speaking.value = false
                }
            },
        )
        pendingText?.let { speakNow(current, it) }
        pendingText = null
    }

    private fun speakNow(
        tts: TextToSpeech,
        text: String,
    ) {
        val chunks = text.chunkForSpeech(TextToSpeech.getMaxSpeechInputLength())
        chunks.forEachIndexed { index, chunk ->
            val id = "card-${++utteranceCounter}"
            if (index == chunks.lastIndex) lastUtteranceId = id
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (tts.speak(chunk, mode, null, id) == TextToSpeech.ERROR) {
                stop()
                return
            }
        }
    }
}

/** Drops stray markdown symbols that engines would otherwise read out. */
private fun String.toSpeakableText(): String =
    replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
        .replace(Regex("[*_`~]+"), "")
        .trim()

/** Splits on sentence or word boundaries so each chunk fits the engine's input limit. */
private fun String.chunkForSpeech(maxLength: Int): List<String> {
    if (length <= maxLength) return listOf(this)
    val chunks = mutableListOf<String>()
    var start = 0
    while (start < length) {
        var end = minOf(start + maxLength, length)
        if (end < length) {
            val window = substring(start, end)
            val breakAt =
                maxOf(window.lastIndexOf(". "), window.lastIndexOf('\n'))
                    .takeIf { it > 0 }
                    ?: window.lastIndexOf(' ').takeIf { it > 0 }
            if (breakAt != null) end = start + breakAt + 1
        }
        substring(start, end).trim().takeIf { it.isNotEmpty() }?.let(chunks::add)
        start = end
    }
    return chunks
}
