package com.tk.quicksearch.floatingButton

/**
 * Puts a space between two dictations in a row. Goes by the cursor still being where the last one
 * ended, so the text field never has to be read.
 */
internal class DictationSpacing {
    private var cursor = UNKNOWN
    private var lastEnd = UNKNOWN
    private var lastCharacter = ' '

    fun reset() {
        cursor = UNKNOWN
        lastEnd = UNKNOWN
    }

    fun onCursorMoved(position: Int) {
        cursor = position
    }

    /** [text] as it should be typed at the cursor now. */
    fun next(text: String): String {
        if (text.isEmpty()) return text
        val followsLast = cursor != UNKNOWN && cursor == lastEnd
        val typed = if (followsLast && usesSpaces(lastCharacter) && usesSpaces(text.first())) " $text" else text
        lastEnd = if (cursor == UNKNOWN) UNKNOWN else cursor + typed.length
        lastCharacter = text.last()
        return typed
    }

    private companion object {
        const val UNKNOWN = -1

        val SCRIPTS_WITHOUT_SPACES =
            setOf(
                Character.UnicodeScript.HAN,
                Character.UnicodeScript.HIRAGANA,
                Character.UnicodeScript.KATAKANA,
                Character.UnicodeScript.THAI,
                Character.UnicodeScript.LAO,
                Character.UnicodeScript.KHMER,
                Character.UnicodeScript.MYANMAR,
            )

        const val FULL_WIDTH_PUNCTUATION = "。、，！？；：…"

        fun usesSpaces(character: Char): Boolean =
            character !in FULL_WIDTH_PUNCTUATION &&
                Character.UnicodeScript.of(character.code) !in SCRIPTS_WITHOUT_SPACES
    }
}
