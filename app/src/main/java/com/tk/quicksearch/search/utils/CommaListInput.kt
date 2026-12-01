package com.tk.quicksearch.search.utils

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.util.Locale

/**
 * Live formatting for comma-separated input fields (nicknames, aliases, triggers).
 *
 * - After a word, typing a space or a comma adds the separator ", ". A second space or comma right
 *   after a separator is ignored.
 * - A space can't start the input.
 * - Input that starts with a comma is a single comma-only value (",", ",,"), so only more commas
 *   can be typed and it can't hold several entries.
 */
object CommaListInput {
    private const val SEPARATOR = ','
    private const val SEPARATOR_TEXT = ", "

    /** Formats [next] as the user edits, keeping the cursor at the same logical position. */
    fun format(
        previous: TextFieldValue,
        next: TextFieldValue,
        lowercase: Boolean = false,
    ): TextFieldValue {
        val (text, cursor) =
            format(previous.text, next.text, next.selection.end, lowercase)
        return next.copy(text = text, selection = TextRange(cursor))
    }

    /** Formats [next] for fields that only hold a String; the cursor is assumed to be at the end. */
    fun format(
        previous: String,
        next: String,
        lowercase: Boolean = false,
    ): String = format(previous, next, next.length, lowercase).first

    /** Formats stored text for display when a field opens. */
    fun formatStored(
        text: String,
        lowercase: Boolean = false,
    ): String = format(text, text.length, lowercase).first

    internal fun format(
        previous: String,
        next: String,
        cursor: Int,
        lowercase: Boolean,
    ): Pair<String, Int> {
        // Deleting either half of a ", " separator removes the whole separator, otherwise the
        // formatting below would put it straight back.
        if (next.length == previous.length - 1 &&
            cursor in 0 until previous.length &&
            previous.removeRange(cursor, cursor + 1) == next
        ) {
            val deleted = previous[cursor]
            if (deleted == ' ' && cursor > 0 && previous[cursor - 1] == SEPARATOR) {
                return format(previous.removeRange(cursor - 1, cursor + 1), cursor - 1, lowercase)
            }
            if (deleted == SEPARATOR && previous.getOrNull(cursor + 1) == ' ') {
                return format(previous.removeRange(cursor, cursor + 2), cursor, lowercase)
            }
        }
        return format(next, cursor, lowercase)
    }

    private fun format(
        raw: String,
        cursor: Int,
        lowercase: Boolean,
    ): Pair<String, Int> {
        val out = StringBuilder(raw.length + 4)
        var mappedCursor = -1
        val commaOnly = raw.firstOrNull { !it.isWhitespace() } == SEPARATOR
        var afterWord = false
        raw.forEachIndexed { index, char ->
            if (index == cursor) mappedCursor = out.length
            when {
                commaOnly -> if (char == SEPARATOR) out.append(char)
                char.isWhitespace() || char == SEPARATOR -> {
                    if (afterWord) {
                        out.append(SEPARATOR_TEXT)
                        afterWord = false
                    }
                }
                else -> {
                    out.append(if (lowercase) char.toString().lowercase(Locale.getDefault()) else char.toString())
                    afterWord = true
                }
            }
        }
        if (mappedCursor < 0) mappedCursor = out.length
        return out.toString() to mappedCursor
    }
}
