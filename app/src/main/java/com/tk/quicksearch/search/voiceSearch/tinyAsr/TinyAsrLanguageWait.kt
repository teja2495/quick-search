package com.tk.quicksearch.search.voiceSearch.tinyAsr

/**
 * Decides when enough was said to tell the language: a second and a half of speech, or less when
 * the user already paused, such as after a single word. Times are seconds of audio heard so far.
 */
internal class TinyAsrLanguageWait {
    enum class Next { KEEP_LISTENING, DETECT, GIVE_UP }

    private var longestSpeech = 0.0
    private var lastSpeechAt = 0.0

    fun next(speechSeconds: Double, at: Double): Next {
        if (speechSeconds > longestSpeech + SPEECH_TOLERANCE_SECONDS) {
            longestSpeech = speechSeconds
            lastSpeechAt = at
        }
        return when {
            speechSeconds >= ENOUGH_SPEECH_SECONDS -> Next.DETECT
            longestSpeech > 0 && at - lastSpeechAt >= PAUSE_SECONDS -> Next.DETECT
            longestSpeech == 0.0 && at >= TinyAsrTranscript.NO_SPEECH_SECONDS -> Next.GIVE_UP
            else -> Next.KEEP_LISTENING
        }
    }

    private companion object {
        const val ENOUGH_SPEECH_SECONDS = 1.5
        const val PAUSE_SECONDS = 0.5
        const val SPEECH_TOLERANCE_SECONDS = 0.03
    }
}
