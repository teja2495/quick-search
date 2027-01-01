package com.tk.quicksearch.search.voiceSearch.tinyAsr

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds the text from TinyASR's events and decides when the user has finished speaking. For
 * dictation, unlike a search, the text keeps its punctuation and pauses can be a little longer.
 * Times are seconds of audio heard so far, so a slow device never ends a session early.
 */
internal class TinyAsrTranscript(private val isDictation: Boolean = false) {
    private val sentenceEndQuietSeconds =
        if (isDictation) DICTATION_SENTENCE_END_QUIET_SECONDS else SENTENCE_END_QUIET_SECONDS
    private var committed = ""
    private var partialWords: List<JSONArray?> = emptyList()
    private var lastChangeAt = 0.0
    private var sentenceEndAt: Double? = null
    private var waitingSince = 0.0

    /** What was heard so far. A search query goes without the punctuation TinyASR ends sentences with. */
    var text = ""
        private set

    /** Applies a JSON array of events: commit and replace (final words), partial, and eou (end of turn). */
    fun apply(events: String, at: Double) {
        val array = JSONArray(events)
        for (index in 0 until array.length()) {
            val event = array.getJSONObject(index)
            when (event.optString("type")) {
                "commit" -> committed = joinWords(committed, event.optJSONArray("words"))
                "replace" -> committed = joinWords("", event.optJSONArray("words"))
                "partial" -> partialWords = listOf(event.optJSONArray("open"), event.optJSONArray("tail"))
                "eou" -> sentenceEndAt = at.takeIf { event.optDouble("p", 0.0) > SENTENCE_END_PROBABILITY }
            }
        }
        val spoken = partialWords.fold(committed, ::joinWords)
        val updated = if (isDictation) spoken.trim() else toQuery(spoken)
        if (updated == text) return
        text = updated
        lastChangeAt = at
        // More words after a pause: the sentence went on.
        if (sentenceEndAt != at) sentenceEndAt = null
    }

    /** Speech was heard before the model got it, so its first words get the full wait from [at]. */
    fun waitForWordsFrom(at: Double) {
        waitingSince = at
    }

    fun isFinished(at: Double): Boolean {
        if (text.isEmpty()) return at - waitingSince >= NO_SPEECH_SECONDS
        val quietFor = at - lastChangeAt
        return at >= MAX_SECONDS ||
            quietFor >= QUIET_SECONDS ||
            (sentenceEndAt != null && quietFor >= sentenceEndQuietSeconds)
    }

    companion object {
        private const val SENTENCE_END_PROBABILITY = 0.5

        /** A short wait after a finished sentence, in case the user only paused. */
        private const val SENTENCE_END_QUIET_SECONDS = 0.6

        /** Ends a session whose sentence never sounds finished, such as a single name. */
        private const val QUIET_SECONDS = 1.8

        /** Enough to start another sentence while dictating, without feeling slow to stop. */
        private const val DICTATION_SENTENCE_END_QUIET_SECONDS = 1.2
        const val NO_SPEECH_SECONDS = 6.0
        private const val MAX_SECONDS = 60.0

        private const val ENDING_PUNCTUATION = ".…!?,;:。？！，、；：।॥؟،؛۔"
        private val ABBREVIATION = Regex("""(^|\s)(\p{L}\.){2,}$""")

        private fun joinWords(start: String, words: JSONArray?): String {
            if (words == null) return start
            val result = StringBuilder(start)
            for (index in 0 until words.length()) {
                val word: JSONObject = words.getJSONObject(index)
                val text = word.optString("text").trim()
                if (text.isEmpty()) continue
                // Languages written without spaces mark each word that follows on directly.
                if (result.isNotEmpty() && !word.optBoolean("join")) result.append(' ')
                result.append(text)
            }
            return result.toString()
        }

        fun toQuery(spoken: String): String {
            val trimmed = spoken.trim()
            if (ABBREVIATION.containsMatchIn(trimmed)) return trimmed
            return trimmed.trimEnd { it in ENDING_PUNCTUATION || it.isWhitespace() }
        }
    }
}
