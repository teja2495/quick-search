package com.tk.quicksearch.search.voiceSearch.tinyAsr

/** The likeliest language [code], and how sure the detector is of it, from 0 to 1. */
internal data class TinyAsrDetectedLanguage(val code: String, val confidence: Float)

/**
 * The language to listen in, or null to hear more speech first unless [mustDecide]. [candidates] has
 * the user's main language first. The detector always names one of them, and with an accent or few
 * words it's often a guess, so another language than the main one has to be heard clearly.
 */
internal fun chooseSpokenLanguage(
    detected: TinyAsrDetectedLanguage?,
    candidates: List<String>,
    mustDecide: Boolean,
): String? {
    val main = candidates.first()
    return when {
        detected == null || detected.code !in candidates -> main.takeIf { mustDecide }
        detected.code == main || detected.confidence >= CLEAR_CONFIDENCE -> detected.code
        else -> main.takeIf { mustDecide }
    }
}

/** English mistaken for another language stays well below this; the language itself is mostly above. */
private const val CLEAR_CONFIDENCE = 0.4f

/**
 * Decides when enough was said to tell the language. It can be tried after a second and a half of
 * speech, and has to be settled after three, or once the user paused, such as after a single word.
 * Times are seconds of audio heard so far.
 */
internal class TinyAsrLanguageWait {
    enum class Next { KEEP_LISTENING, TRY_DETECTING, DECIDE, GIVE_UP }

    private var longestSpeech = 0.0
    private var lastSpeechAt = 0.0

    fun next(speechSeconds: Double, at: Double): Next {
        if (speechSeconds > longestSpeech + SPEECH_TOLERANCE_SECONDS) {
            longestSpeech = speechSeconds
            lastSpeechAt = at
        }
        return when {
            speechSeconds >= PLENTY_OF_SPEECH_SECONDS -> Next.DECIDE
            longestSpeech > 0 && at - lastSpeechAt >= PAUSE_SECONDS -> Next.DECIDE
            speechSeconds >= ENOUGH_SPEECH_SECONDS -> Next.TRY_DETECTING
            longestSpeech == 0.0 && at >= TinyAsrTranscript.NO_SPEECH_SECONDS -> Next.GIVE_UP
            else -> Next.KEEP_LISTENING
        }
    }

    private companion object {
        const val ENOUGH_SPEECH_SECONDS = 1.5
        const val PLENTY_OF_SPEECH_SECONDS = 3.0
        const val PAUSE_SECONDS = 0.5
        const val SPEECH_TOLERANCE_SECONDS = 0.03
    }
}
