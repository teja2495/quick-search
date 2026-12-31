package com.tk.quicksearch.search.voiceAssistant

import java.text.Normalizer

/** Decides whether a local result is what the user named, rather than something that merely contains a word of it. */
internal object VoiceMatching {
    private val accents = Regex("""\p{Mn}+""")
    private val separators = Regex("""[^\p{L}\p{N}]+""")
    private val stopWords =
        setOf(
            "a", "an", "the", "my", "me", "i", "you", "your", "of", "in", "on", "at", "to", "for", "from", "with", "by",
            "and", "or", "is", "are", "am", "was", "were", "be", "do", "does", "did", "has", "have", "had", "can",
            "could", "should", "would", "will", "what", "whats", "who", "whos", "whose", "when", "whens", "where",
            "wheres", "why", "how", "hows", "which", "that", "this", "it", "its", "there", "s", "tell", "show", "find",
            "about", "any", "some", "please", "next",
        )

    fun words(text: String): List<String> =
        Normalizer.normalize(text.replace("'", ""), Normalizer.Form.NFD)
            .replace(accents, "")
            .lowercase()
            .split(separators)
            .filter(String::isNotEmpty)

    /** The words of a question that could name something, in order. */
    fun significantWords(text: String): List<String> = words(text).filterNot(stopWords::contains)

    /** Whether [title] is what [spoken] names: the same ignoring spaces, or every spoken word is in the title. */
    fun isNamed(spoken: String, title: String): Boolean {
        val spokenWords = words(spoken)
        val titleWords = words(title)
        if (spokenWords.isEmpty() || titleWords.isEmpty()) return false
        return spokenWords.joinToString("") == titleWords.joinToString("") || titleWords.containsAll(spokenWords)
    }

    fun isExact(spoken: String, title: String): Boolean =
        words(spoken).joinToString("").let { it.isNotEmpty() && it == words(title).joinToString("") }

    /** Like [isNamed], but the words also have to make up at least half of the title. */
    fun isStrong(spoken: String, title: String): Boolean {
        if (isExact(spoken, title)) return true
        val spokenWords = significantWords(spoken).toSet()
        val titleWords = significantWords(title).toSet()
        if (spokenWords.isEmpty() || !titleWords.containsAll(spokenWords)) return false
        return spokenWords.size * 2 >= titleWords.size
    }
}
